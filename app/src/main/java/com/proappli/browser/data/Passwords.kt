package com.proappli.browser.data

import com.proappli.browser.nostr.SecretCipher
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class Login(
    val origin: String,
    val username: String,
    val password: String,
    val formAction: String = "",
    val realm: String = "",
    val title: String = "",
    val note: String = "",
    val guid: String = "",
    val created: Long = 0L,
    val lastUsed: Long = 0L,
    val changed: Long = 0L,
) {
    val host: String get() = origin.substringAfter("://").substringBefore("/").substringBefore(":")
}

data class ImportResult(
    var added: Int = 0,
    var updated: Int = 0,
    var unchanged: Int = 0,
    var skipped: Int = 0,
    var fmt: String = "",
) {
    fun summaryFr(): String {
        val parts = mutableListOf(t("{0} ajouté(s)", added), t("{0} mis à jour", updated), t("{0} déjà présent(s)", unchanged))
        if (skipped > 0) parts.add(t("{0} ligne(s) ignorée(s) (adresse ou mot de passe manquant)", skipped))
        return "Import $fmt : " + parts.joinToString(", ") + "."
    }
}

/**
 * Coffre de mots de passe local, compatible avec profiles/default/passwords.enc du bureau :
 *   passwords.enc : JSON {"v":1,"nonce":base64,"data":base64} — AES-256-GCM, AAD "private-browser-passwords-v1"
 *   passwords.key : clé 32 octets chiffrée par Android Keystore (SecretCipher, préfixe pbsec1:)
 * Aucune fonction n'utilise le réseau ; les mots de passe ne sont jamais écrits en clair.
 */
class PasswordStore(
    private val dir: File,
    private val protectKey: (ByteArray) -> String,
    private val unprotectKey: (String) -> ByteArray?,
) {
    private val encFile = File(dir, "passwords.enc")
    private val keyFile = File(dir, "passwords.key")
    private val random = SecureRandom()
    var logins: MutableList<Login> = ArrayList()
        private set
    var neverSave: MutableList<String> = ArrayList()
        private set
    var lastError: String? = null
        private set

    companion object {
        private const val AAD = "private-browser-passwords-v1"
        val FIREFOX_HEADER = listOf(
            "url", "username", "password", "httpRealm", "formActionOrigin", "guid",
            "timeCreated", "timeLastUsed", "timePasswordChanged",
        )
        val CHROME_HEADER = listOf("name", "url", "username", "password", "note")
        private val secureRandom = SecureRandom()

        /** Coffre Android : clé 32 octets protégée par Android Keystore (SecretCipher). */
        fun withAndroidKeystore(dir: File, cipher: SecretCipher): PasswordStore {
            val protect = { raw: ByteArray ->
                cipher.encrypt(Base64.getEncoder().encodeToString(raw), "passwords-key")
            }
            val unprotect = { stored: String ->
                val s = cipher.decrypt(stored, "passwords-key")
                if (s == null) null else runCatching { Base64.getDecoder().decode(s) }.getOrNull()
            }
            return PasswordStore(dir, protect, unprotect)
        }

        fun nowMs(): Long = System.currentTimeMillis()

        fun newGuid(): String = "{" + UUID.randomUUID() + "}"

        /** https://www.exemple.fr/login?x → https://www.exemple.fr (port gardé s'il n'est pas standard). */
        fun originOf(url: String): String {
            var u = url.trim()
            if (u.isEmpty()) return ""
            if (!u.contains("://")) u = "https://$u"
            val m = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*)://([^/?#]*)").find(u) ?: return ""
            val scheme = m.groupValues[1].lowercase()
            if (scheme != "http" && scheme != "https") return ""
            var authority = m.groupValues[2]
            if (authority.contains("@")) authority = authority.substringAfterLast("@")
            val host: String
            val port: Int?
            if (authority.startsWith("[")) {
                host = authority.substringBefore("]").trim('[', ']').lowercase()
                port = authority.substringAfter("]:", "").toIntOrNull()
            } else if (authority.contains(":")) {
                host = authority.substringBefore(":").lowercase()
                port = authority.substringAfter(":").toIntOrNull()
            } else {
                host = authority.lowercase()
                port = null
            }
            if (host.isEmpty()) return ""
            val standard = (scheme == "https" && port == 443) || (scheme == "http" && port == 80)
            return if (port != null && !standard) "$scheme://$host:$port" else "$scheme://$host"
        }
    }

    // --- chiffrement ---

    private fun loadKey(create: Boolean): ByteArray? {
        if (keyFile.exists()) {
            try {
                val stored = keyFile.readText(Charsets.UTF_8).trim()
                if (stored.startsWith(SecretCipher.PREFIX)) {
                    val raw = unprotectKey(stored)
                    if (raw != null && raw.size == 32) return raw
                } else {
                    // Clé en clair (profil venu du bureau) : on la ressert pour la rechiffrer ensuite.
                    val raw = runCatching { Base64.getDecoder().decode(stored) }.getOrNull()
                    if (raw != null && raw.size == 32) return raw
                }
            } catch (_: Exception) {
            }
        }
        if (!create) return null
        dir.mkdirs()
        val key = ByteArray(32).also { secureRandom.nextBytes(it) }
        writeKey(key)
        return key
    }

    private fun writeKey(key: ByteArray) {
        dir.mkdirs()
        val stored = protectKey(key)
        keyFile.writeText(stored, Charsets.UTF_8)
    }

    fun load() {
        logins = ArrayList()
        neverSave = ArrayList()
        lastError = null
        if (!encFile.exists()) return
        try {
            var key = loadKey(create = false)
                ?: throw IllegalStateException(t("Clé des mots de passe introuvable (passwords.key)."))
            // Rechiffre une clé héritée en clair si besoin.
            val stored = keyFile.readText(Charsets.UTF_8).trim()
            if (!stored.startsWith(SecretCipher.PREFIX)) {
                writeKey(key)
            }
            val blob = JSONObject(encFile.readText(Charsets.US_ASCII))
            val nonce = Base64.getDecoder().decode(blob.getString("nonce"))
            val data = Base64.getDecoder().decode(blob.getString("data"))
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(AAD.toByteArray(Charsets.UTF_8))
            val plain = String(cipher.doFinal(data), Charsets.UTF_8)
            val obj = JSONObject(plain)
            val arr = obj.optJSONArray("logins") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                val origin = r.optString("origin")
                val password = r.optString("password")
                if (origin.isEmpty() || password.isEmpty()) continue
                logins.add(
                    Login(
                        origin = origin,
                        username = r.optString("username"),
                        password = password,
                        formAction = r.optString("form_action"),
                        realm = r.optString("realm"),
                        title = r.optString("title"),
                        note = r.optString("note"),
                        guid = r.optString("guid").ifEmpty { newGuid() },
                        created = r.optLong("created", 0),
                        lastUsed = r.optLong("last_used", 0),
                        changed = r.optLong("changed", 0),
                    )
                )
            }
            val nev = obj.optJSONArray("never_save") ?: JSONArray()
            for (i in 0 until nev.length()) {
                val o = nev.optString(i)
                if (o.isNotEmpty()) neverSave.add(o)
            }
        } catch (e: Exception) {
            lastError = e.message ?: "Coffre illisible"
        }
    }

    fun save() {
        try {
            val key = loadKey(create = true) ?: return
            val arr = JSONArray()
            for (x in logins) {
                arr.put(
                    JSONObject()
                        .put("origin", x.origin)
                        .put("username", x.username)
                        .put("password", x.password)
                        .put("form_action", x.formAction)
                        .put("realm", x.realm)
                        .put("title", x.title)
                        .put("note", x.note)
                        .put("guid", x.guid.ifEmpty { newGuid() })
                        .put("created", x.created)
                        .put("last_used", x.lastUsed)
                        .put("changed", x.changed)
                )
            }
            val obj = JSONObject().put("logins", arr).put("never_save", JSONArray(neverSave))
            val plain = obj.toString().toByteArray(Charsets.UTF_8)
            val nonce = ByteArray(12).also { random.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(AAD.toByteArray(Charsets.UTF_8))
            val ct = cipher.doFinal(plain)
            val text = JSONObject()
                .put("v", 1)
                .put("nonce", Base64.getEncoder().encodeToString(nonce))
                .put("data", Base64.getEncoder().encodeToString(ct))
                .toString()
            val tmp = File(dir, "passwords.tmp")
            tmp.writeText(text, Charsets.US_ASCII)
            if (encFile.exists()) encFile.delete()
            if (!tmp.renameTo(encFile)) {
                tmp.copyTo(encFile, overwrite = true)
                tmp.delete()
            }
        } catch (e: Exception) {
            lastError = e.message ?: t("Enregistrement du coffre impossible")
        }
    }

    // --- consultation ---

    fun forOrigin(url: String): List<Login> {
        val o = originOf(url)
        if (o.isEmpty()) return emptyList()
        return logins.filter { it.origin == o }.sortedByDescending { it.lastUsed.takeIf { t -> t > 0 } ?: it.changed }
    }

    fun search(text: String = ""): List<Login> {
        val t = text.trim().lowercase()
        val rows = if (t.isEmpty()) logins else logins.filter {
            it.origin.lowercase().contains(t) || it.username.lowercase().contains(t) || it.title.lowercase().contains(t)
        }
        return rows.sortedWith(compareBy({ it.host.removePrefix("www.") }, { it.username.lowercase() }))
    }

    fun get(guid: String): Login? = logins.firstOrNull { it.guid == guid }

    // --- modification ---

    /** Ajoute ou met à jour (même site + même identifiant). Renvoie added, updated, unchanged ou skipped. */
    fun upsert(
        url: String,
        username: String,
        password: String,
        formAction: String = "",
        realm: String = "",
        title: String = "",
        note: String = "",
        created: Long = 0,
        lastUsed: Long = 0,
        changed: Long = 0,
        guid: String = "",
    ): String {
        val o = originOf(url)
        if (o.isEmpty() || password.isEmpty()) return "skipped"
        val u = username
        val idx = logins.indexOfFirst { it.origin == o && it.username == u }
        if (idx >= 0) {
            val x = logins[idx]
            if (x.password == password) {
                if (note.isNotEmpty() && x.note.isEmpty()) logins[idx] = x.copy(note = note)
                return "unchanged"
            }
            logins[idx] = x.copy(
                password = password,
                changed = if (changed > 0) changed else nowMs(),
                formAction = if (formAction.isNotEmpty()) (originOf(formAction).ifEmpty { x.formAction }) else x.formAction,
            )
            return "updated"
        }
        var row = Login(
            origin = o,
            username = u,
            password = password,
            formAction = if (formAction.isNotEmpty()) originOf(formAction) else "",
            realm = realm,
            title = title,
            note = note,
            guid = guid.takeIf { it.isNotEmpty() && logins.none { x -> x.guid == it } } ?: newGuid(),
            created = if (created > 0) created else nowMs(),
            lastUsed = lastUsed,
            changed = if (changed > 0) changed else nowMs(),
        )
        logins.add(row)
        return "added"
    }

    fun delete(guid: String): Boolean {
        val before = logins.size
        logins.removeAll { it.guid == guid }
        return logins.size != before
    }

    fun deleteAll() {
        logins.clear()
    }

    fun markUsed(guid: String) {
        val idx = logins.indexOfFirst { it.guid == guid }
        if (idx >= 0) logins[idx] = logins[idx].copy(lastUsed = nowMs())
    }

    fun isNever(url: String): Boolean {
        val o = originOf(url)
        return o.isNotEmpty() && neverSave.contains(o)
    }

    fun addNever(url: String) {
        val o = originOf(url)
        if (o.isNotEmpty() && !neverSave.contains(o)) neverSave.add(o)
    }

    fun removeNever(origin: String) {
        neverSave.removeAll { it == origin }
    }

    // --- import / export CSV ---

    fun importCsvText(text: String): ImportResult {
        val clean = text.removePrefix("\uFEFF")
        val rows = parseCsv(clean)
        val res = ImportResult()
        if (rows.isEmpty()) return res
        val head = rows[0].map { it.trim().lowercase() }
        fun col(vararg names: String): Int? {
            for (n in names) {
                val i = head.indexOf(n)
                if (i >= 0) return i
            }
            return null
        }
        val iUrl = col("url", "login_uri", "website", "web site", "origin")
        val iUser = col("username", "login_username", "user name", "login", "email")
        val iPass = col("password", "login_password")
        if (iUrl == null || iPass == null) {
            throw IllegalArgumentException(t("Format CSV non reconnu : il faut au moins les colonnes « url » et « password »."))
        }
        val iTitle = col("name", "title")
        val iNote = col("note", "notes", "extra")
        val iAction = col("formactionorigin")
        val iRealm = col("httprealm")
        val iGuid = col("guid")
        val iCreated = col("timecreated")
        val iUsed = col("timelastused")
        val iChanged = col("timepasswordchanged")
        res.fmt = when {
            head.contains("formactionorigin") -> "Firefox"
            head.contains("login_uri") -> "Bitwarden"
            head.contains("group") && head.contains("title") -> "KeePassXC"
            head.take(5) == CHROME_HEADER || (head.contains("name") && head.contains("url")) -> "Chrome / Edge / Brave"
            else -> "CSV"
        }
        fun get(r: List<String>, i: Int?): String = if (i != null && i < r.size) r[i].trim() else ""
        fun raw(r: List<String>, i: Int?): String = if (i != null && i < r.size) r[i] else ""
        fun num(r: List<String>, i: Int?): Long = get(r, i).toLongOrNull() ?: 0L
        for (r in rows.drop(1)) {
            if (r.all { it.isBlank() }) continue
            var url = get(r, iUrl)
            if (res.fmt == "Bitwarden" && url.contains(",")) url = url.substringBefore(",")
            val status = upsert(
                url, get(r, iUser), raw(r, iPass),
                formAction = get(r, iAction), realm = get(r, iRealm), title = get(r, iTitle),
                note = get(r, iNote), created = num(r, iCreated), lastUsed = num(r, iUsed),
                changed = num(r, iChanged), guid = get(r, iGuid),
            )
            when (status) {
                "added" -> res.added++
                "updated" -> res.updated++
                "unchanged" -> res.unchanged++
                else -> res.skipped++
            }
        }
        return res
    }

    fun exportCsvText(fmt: String = "firefox", rows: List<Login>? = null): String {
        val list = rows ?: search()
        val sb = StringBuilder()
        fun line(values: List<String>) {
            sb.append(values.joinToString(",") { v -> "\"" + v.replace("\"", "\"\"") + "\"" })
            sb.append("\r\n")
        }
        if (fmt == "chrome") {
            line(CHROME_HEADER)
            for (x in list) line(listOf(x.title.ifEmpty { x.host }, x.origin + "/", x.username, x.password, x.note))
        } else {
            line(FIREFOX_HEADER)
            for (x in list) {
                line(
                    listOf(
                        x.origin, x.username, x.password, x.realm, x.formAction.ifEmpty { x.origin },
                        x.guid, x.created.toString(), (x.lastUsed.takeIf { it > 0 } ?: x.created).toString(),
                        x.changed.toString(),
                    )
                )
            }
        }
        return sb.toString()
    }

    private fun parseCsv(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> {
                        row.add(field.toString()); field.setLength(0)
                    }
                    '\r' -> Unit
                    '\n' -> {
                        row.add(field.toString()); field.setLength(0); rows.add(row); row = ArrayList()
                    }
                    else -> field.append(c)
                }
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString())
            rows.add(row)
        }
        return rows
    }
}

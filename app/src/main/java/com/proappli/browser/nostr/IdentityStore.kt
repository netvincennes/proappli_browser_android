package com.proappli.browser.nostr

import com.proappli.browser.data.t
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

data class NostrIdentity(
    val id: String,
    val name: String,
    val role: String = "",
    val npub: String = "",
    /** Valeur telle qu'écrite dans identities.json : chiffrée (pbsec1:…) ou vide. */
    val nsecStored: String = "",
    /** Clé privée en clair, seulement en mémoire pour la session (jamais écrite en clair). */
    val nsecPlain: String? = null,
    val pubkeyHex: String = "",
    val lud16: String = "",
    val avatarStyle: String = "open-peeps",
    val createdAt: String = "",
    val backupDoneAt: String = "",
) {
    val label: String
        get() = listOf(name, if (role.isNotEmpty()) "($role)" else "").filter { it.isNotBlank() }
            .joinToString(" ").ifBlank { id }
}

/**
 * Identités Nostr locales : profile/default/identities.json au format du bureau
 * ({"active_id": "...", "identities": [{id, name, role, npub, nsec, lud16, i2p_*, avatar_*, created_at, backup_done_at}]}).
 * La clé privée nsec est chiffrée par Android Keystore avant écriture.
 */
class IdentityStore(
    private val file: File,
    private val cipher: SecretCipher = SecretCipher(),
) {
    companion object {
        /** Mode anonyme (comme core/nostr.py) : aucun profil Nostr, aucune clé exposée. */
        const val ANON_ID = "anon"
    }

    data class StoreData(val activeId: String, val identities: List<NostrIdentity>)

    private var data: StoreData? = null
    private val privCache = HashMap<String, String?>()

    @Synchronized
    fun load(): StoreData {
        data?.let { return it }
        val d = readFromDisk()
        data = d
        return d
    }

    private fun readFromDisk(): StoreData {
        if (!file.exists()) return StoreData("", emptyList())
        return try {
            val o = JSONObject(file.readText(Charsets.UTF_8))
            val arr = o.optJSONArray("identities") ?: JSONArray()
            val list = ArrayList<NostrIdentity>()
            var needSave = false
            for (i in 0 until arr.length()) {
                val row = arr.optJSONObject(i) ?: continue
                val id = row.optString("id", "").ifEmpty { newId() }
                var npub = row.optString("npub", "").trim()
                val nsecVal = row.optString("nsec", "").trim()
                val plain: String?
                var stored = nsecVal
                if (nsecVal.isNotEmpty() && !SecretCipher.isEncrypted(nsecVal)) {
                    plain = nsecVal
                    needSave = true // clé en clair (profil venu du bureau) : on la chiffre
                } else {
                    plain = null
                }
                var pubHex = ""
                try {
                    if (npub.isNotEmpty()) pubHex = Bech32.hexFromNpub(npub)
                } catch (_: Exception) {
                }
                if (pubHex.isEmpty() && plain != null) {
                    try {
                        val sk = Bech32.hexFromNsec(plain)
                        pubHex = NostrCrypto.pubkeyHexFromPriv(sk)
                        npub = Bech32.npubFromHex(pubHex)
                    } catch (_: Exception) {
                    }
                }
                list.add(
                    NostrIdentity(
                        id = id,
                        name = row.optString("name", ""),
                        role = row.optString("role", ""),
                        npub = npub,
                        nsecStored = stored,
                        nsecPlain = plain,
                        pubkeyHex = pubHex,
                        lud16 = row.optString("lud16", ""),
                        avatarStyle = row.optString("avatar_style", "open-peeps"),
                        createdAt = row.optString("created_at", ""),
                        backupDoneAt = row.optString("backup_done_at", ""),
                    )
                )
                if (stored.isEmpty()) stored = ""
            }
            var active = o.optString("active_id", "")
            val ids = list.map { it.id }
            when {
                active == ANON_ID -> Unit // mode anonyme explicite (comme le bureau)
                active !in ids -> active = ids.firstOrNull() ?: ANON_ID
            }
            val d = StoreData(active, list)
            data = d
            if (needSave) save()
            d
        } catch (_: Exception) {
            StoreData("", emptyList())
        }
    }

    @Synchronized
    fun save() {
        val d = data ?: return
        file.parentFile?.mkdirs()
        val arr = JSONArray()
        for (ident in d.identities) {
            val storedNsec = when {
                !ident.nsecPlain.isNullOrEmpty() -> cipher.encrypt(ident.nsecPlain, "nsec:${ident.id}")
                else -> ident.nsecStored
            }
            arr.put(
                JSONObject()
                    .put("id", ident.id)
                    .put("name", ident.name)
                    .put("role", ident.role)
                    .put("npub", ident.npub)
                    .put("nsec", storedNsec)
                    .put("lud16", ident.lud16)
                    .put("i2p_name", "")
                    .put("i2p_destination", "")
                    .put("i2p_created", false)
                    .put("avatar_style", ident.avatarStyle)
                    .put("avatar_path", "")
                    .put("created_at", ident.createdAt)
                    .put("backup_done_at", ident.backupDoneAt)
            )
        }
        val root = JSONObject().put("active_id", d.activeId).put("identities", arr)
        file.writeText(root.toString(2) + "\n", Charsets.UTF_8)
    }

    @Synchronized
    fun activeIdentity(): NostrIdentity? {
        val d = load()
        if (d.activeId == ANON_ID) return null
        return d.identities.firstOrNull { it.id == d.activeId } ?: d.identities.firstOrNull()
    }

    @Synchronized
    fun isAnonymous(): Boolean = load().activeId == ANON_ID

    @Synchronized
    fun setAnonymous() {
        val d = load()
        data = StoreData(ANON_ID, d.identities)
        save()
    }

    @Synchronized
    fun privateKeyHex(id: String): String? {
        if (privCache.containsKey(id)) return privCache[id]
        val ident = load().identities.firstOrNull { it.id == id } ?: return null
        val plain = ident.nsecPlain
        val hex: String? = when {
            !plain.isNullOrEmpty() -> runCatching { Bech32.hexFromNsec(plain) }.getOrNull()
            SecretCipher.isEncrypted(ident.nsecStored) -> {
                val dec = cipher.decrypt(ident.nsecStored, "nsec:$id")
                dec?.let { runCatching { Bech32.hexFromNsec(it) }.getOrNull() }
            }
            else -> null
        }
        privCache[id] = hex
        return hex
    }

    @Synchronized
    fun activePrivateKeyHex(): String? {
        val ident = activeIdentity() ?: return null
        return privateKeyHex(ident.id)
    }

    @Synchronized
    fun canSign(): Boolean = activePrivateKeyHex() != null

    @Synchronized
    fun createIdentity(name: String): NostrIdentity {
        val privHex = NostrCrypto.generatePrivKeyHex()
        val pubHex = NostrCrypto.pubkeyHexFromPriv(privHex)
        val nsec = Bech32.nsecFromHex(privHex)
        val npub = Bech32.npubFromHex(pubHex)
        val id = newId()
        val ident = NostrIdentity(
            id = id,
            name = name.trim().ifEmpty { t("Identité") },
            npub = npub,
            nsecStored = "",
            nsecPlain = nsec,
            pubkeyHex = pubHex,
            createdAt = desktopNow(),
        )
        privCache[id] = privHex
        val d = load()
        data = StoreData(id, d.identities + ident)
        save()
        return ident
    }

    /** Importe un nsec (ou clé privée hex), un npub ou un nprofile. Leve IllegalArgumentException si invalide. */
    @Synchronized
    fun importIdentity(value: String, name: String): NostrIdentity {
        var v = value.trim()
        if (v.lowercase().startsWith("nostr:")) v = v.substring(6).trim()
        v = v.filterNot { it.isWhitespace() }
        require(v.isNotEmpty()) { t("clé vide") }
        val low = v.lowercase()
        val privHex: String?
        val pubHex: String
        val npub: String
        when {
            low.startsWith("nsec1") -> {
                privHex = Bech32.hexFromNsec(v)
                pubHex = NostrCrypto.pubkeyHexFromPriv(privHex)
                npub = Bech32.npubFromHex(pubHex)
            }
            low.startsWith("npub1") || low.startsWith("nprofile1") -> {
                privHex = null
                pubHex = Bech32.pubhexFromAny(v)
                npub = Bech32.npubFromHex(pubHex)
            }
            low.length == 64 && low.all { it in "0123456789abcdef" } -> {
                // clé privée hex (format export courant)
                privHex = low
                pubHex = NostrCrypto.pubkeyHexFromPriv(privHex)
                npub = Bech32.npubFromHex(pubHex)
            }
            else -> throw IllegalArgumentException(t("Format non reconnu (nsec, npub ou clé hex attendu)"))
        }
        val id = newId()
        val ident = NostrIdentity(
            id = id,
            name = name.trim().ifEmpty { t("Identité importée") },
            npub = npub,
            nsecStored = "",
            nsecPlain = privHex?.let { Bech32.nsecFromHex(it) },
            pubkeyHex = pubHex,
            createdAt = desktopNow(),
        )
        if (privHex != null) privCache[id] = privHex
        val d = load()
        data = StoreData(id, d.identities + ident)
        save()
        return ident
    }

    /** Adresse Lightning publique (lud16) du profil, publiée dans le profil Nostr (kind 0). */
    @Synchronized
    fun setLud16(id: String, lud16: String) {
        val d = load()
        val value = lud16.trim()
        val list = d.identities.map { if (it.id == id) it.copy(lud16 = value) else it }
        data = StoreData(d.activeId, list)
        save()
    }

    @Synchronized
    /** Nom ou pseudo local d'un compte ; peut être vide. */
    fun rename(id: String, name: String) {
        val d = load()
        if (d.identities.none { it.id == id }) return
        data = StoreData(d.activeId, d.identities.map { if (it.id == id) it.copy(name = name.trim().take(60)) else it })
        save()
    }

    fun setActive(id: String) {
        val d = load()
        if (id == ANON_ID || d.identities.any { it.id == id }) {
            data = StoreData(id, d.identities)
            save()
        }
    }

    @Synchronized
    fun remove(id: String) {
        val d = load()
        val list = d.identities.filterNot { it.id == id }
        val active = if (d.activeId == id) list.firstOrNull()?.id ?: ANON_ID else d.activeId
        data = StoreData(active, list)
        privCache.remove(id)
        save()
    }

    /** Texte nsec pour la page de sauvegarde (déchiffré à la demande). */
    @Synchronized
    fun exportNsec(id: String): String? {
        val hex = privateKeyHex(id) ?: return null
        return Bech32.nsecFromHex(hex)
    }

    private fun newId(): String {
        val b = ByteArray(8)
        SecureRandom().nextBytes(b)
        return NostrCrypto.bytesToHex(b)
    }

    private fun desktopNow(): String =
        OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS)
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssZ"))
}

/** Autorisations NIP-07 par site : profile/default/nip07_sites.json ({"site": "always"}). */
class Nip07Perms(private val file: File) {
    @Synchronized
    fun load(): MutableMap<String, String> {
        val out = LinkedHashMap<String, String>()
        if (!file.exists()) return out
        try {
            val o = JSONObject(file.readText(Charsets.UTF_8))
            for (k in o.keys()) {
                val v = o.optString(k, "")
                if (v.isNotEmpty()) out[k] = v
            }
        } catch (_: Exception) {
        }
        return out
    }

    @Synchronized
    fun isAlways(site: String): Boolean = load()[site] == "always"

    @Synchronized
    fun setAlways(site: String) {
        if (site.isEmpty()) return
        val m = load()
        m[site] = "always"
        write(m)
    }

    @Synchronized
    fun remove(site: String) {
        val m = load()
        if (m.remove(site) != null) write(m)
    }

    private fun write(m: Map<String, String>) {
        file.parentFile?.mkdirs()
        val o = JSONObject()
        for ((k, v) in m) o.put(k, v)
        file.writeText(o.toString(1), Charsets.UTF_8)
    }
}

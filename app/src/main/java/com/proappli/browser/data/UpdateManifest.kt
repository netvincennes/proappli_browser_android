package com.proappli.browser.data

import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.json.JSONObject
import java.util.Base64

class UpdateException(message: String) : RuntimeException(message)

data class UpdateFileInfo(val url: String, val sha256: String, val size: Long)

data class UpdateInfo(
    val version: String,
    val versionCode: Int = 0,
    val date: String = "",
    val notesFr: String = "",
    val notesEn: String = "",
    val page: String = "",
    val files: Map<String, UpdateFileInfo> = emptyMap(),
) {
    fun notes(lang: String = "fr"): String = if (lang == "en" && notesEn.isNotBlank()) notesEn else notesFr
    val apk: UpdateFileInfo? get() = files["apk"]

    fun toJson(): JSONObject {
        val filesObj = JSONObject()
        for ((name, f) in files) {
            filesObj.put(name, JSONObject().put("url", f.url).put("sha256", f.sha256).put("size", f.size))
        }
        return JSONObject()
            .put("version", version)
            .put("version_code", versionCode)
            .put("date", date)
            .put("notes_fr", notesFr)
            .put("notes_en", notesEn)
            .put("page", page)
            .put("files", filesObj)
    }

    companion object {
        fun fromJson(o: JSONObject?): UpdateInfo? {
            if (o == null) return null
            return try {
                val files = LinkedHashMap<String, UpdateFileInfo>()
                val filesObj = o.optJSONObject("files") ?: JSONObject()
                for (name in filesObj.keys()) {
                    val f = filesObj.optJSONObject(name) ?: continue
                    files[name] = UpdateFileInfo(
                        url = f.optString("url"),
                        sha256 = f.optString("sha256"),
                        size = f.optLong("size", 0),
                    )
                }
                UpdateInfo(
                    version = o.optString("version"),
                    versionCode = o.optInt("version_code", 0),
                    date = o.optString("date"),
                    notesFr = o.optString("notes_fr"),
                    notesEn = o.optString("notes_en"),
                    page = o.optString("page"),
                    files = files,
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

/**
 * Manifeste de mise à jour signé (Ed25519), même principe que core/updates.py côté bureau,
 * avec un produit et un manifeste propres à Android :
 *   https://proappli.com/_resources/downloads/pb-update-android.json
 *   {"payload": "<JSON en base64>", "sig": "<signature Ed25519 du payload, base64>"}
 * Un manifeste non signé, mal signé ou d'un autre produit est refusé.
 */
object UpdateManifest {
    const val PRODUCT = "private-browser-android"
    const val MANIFEST_URL = "https://proappli.com/_resources/downloads/pb-update-android.json"
    const val ALLOWED_PREFIX = "https://proappli.com/_resources/downloads/"
    const val CHECK_INTERVAL_SECONDS = 24 * 3600L
    const val MAX_MANIFEST = 256 * 1024
    const val MAX_FILE = 250L * 1024 * 1024
    const val USER_AGENT = "PrivateBrowser-Android-Updater"

    /** Même clé publique Ed25519 que le bureau (core/updates.py, PUBLIC_KEYS). */
    val PUBLIC_KEYS: List<String> = listOf("RyNbUf9K3FFk8Yhe9Vd8xLBfz5fgZPuuxLpY2zUP5eY=")

    private val VERSION_RE = Regex("^\\d+\\.\\d+(\\.\\d+)?([-.][a-z0-9.]+)?$")
    private val SHA_RE = Regex("^[0-9a-f]{64}$")

    fun verifyManifest(raw: ByteArray, keys: List<String> = PUBLIC_KEYS): UpdateInfo {
        if (raw.size > MAX_MANIFEST) throw UpdateException(t("Fichier de mise à jour trop volumineux."))
        val outer = try {
            JSONObject(String(raw, Charsets.UTF_8))
        } catch (_: Exception) {
            throw UpdateException(t("Fichier de mise à jour illisible."))
        }
        val payload: ByteArray
        val sig: ByteArray
        try {
            payload = Base64.getDecoder().decode(outer.getString("payload"))
            sig = Base64.getDecoder().decode(outer.getString("sig"))
        } catch (_: Exception) {
            throw UpdateException(t("Fichier de mise à jour illisible."))
        }
        var ok = false
        for (k in keys) {
            try {
                val pub = Ed25519PublicKeyParameters(Base64.getDecoder().decode(k), 0)
                val signer = Ed25519Signer()
                signer.init(false, pub)
                signer.update(payload, 0, payload.size)
                if (signer.verifySignature(sig)) {
                    ok = true
                    break
                }
            } catch (_: Exception) {
            }
        }
        if (!ok) throw UpdateException(t("Signature de la mise à jour invalide : elle a été refusée."))
        val data = try {
            JSONObject(String(payload, Charsets.UTF_8))
        } catch (_: Exception) {
            throw UpdateException(t("Contenu de la mise à jour illisible."))
        }
        if (data.optString("product") != PRODUCT) {
            throw UpdateException(t("Ce fichier ne concerne pas Private Browser Android."))
        }
        val version = data.optString("version")
        if (!VERSION_RE.matches(version)) throw UpdateException(t("Numéro de version invalide."))
        val files = LinkedHashMap<String, UpdateFileInfo>()
        val filesObj = data.optJSONObject("files") ?: JSONObject()
        for (name in filesObj.keys()) {
            val f = filesObj.optJSONObject(name) ?: continue
            val url = f.optString("url")
            val sha = f.optString("sha256").lowercase()
            if (!url.startsWith(ALLOWED_PREFIX) || !SHA_RE.matches(sha)) {
                throw UpdateException(t("Fichier « {0} » invalide dans la mise à jour.", name))
            }
            files[name] = UpdateFileInfo(url, sha, f.optLong("size", 0))
        }
        val page = data.optString("page").takeIf { it.startsWith("https://") } ?: ""
        return UpdateInfo(
            version = version,
            versionCode = data.optInt("version_code", 0),
            date = data.optString("date"),
            notesFr = data.optString("notes_fr").take(4000),
            notesEn = data.optString("notes_en").take(4000),
            page = page,
            files = files,
        )
    }

    fun parseVersion(v: String): List<Int> {
        val m = Regex("^\\s*v?(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?").find(v.lowercase()) ?: return listOf(0, 0, 0)
        return listOf(
            m.groupValues[1].toIntOrNull() ?: 0,
            m.groupValues.getOrNull(2)?.toIntOrNull() ?: 0,
            m.groupValues.getOrNull(3)?.toIntOrNull() ?: 0,
        )
    }

    fun isNewer(candidate: UpdateInfo, currentCode: Int, currentName: String): Boolean {
        if (candidate.versionCode > 0 && currentCode > 0) return candidate.versionCode > currentCode
        val a = parseVersion(candidate.version)
        val b = parseVersion(currentName)
        for (i in 0 until 3) {
            if (a[i] != b[i]) return a[i] > b[i]
        }
        return false
    }
}

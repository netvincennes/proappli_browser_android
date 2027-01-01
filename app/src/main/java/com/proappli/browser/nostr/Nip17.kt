package com.proappli.browser.nostr

import com.proappli.browser.data.t
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/** Résultat du déballage d'un gift wrap NIP-17 (kind 1059). */
data class UnwrappedDm(
    val kind: Int,
    val sender: String,
    val peer: String,
    val content: String,
    val createdAt: Long,
    val rumorId: String,
    val wrapId: String,
)

/**
 * NIP-17 : messages privés via NIP-44 + NIP-59 gift wraps (miroir de core/nostr_nip17.py) :
 *  - kind 14 rumor (non signé, chiffré dans le sceau)
 *  - kind 13 seal (signé par l'auteur, chiffré en NIP-44)
 *  - kind 1059 gift wrap (signé par une clé éphémère, chiffré en NIP-44)
 */
object Nip17 {
    private val random = SecureRandom()

    private fun nowSec(): Long = System.currentTimeMillis() / 1000

    private fun randTsWindow(): Long = nowSec() - random.nextInt(2 * 24 * 3600).toLong()

    private fun parseTags(arr: JSONArray?): List<List<String>> {
        if (arr == null) return emptyList()
        val out = ArrayList<List<String>>()
        for (i in 0 until arr.length()) {
            val t = arr.optJSONArray(i) ?: continue
            val row = ArrayList<String>(t.length())
            for (j in 0 until t.length()) row.add(t.optString(j, ""))
            out.add(row)
        }
        return out
    }

    private fun unsignedRumor(
        senderPub: String,
        recipientPub: String,
        plaintext: String,
        replyTo: String,
    ): LinkedHashMap<String, Any?> {
        val tags = ArrayList<List<String>>()
        tags.add(listOf("p", recipientPub))
        if (replyTo.isNotEmpty()) tags.add(listOf("e", replyTo))
        val createdAt = nowSec()
        val id = NostrCrypto.eventId(senderPub, createdAt, 14, tags, plaintext)
        val rumor = LinkedHashMap<String, Any?>()
        rumor["pubkey"] = senderPub
        rumor["created_at"] = createdAt
        rumor["kind"] = 14
        rumor["tags"] = tags
        rumor["content"] = plaintext
        rumor["id"] = id
        return rumor
    }

    private fun seal(
        senderPriv: String,
        senderPub: String,
        encryptToPub: String,
        rumor: Map<String, Any?>,
    ): LinkedHashMap<String, Any?> {
        val content = Nip44.encrypt(senderPriv, encryptToPub, NostrJson.canonical(rumor))
        val seal = LinkedHashMap<String, Any?>()
        seal["content"] = content
        seal["created_at"] = randTsWindow()
        seal["kind"] = 13
        seal["tags"] = emptyList<List<String>>()
        return NostrCrypto.signEvent(seal, senderPriv, senderPub)
    }

    private fun wrap(recipientPub: String, sealMap: Map<String, Any?>): LinkedHashMap<String, Any?> {
        val ephPriv = NostrCrypto.generatePrivKeyHex()
        val ephPub = NostrCrypto.pubkeyHexFromPriv(ephPriv)
        val content = Nip44.encrypt(ephPriv, recipientPub, NostrJson.canonical(sealMap))
        val ev = LinkedHashMap<String, Any?>()
        ev["content"] = content
        ev["created_at"] = randTsWindow()
        ev["kind"] = 1059
        ev["tags"] = listOf(listOf("p", recipientPub))
        return NostrCrypto.signEvent(ev, ephPriv, ephPub)
    }

    /** Gift wrap destiné au destinataire (kind 1059). */
    fun buildDm(
        senderPriv: String,
        senderPub: String,
        recipientPub: String,
        plaintext: String,
        replyTo: String = "",
    ): LinkedHashMap<String, Any?> {
        val rumor = unsignedRumor(senderPub, recipientPub, plaintext, replyTo)
        val sealMap = seal(senderPriv, senderPub, recipientPub, rumor)
        return wrap(recipientPub, sealMap)
    }

    /** Copie expéditeur (gift wrap adressé à soi-même, pour retrouver ses messages sur un autre appareil). */
    fun buildDmForSenderCopy(
        senderPriv: String,
        senderPub: String,
        recipientPub: String,
        plaintext: String,
        replyTo: String = "",
    ): LinkedHashMap<String, Any?> {
        val rumor = unsignedRumor(senderPub, recipientPub, plaintext, replyTo)
        val sealMap = seal(senderPriv, senderPub, senderPub, rumor)
        return wrap(senderPub, sealMap)
    }

    private fun verifySignedEvent(ev: JSONObject): Boolean {
        return try {
            val pub = ev.optString("pubkey").lowercase()
            val id = ev.optString("id").lowercase()
            val sig = ev.optString("sig").lowercase()
            if (pub.length != 64 || id.length != 64 || sig.length != 128) return false
            val computed = NostrCrypto.eventId(
                pub,
                ev.optLong("created_at", 0),
                ev.optInt("kind", 0),
                parseTags(ev.optJSONArray("tags")),
                ev.optString("content", ""),
            )
            if (computed != id) return false
            NostrCrypto.schnorrVerify(NostrCrypto.hexToBytes(id), NostrCrypto.hexToBytes(pub), NostrCrypto.hexToBytes(sig))
        } catch (_: Exception) {
            false
        }
    }

    /** Déballe un gift wrap kind 1059 avec la clé privée du destinataire. Lève une exception si invalide. */
    fun unwrap(giftWrap: JSONObject, myPriv: String, myPub: String): UnwrappedDm {
        if (giftWrap.optInt("kind", 0) != 1059) throw IllegalArgumentException(t("pas un gift wrap kind 1059"))
        if (!verifySignedEvent(giftWrap)) throw IllegalArgumentException(t("signature du gift wrap invalide"))
        val wrapPub = giftWrap.optString("pubkey", "").lowercase()
        if (wrapPub.length != 64) throw IllegalArgumentException(t("clé publique du wrap manquante"))
        val sealJson = Nip44.decrypt(myPriv, wrapPub, giftWrap.optString("content", ""))
        val seal = JSONObject(sealJson)
        if (seal.optInt("kind", 0) != 13) throw IllegalArgumentException(t("sceau NIP-17 invalide"))
        if (!verifySignedEvent(seal)) throw IllegalArgumentException(t("signature du sceau NIP-17 invalide"))
        val senderPub = seal.optString("pubkey", "").lowercase()
        if (senderPub.length != 64) throw IllegalArgumentException(t("clé publique de l'expéditeur manquante"))
        val rumorJson = Nip44.decrypt(myPriv, senderPub, seal.optString("content", ""))
        val rumor = JSONObject(rumorJson)
        val rumorPub = rumor.optString("pubkey", senderPub).lowercase()
        if (rumorPub != senderPub) throw IllegalArgumentException(t("expéditeur du rumor différent du sceau"))
        val tags = parseTags(rumor.optJSONArray("tags"))
        val pTags = tags.filter { it.isNotEmpty() && it[0] == "p" && it.size >= 2 }.map { it[1] }
        val peer = if (senderPub == myPub.lowercase()) (pTags.firstOrNull() ?: "") else senderPub
        val createdAt = when {
            rumor.optLong("created_at", 0) > 0 -> rumor.optLong("created_at")
            seal.optLong("created_at", 0) > 0 -> seal.optLong("created_at")
            else -> giftWrap.optLong("created_at", 0)
        }
        return UnwrappedDm(
            kind = rumor.optInt("kind", 14),
            sender = senderPub,
            peer = peer,
            content = rumor.optString("content", ""),
            createdAt = createdAt,
            rumorId = rumor.optString("id", ""),
            wrapId = giftWrap.optString("id", ""),
        )
    }
}

package com.proappli.browser.data

import com.proappli.browser.nostr.Bech32
import com.proappli.browser.nostr.NostrCrypto
import com.proappli.browser.nostr.NostrJson
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class ZapException(message: String) : RuntimeException(message)

data class PreparedZap(
    val lud16: String,
    val amountSats: Int,
    val invoice: String,
    val verify: String,
    val zapRequestJson: String,
)

/**
 * Zaps Nostr (NIP-57) simplifiés, miroir de core/zaps.py : le navigateur ne garde aucun secret
 * de portefeuille ; il prépare la demande de zap signée et la facture Lightning, que
 * l'utilisateur paie avec son propre portefeuille (QR ou ouverture lightning:).
 */
object Zaps {
    const val USER_AGENT = "PrivateBrowser-Android/0.2 (+local-first; privacy)"
    private const val DEFAULT_TIMEOUT = 15000
    val ZAP_RELAYS: List<String> = listOf(
        "wss://relay.damus.io",
        "wss://nos.lol",
        "wss://relay.primal.net",
        "wss://nostr.wine",
    )

    fun lud16ToLnurl(lud16: String): String {
        val v = lud16.trim()
        val parts = v.split("@")
        if (parts.size != 2) throw ZapException(t("Adresse Lightning invalide (format nom@domaine)."))
        val name = parts[0].trim()
        val domain = parts[1].trim().lowercase()
        if (name.isEmpty() || domain.isEmpty() || !domain.contains(".")) {
            throw ZapException(t("Adresse Lightning invalide (format nom@domaine)."))
        }
        return "https://$domain/.well-known/lnurlp/" + URLEncoder.encode(name, "UTF-8").replace("+", "%20")
    }

    private fun getJson(url: String): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = DEFAULT_TIMEOUT
            readTimeout = DEFAULT_TIMEOUT
            requestMethod = "GET"
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json, text/plain, */*")
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) throw ZapException(t("Le service Lightning a répondu {0}.", code))
            if (text.length > 512 * 1024) throw ZapException(t("Réponse Lightning trop volumineuse."))
            return JSONObject(text)
        } catch (e: ZapException) {
            throw e
        } catch (e: Exception) {
            throw ZapException(t("Service Lightning injoignable : {0}", e.message ?: t("erreur réseau")))
        } finally {
            conn.disconnect()
        }
    }

    fun fetchPayRequest(lud16: String): JSONObject {
        val data = getJson(lud16ToLnurl(lud16))
        if (data.optString("tag") != "payRequest") {
            throw ZapException(t("Le wallet du destinataire ne renvoie pas une demande de paiement Lightning valide."))
        }
        if (data.optString("callback").isBlank()) {
            throw ZapException(t("Réponse Lightning incomplète (callback manquant)."))
        }
        return data
    }

    fun buildZapRequest(
        privHex: String,
        pubHex: String,
        recipientPubHex: String,
        amountMsat: Long,
        comment: String,
        lud16: String,
        eventId: String = "",
    ): LinkedHashMap<String, Any?> {
        val recipient = recipientPubHex.trim().lowercase()
        if (recipient.length != 64) throw ZapException(t("Destinataire Nostr invalide."))
        if (amountMsat <= 0) throw ZapException(t("Montant de zap invalide."))
        val lnurl = Bech32.lnurlEncode(lud16ToLnurl(lud16))
        val tags = ArrayList<List<String>>()
        tags.add(listOf("relays") + ZAP_RELAYS)
        tags.add(listOf("amount", amountMsat.toString()))
        tags.add(listOf("lnurl", lnurl))
        tags.add(listOf("p", recipient))
        if (eventId.isNotBlank()) tags.add(listOf("e", eventId.trim()))
        val ev = LinkedHashMap<String, Any?>()
        ev["content"] = comment.trim().take(280)
        ev["created_at"] = System.currentTimeMillis() / 1000
        ev["kind"] = 9734
        ev["tags"] = tags
        return NostrCrypto.signEvent(ev, privHex, pubHex)
    }

    fun requestInvoice(payRequest: JSONObject, zapRequest: LinkedHashMap<String, Any?>, amountMsat: Long): JSONObject {
        val callback = payRequest.optString("callback").trim()
        if (callback.isEmpty()) throw ZapException(t("Callback Lightning manquant."))
        if (!callback.startsWith("https://")) throw ZapException(t("Callback Lightning non sécurisé (HTTPS requis)."))
        val zapJson = NostrJson.canonical(zapRequest)
        var lnurl = ""
        val tags = zapRequest["tags"] as? List<*>
        for (tag in tags ?: emptyList<Any?>()) {
            val row = tag as? List<*> ?: continue
            if (row.firstOrNull() == "lnurl") {
                lnurl = row.getOrNull(1)?.toString() ?: ""
                break
            }
        }
        val enc = { s: String -> URLEncoder.encode(s, "UTF-8").replace("+", "%20") }
        val url = callback + (if (callback.contains("?")) "&" else "?") +
            "amount=" + amountMsat +
            "&nostr=" + enc(zapJson) +
            (if (lnurl.isNotEmpty()) "&lnurl=" + enc(lnurl) else "")
        val data = getJson(url)
        if (data.optString("status").uppercase() == "ERROR") {
            throw ZapException(data.optString("reason").ifBlank { t("Le wallet du destinataire a refusé la demande de zap.") })
        }
        if (data.optString("pr").trim().isEmpty()) throw ZapException(t("Aucune facture Lightning retournée."))
        return data
    }

    /** Prépare un zap NIP-57 : demande signée + facture Lightning. Aucun paiement n'est effectué ici. */
    fun prepareZap(
        lud16: String,
        senderPrivHex: String,
        senderPubHex: String,
        amountSats: Int,
        comment: String,
        eventId: String = "",
    ): PreparedZap {
        if (amountSats <= 0) throw ZapException(t("Montant invalide."))
        val amountMsat = amountSats.toLong() * 1000L
        val pay = fetchPayRequest(lud16)
        if (!pay.optBoolean("allowsNostr", false)) {
            throw ZapException(t("Ce wallet ne prend pas en charge les zaps NIP-57 (allowsNostr=false)."))
        }
        val recipientPub = pay.optString("nostrPubkey").trim().lowercase()
        if (recipientPub.length != 64) {
            throw ZapException(t("Le wallet ne fournit pas de clé publique Nostr (nostrPubkey)."))
        }
        val minSend = pay.optLong("minSendable", 0)
        val maxSend = pay.optLong("maxSendable", 0)
        if (minSend > 0 && amountMsat < minSend) {
            throw ZapException(t("Montant trop petit : minimum {0} sats.", maxOf(1L, minSend / 1000)))
        }
        if (maxSend > 0 && amountMsat > maxSend) {
            throw ZapException(t("Montant trop grand : maximum {0} sats.", maxSend / 1000))
        }
        val zapRequest = buildZapRequest(senderPrivHex, senderPubHex, recipientPub, amountMsat, comment, lud16, eventId)
        val invoice = requestInvoice(pay, zapRequest, amountMsat)
        return PreparedZap(
            lud16 = lud16.trim(),
            amountSats = amountSats,
            invoice = invoice.optString("pr").trim(),
            verify = invoice.optString("verify").trim(),
            zapRequestJson = NostrJson.canonical(zapRequest),
        )
    }
}

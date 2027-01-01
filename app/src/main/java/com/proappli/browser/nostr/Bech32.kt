package com.proappli.browser.nostr

import com.proappli.browser.data.t

/**
 * NIP-19 : encodage/décodage bech32 (npub, nsec, note, nprofile).
 * Miroir de core/nostr_nip.py (mêmes règles, checksum bech32 classique).
 */
object Bech32 {
    private const val CHARSET = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"
    private val GEN = intArrayOf(0x3b6a57b2, 0x26508e6d, 0x1ea119fa, 0x3d4233dd, 0x2a1462b3)

    private fun polymod(values: List<Int>): Int {
        var chk = 1
        for (v in values) {
            val b = chk ushr 25
            chk = ((chk and 0x1ffffff) shl 5) xor v
            for (i in 0 until 5) {
                if (((b ushr i) and 1) != 0) chk = chk xor GEN[i]
            }
        }
        return chk
    }

    private fun hrpExpand(hrp: String): List<Int> {
        val out = ArrayList<Int>(hrp.length * 2 + 1)
        for (c in hrp) out.add(c.code ushr 5)
        out.add(0)
        for (c in hrp) out.add(c.code and 31)
        return out
    }

    private fun createChecksum(hrp: String, data: List<Int>): List<Int> {
        val values = hrpExpand(hrp) + data + listOf(0, 0, 0, 0, 0, 0)
        val mod = polymod(values) xor 1
        return (0 until 6).map { (mod ushr (5 * (5 - it))) and 31 }
    }

    private fun encodeWords(hrp: String, data: List<Int>): String {
        val combined = data + createChecksum(hrp, data)
        return hrp + "1" + combined.joinToString("") { CHARSET[it].toString() }
    }

    private fun decodeWords(bech: String): Pair<String, List<Int>>? {
        if (bech.isEmpty()) return null
        for (c in bech) if (c.code < 33 || c.code > 126) return null
        val lower = bech.lowercase()
        val pos = lower.lastIndexOf('1')
        if (pos < 1 || pos + 7 > lower.length || lower.length > 90) return null
        val hrp = lower.substring(0, pos)
        val dataChars = lower.substring(pos + 1)
        val data = ArrayList<Int>(dataChars.length)
        for (c in dataChars) {
            val idx = CHARSET.indexOf(c)
            if (idx < 0) return null
            data.add(idx)
        }
        if (polymod(hrpExpand(hrp) + data) != 1) return null
        return hrp to data.subList(0, data.size - 6)
    }

    private fun convertBits(data: List<Int>, from: Int, to: Int, pad: Boolean): List<Int>? {
        var acc = 0
        var bits = 0
        val out = ArrayList<Int>()
        val maxv = (1 shl to) - 1
        val maxAcc = (1 shl (from + to - 1)) - 1
        for (value in data) {
            if (value < 0 || (value ushr from) != 0) return null
            acc = ((acc shl from) or value) and maxAcc
            bits += from
            while (bits >= to) {
                bits -= to
                out.add((acc ushr bits) and maxv)
            }
        }
        if (pad) {
            if (bits > 0) out.add((acc shl (to - bits)) and maxv)
        } else if (bits >= from || ((acc shl (to - bits)) and maxv) != 0) {
            return null
        }
        return out
    }

    fun nip19Encode(hrp: String, raw: ByteArray): String {
        val data = convertBits(raw.map { it.toInt() and 0xff }, 8, 5, true)
            ?: throw IllegalArgumentException(t("convertbits a échoué"))
        return encodeWords(hrp, data)
    }

    fun nip19Decode(value: String): Pair<String, ByteArray> {
        val (hrp, words) = decodeWords(value.trim())
            ?: throw IllegalArgumentException(t("bech32 invalide"))
        val raw = convertBits(words, 5, 8, false)
            ?: throw IllegalArgumentException(t("charge utile invalide"))
        return hrp to ByteArray(raw.size) { raw[it].toByte() }
    }

    /** LUD-01 : encodage bech32 d'une URL LNURL (même algorithme que core/zaps.lnurl_encode). */
    fun lnurlEncode(url: String): String {
        val data = convertBits(url.toByteArray(Charsets.UTF_8).map { it.toInt() and 0xff }, 8, 5, true)
            ?: throw IllegalArgumentException(t("convertbits a échoué"))
        return encodeWords("lnurl", data)
    }

    fun npubFromHex(pubHex: String): String = nip19Encode("npub", NostrCrypto.hexToBytes(pubHex))

    fun nsecFromHex(privHex: String): String = nip19Encode("nsec", NostrCrypto.hexToBytes(privHex))

    fun hexFromNpub(npub: String): String {
        val (hrp, raw) = nip19Decode(npub)
        if (hrp != "npub" || raw.size != 32) throw IllegalArgumentException(t("pas un npub"))
        return NostrCrypto.bytesToHex(raw)
    }

    fun hexFromNsec(nsec: String): String {
        val (hrp, raw) = nip19Decode(nsec)
        if (hrp != "nsec" || raw.size != 32) throw IllegalArgumentException(t("pas un nsec"))
        return NostrCrypto.bytesToHex(raw)
    }

    private fun parseTlv(raw: ByteArray): Map<Int, List<ByteArray>> {
        val out = LinkedHashMap<Int, MutableList<ByteArray>>()
        var i = 0
        while (i + 2 <= raw.size) {
            val t = raw[i].toInt() and 0xff
            val l = raw[i + 1].toInt() and 0xff
            i += 2
            if (i + l > raw.size) break
            out.getOrPut(t) { ArrayList() }.add(raw.copyOfRange(i, i + l))
            i += l
        }
        return out
    }

    fun pubhexFromNprofile(nprofile: String): String {
        val (hrp, raw) = nip19Decode(nprofile)
        if (hrp != "nprofile") throw IllegalArgumentException(t("pas un nprofile"))
        val val0 = parseTlv(raw)[0]?.firstOrNull() ?: throw IllegalArgumentException(t("nprofile sans clé"))
        if (val0.size != 32) throw IllegalArgumentException(t("nprofile : clé invalide"))
        return NostrCrypto.bytesToHex(val0)
    }

    fun normalizePubkeyHex(value: String): String {
        val v = value.trim().lowercase()
        if (v.length == 64 && v.all { it in "0123456789abcdef" }) return v
        if (v.length == 66 && (v.startsWith("02") || v.startsWith("03")) && v.drop(2).all { it in "0123456789abcdef" }) {
            return v.substring(2)
        }
        throw IllegalArgumentException(t("clé publique hex invalide"))
    }

    /** Accepte npub, nprofile, hex 64 (ou 66 compressé), préfixe nostr: optionnel. */
    fun pubhexFromAny(value: String): String {
        var v = value.trim()
        if (v.isEmpty()) throw IllegalArgumentException(t("valeur vide"))
        if (v.lowercase().startsWith("nostr:")) v = v.substring(6).trim()
        v = v.filterNot { it.isWhitespace() }
        val low = v.lowercase()
        return when {
            low.startsWith("npub1") -> hexFromNpub(v)
            low.startsWith("nprofile1") -> pubhexFromNprofile(v)
            else -> normalizePubkeyHex(v)
        }
    }

    private val ADDRESS = Regex("npub1[02-9ac-hj-np-z]{58}|nprofile1[02-9ac-hj-np-z]{50,}", RegexOption.IGNORE_CASE)

    /** Première adresse valide d'un texte quelconque (SMS, e-mail, lien nostr:) ; "" sinon. Même coupée sur deux lignes. */
    fun findAddress(text: String): String =
        sequenceOf(text, text.replace(Regex("[\\s>]+"), ""))
            .flatMap { ADDRESS.findAll(it) }
            .map { it.value.lowercase() }
            .firstOrNull { runCatching { pubhexFromAny(it) }.isSuccess }
            .orEmpty()
}

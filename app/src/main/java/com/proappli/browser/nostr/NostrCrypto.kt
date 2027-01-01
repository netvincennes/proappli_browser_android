package com.proappli.browser.nostr

import com.proappli.browser.data.t
import org.bouncycastle.asn1.sec.SECNamedCurves
import org.bouncycastle.math.ec.ECPoint
import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cryptographie Nostr minimale (mêmes algorithmes que core/nostr_nip.py et core/nostr_nip04.py) :
 *  - secp256k1 : génération de clés et clé publique x-only
 *  - BIP-340 : signature Schnorr (NIP-01)
 *  - NIP-19 : encodage bech32 (Bech32.kt)
 *  - NIP-04 : ECDH x-coordonnée + AES-256-CBC (format base64?iv=base64)
 *  - NIP-01 : id d'événement = sha256 du JSON canonique
 */
object NostrCrypto {
    private val params = SECNamedCurves.getByName("secp256k1")
    private val curve = params.curve
    private val G: ECPoint = params.g
    val N: BigInteger = params.n
    private val FIELD_P: BigInteger = curve.field.characteristic
    private val secureRandom = SecureRandom()

    fun hexToBytes(hex: String): ByteArray {
        val h = hex.trim()
        require(h.length % 2 == 0) { "hex invalide" }
        return ByteArray(h.length / 2) { i ->
            h.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    fun bytesToHex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) sb.append(String.format("%02x", b.toInt() and 0xff))
        return sb.toString()
    }

    private fun bytes32(v: BigInteger): ByteArray {
        val raw = v.toByteArray()
        val out = ByteArray(32)
        if (raw.size == 32) return raw
        if (raw.size > 32) {
            System.arraycopy(raw, raw.size - 32, out, 0, 32)
        } else {
            System.arraycopy(raw, 0, out, 32 - raw.size, raw.size)
        }
        return out
    }

    private fun int(b: ByteArray): BigInteger = BigInteger(1, b)

    private fun sha256(vararg parts: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        for (p in parts) md.update(p)
        return md.digest()
    }

    fun sha256Hex(data: ByteArray): String = bytesToHex(sha256(data))

    private fun taggedHash(tag: String, vararg msgs: ByteArray): ByteArray {
        val th = sha256(tag.toByteArray(Charsets.UTF_8))
        return sha256(th, th, *msgs)
    }

    fun generatePrivKeyHex(): String {
        while (true) {
            val b = ByteArray(32)
            secureRandom.nextBytes(b)
            val d = int(b)
            if (d > BigInteger.ZERO && d < N) return bytesToHex(b)
        }
    }

    private fun liftX(x32: ByteArray): ECPoint? {
        if (x32.size != 32) return null
        return try {
            val compressed = ByteArray(33)
            compressed[0] = 0x02
            System.arraycopy(x32, 0, compressed, 1, 32)
            val p = curve.decodePoint(compressed).normalize()
            if (p.isInfinity) null else p
        } catch (_: Exception) {
            null
        }
    }

    private fun pubPointFromPriv(priv: ByteArray): ECPoint {
        val d = int(priv)
        if (d <= BigInteger.ZERO || d >= N) throw IllegalArgumentException(t("clé privée invalide"))
        return G.multiply(d).normalize()
    }

    fun pubkeyHexFromPriv(privHex: String): String {
        val p = pubPointFromPriv(hexToBytes(privHex))
        return bytesToHex(bytes32(p.affineXCoord.toBigInteger()))
    }

    /** BIP-340 sign (auxRand aléatoire si absent, comme le bureau). */
    fun schnorrSign(msg32: ByteArray, priv32: ByteArray, auxRand: ByteArray? = null): ByteArray {
        require(msg32.size == 32 && priv32.size == 32) { "msg et clé privée : 32 octets attendus" }
        val d0 = int(priv32)
        require(d0 > BigInteger.ZERO && d0 < N) { t("clé privée invalide") }
        val pk = pubPointFromPriv(priv32)
        val px = bytes32(pk.affineXCoord.toBigInteger())
        val d = if (pk.affineYCoord.toBigInteger().testBit(0)) N.subtract(d0) else d0
        val aux = auxRand ?: ByteArray(32).also { secureRandom.nextBytes(it) }
        val dBytes = bytes32(d)
        val t = ByteArray(32) { (dBytes[it].toInt() xor taggedHash("BIP0340/aux", aux)[it].toInt()).toByte() }
        val k0 = int(taggedHash("BIP0340/nonce", t, px, msg32)).mod(N)
        require(k0 != BigInteger.ZERO) { "nonce nul" }
        val rPoint = G.multiply(k0).normalize()
        val rx = bytes32(rPoint.affineXCoord.toBigInteger())
        val k = if (rPoint.affineYCoord.toBigInteger().testBit(0)) N.subtract(k0) else k0
        val e = int(taggedHash("BIP0340/challenge", rx, px, msg32)).mod(N)
        val s = k.add(e.multiply(d)).mod(N)
        val sig = rx + bytes32(s)
        require(schnorrVerify(msg32, px, sig)) { "auto-vérification de la signature échouée" }
        return sig
    }

    fun schnorrVerify(msg32: ByteArray, pub32: ByteArray, sig64: ByteArray): Boolean {
        return try {
            if (msg32.size != 32 || pub32.size != 32 || sig64.size != 64) return false
            val pk = liftX(pub32) ?: return false
            val r = int(sig64.copyOfRange(0, 32))
            val s = int(sig64.copyOfRange(32, 64))
            if (r >= FIELD_P || s >= N) return false
            val e = int(taggedHash("BIP0340/challenge", sig64.copyOfRange(0, 32), pub32, msg32)).mod(N)
            val rPoint = G.multiply(s).add(pk.multiply(N.subtract(e).mod(N))).normalize()
            if (rPoint.isInfinity) return false
            if (rPoint.affineYCoord.toBigInteger().testBit(0)) return false
            bytes32(rPoint.affineXCoord.toBigInteger()).contentEquals(sig64.copyOfRange(0, 32))
        } catch (_: Exception) {
            false
        }
    }

    // ---- NIP-04 ----

    /** Coordonnée x (32 octets) du point partagé ECDH secp256k1 (x-only lift_x, y pair). */
    fun sharedSecretX(privHex: String, pubHex: String): ByteArray {
        val pub = liftX(hexToBytes(pubHex)) ?: throw IllegalArgumentException(t("clé publique invalide"))
        val d = int(hexToBytes(privHex))
        if (d <= BigInteger.ZERO || d >= N) throw IllegalArgumentException(t("clé privée invalide"))
        val shared = pub.multiply(d).normalize()
        if (shared.isInfinity) throw IllegalArgumentException("point partagé à l'infini")
        return bytes32(shared.affineXCoord.toBigInteger())
    }

    fun nip04Encrypt(privHex: String, pubHex: String, plaintext: String): String {
        val key = sharedSecretX(privHex, pubHex)
        val iv = ByteArray(16).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        val ct = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val enc = Base64.getEncoder()
        return enc.encodeToString(ct) + "?iv=" + enc.encodeToString(iv)
    }

    fun nip04Decrypt(privHex: String, pubHex: String, content: String): String {
        if (!content.contains("?iv=")) throw IllegalArgumentException("pas au format NIP-04")
        val (ctB64, ivB64) = content.split("?iv=", limit = 2)
        val key = sharedSecretX(privHex, pubHex)
        val dec = Base64.getDecoder()
        val ct = dec.decode(ctB64.trim())
        val iv = dec.decode(ivB64.trim())
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    // ---- NIP-01 ----

    fun eventId(pubkeyHex: String, createdAt: Long, kind: Int, tags: List<List<String>>, content: String): String {
        val payload: Any = listOf(0, pubkeyHex, createdAt, kind, tags, content)
        return sha256Hex(NostrJson.canonical(payload).toByteArray(Charsets.UTF_8))
    }

    /** Signe un événement (map façon JSON) et renvoie la map complète, ordre stable. */
    fun signEvent(event: Map<String, Any?>, privHex: String, pubHex: String): LinkedHashMap<String, Any?> {
        val content = event["content"]?.toString() ?: ""
        val createdAt = (event["created_at"] as? Number)?.toLong() ?: (System.currentTimeMillis() / 1000)
        val kind = (event["kind"] as? Number)?.toInt() ?: 1
        val tags = parseTags(event["tags"])
        val id = eventId(pubHex, createdAt, kind, tags, content)
        val sig = bytesToHex(schnorrSign(hexToBytes(id), hexToBytes(privHex)))
        return linkedMapOf(
            "pubkey" to pubHex,
            "created_at" to createdAt,
            "kind" to kind,
            "tags" to tags,
            "content" to content,
            "id" to id,
            "sig" to sig,
        )
    }

    private fun parseTags(value: Any?): List<List<String>> {
        if (value !is List<*>) return emptyList()
        return value.mapNotNull { tag ->
            when (tag) {
                is List<*> -> tag.map { it?.toString() ?: "" }
                is Array<*> -> tag.map { it?.toString() ?: "" }
                else -> null
            }
        }
    }
}

/**
 * JSON canonique pour l'id d'événement NIP-01 : mêmes règles que json.dumps(ensure_ascii=False,
 * separators=(',', ':')) côté bureau (pas d'espaces, "/" non échappé, unicode conservé).
 */
object NostrJson {
    fun canonical(value: Any?): String = when (value) {
        null -> "null"
        is Boolean -> value.toString()
        is Number -> numberToString(value)
        is String -> quote(value)
        is Map<*, *> -> value.entries.joinToString(",", "{", "}") { (k, v) -> quote(k.toString()) + ":" + canonical(v) }
        is Iterable<*> -> value.joinToString(",", "[", "]") { canonical(it) }
        is Array<*> -> value.joinToString(",", "[", "]") { canonical(it) }
        else -> quote(value.toString())
    }

    private fun numberToString(n: Number): String {
        return when (n) {
            is Double, is Float -> {
                val d = n.toDouble()
                if (d == Math.floor(d) && !d.isInfinite()) d.toLong().toString() else d.toString()
            }
            else -> n.toLong().toString()
        }
    }

    fun quote(s: String): String {
        val sb = StringBuilder(s.length + 2)
        sb.append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000c' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (c.code < 0x20) sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
            }
        }
        sb.append('"')
        return sb.toString()
    }
}

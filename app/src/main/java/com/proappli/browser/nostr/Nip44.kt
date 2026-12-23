package com.proappli.browser.nostr

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.floor

/**
 * NIP-44 v2 (chiffrement des messages privés) : miroir de core/nostr_nip44.py.
 * conversation_key = HKDF-extract(salt="nip44-v2", ikm=x ECDH)
 * clés = HKDF-expand(conv_key, nonce, 76) → ChaCha20 (IETF) + HMAC-SHA256.
 */
object Nip44 {
    private const val VERSION = 2
    private val secureRandom = SecureRandom()

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    private fun hkdfExtract(salt: ByteArray, ikm: ByteArray): ByteArray = hmacSha256(salt, ikm)

    private fun hkdfExpand(prk: ByteArray, info: ByteArray, length: Int): ByteArray {
        val out = ArrayList<Byte>(length)
        var t = ByteArray(0)
        var c = 1
        while (out.size < length) {
            val msg = t + info + byteArrayOf(c.toByte())
            t = hmacSha256(prk, msg)
            for (b in t) out.add(b)
            c++
        }
        return out.take(length).toByteArray()
    }

    fun conversationKey(privHex: String, pubHex: String): ByteArray {
        val sharedX = NostrCrypto.sharedSecretX(privHex, pubHex)
        return hkdfExtract("nip44-v2".toByteArray(Charsets.UTF_8), sharedX)
    }

    private fun messageKeys(convKey: ByteArray, nonce: ByteArray): Triple<ByteArray, ByteArray, ByteArray> {
        require(nonce.size == 32) { "nonce invalide" }
        val keys = hkdfExpand(convKey, nonce, 76)
        return Triple(keys.copyOfRange(0, 32), keys.copyOfRange(32, 44), keys.copyOfRange(44, 76))
    }

    fun calcPaddedLen(n: Int): Int {
        require(n in 1..65535) { "longueur de texte invalide" }
        if (n <= 32) return 32
        val nextPower = Integer.highestOneBit(n - 1) shl 1
        val chunk = if (nextPower <= 256) 32 else nextPower / 8
        return chunk * (((n - 1) / chunk) + 1)
    }

    private fun pad(plaintext: String): ByteArray {
        val data = plaintext.toByteArray(Charsets.UTF_8)
        val n = data.size
        require(n in 1..65535) { "longueur de texte invalide" }
        val paddedLen = calcPaddedLen(n)
        val out = ByteArray(2 + paddedLen)
        out[0] = ((n ushr 8) and 0xff).toByte()
        out[1] = (n and 0xff).toByte()
        System.arraycopy(data, 0, out, 2, n)
        return out
    }

    private fun unpad(padded: ByteArray): String {
        require(padded.size >= 2) { "données rembourrées invalides" }
        val n = ((padded[0].toInt() and 0xff) shl 8) or (padded[1].toInt() and 0xff)
        require(n in 1..(padded.size - 2)) { "rembourrage invalide" }
        val rest = padded.size - 2 - n
        if (padded.size != 2 + calcPaddedLen(n)) throw IllegalArgumentException("longueur de rembourrage invalide")
        for (i in 2 + n until padded.size) {
            if (padded[i].toInt() != 0) throw IllegalArgumentException("octets de rembourrage non nuls")
        }
        return String(padded, 2, n, Charsets.UTF_8)
    }

    // ---- ChaCha20 (RFC 8439 / IETF), 32 octets de clé, 12 octets de nonce ----

    private fun rotl(v: Int, c: Int): Int = (v shl c) or (v ushr (32 - c))

    private fun quarterRound(s: IntArray, a: Int, b: Int, c: Int, d: Int) {
        s[a] += s[b]; s[d] = rotl(s[d] xor s[a], 16)
        s[c] += s[d]; s[b] = rotl(s[b] xor s[c], 12)
        s[a] += s[b]; s[d] = rotl(s[d] xor s[a], 8)
        s[c] += s[d]; s[b] = rotl(s[b] xor s[c], 7)
    }

    private fun leInt(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xff) or ((b[off + 1].toInt() and 0xff) shl 8) or
            ((b[off + 2].toInt() and 0xff) shl 16) or ((b[off + 3].toInt() and 0xff) shl 24)

    private fun chacha20Block(key: ByteArray, counter: Int, nonce: ByteArray): ByteArray {
        require(key.size == 32 && nonce.size == 12)
        val state = IntArray(16)
        state[0] = 0x61707865
        state[1] = 0x3320646e
        state[2] = 0x79622d32
        state[3] = 0x6b206574
        for (i in 0 until 8) state[4 + i] = leInt(key, i * 4)
        state[12] = counter
        for (i in 0 until 3) state[13 + i] = leInt(nonce, i * 4)
        val w = state.copyOf()
        for (i in 0 until 10) {
            quarterRound(w, 0, 4, 8, 12)
            quarterRound(w, 1, 5, 9, 13)
            quarterRound(w, 2, 6, 10, 14)
            quarterRound(w, 3, 7, 11, 15)
            quarterRound(w, 0, 5, 10, 15)
            quarterRound(w, 1, 6, 11, 12)
            quarterRound(w, 2, 7, 8, 13)
            quarterRound(w, 3, 4, 9, 14)
        }
        val out = ByteArray(64)
        for (i in 0 until 16) {
            val v = w[i] + state[i]
            out[i * 4] = v.toByte()
            out[i * 4 + 1] = (v ushr 8).toByte()
            out[i * 4 + 2] = (v ushr 16).toByte()
            out[i * 4 + 3] = (v ushr 24).toByte()
        }
        return out
    }

    private fun chacha20Xor(key: ByteArray, nonce: ByteArray, data: ByteArray): ByteArray {
        val out = ByteArray(data.size)
        var counter = 0
        var i = 0
        while (i < data.size) {
            val block = chacha20Block(key, counter, nonce)
            val n = minOf(64, data.size - i)
            for (j in 0 until n) out[i + j] = (data[i + j].toInt() xor block[j].toInt()).toByte()
            i += 64
            counter++
        }
        return out
    }

    fun encrypt(privHex: String, pubHex: String, plaintext: String): String {
        val nonce = ByteArray(32).also { secureRandom.nextBytes(it) }
        return encryptWithNonce(privHex, pubHex, plaintext, nonce)
    }

    /** Nonce imposé (tests de vecteurs) ; jamais réutiliser un nonce en usage réel. */
    fun encryptWithNonce(privHex: String, pubHex: String, plaintext: String, nonce: ByteArray): String {
        val convKey = conversationKey(privHex, pubHex)
        val (chachaKey, chachaNonce, hmacKey) = messageKeys(convKey, nonce)
        val padded = pad(plaintext)
        val ciphertext = chacha20Xor(chachaKey, chachaNonce, padded)
        val mac = hmacSha256(hmacKey, nonce + ciphertext)
        val payload = ByteArray(1 + 32 + ciphertext.size + 32)
        payload[0] = VERSION.toByte()
        System.arraycopy(nonce, 0, payload, 1, 32)
        System.arraycopy(ciphertext, 0, payload, 33, ciphertext.size)
        System.arraycopy(mac, 0, payload, 33 + ciphertext.size, 32)
        return Base64.getEncoder().encodeToString(payload)
    }

    fun decrypt(privHex: String, pubHex: String, payloadB64: String): String {
        val raw = try {
            Base64.getDecoder().decode(payloadB64.trim())
        } catch (_: Exception) {
            throw IllegalArgumentException("charge NIP-44 invalide")
        }
        if (raw.size < 99) throw IllegalArgumentException("charge NIP-44 invalide")
        if (raw[0].toInt() != VERSION) throw IllegalArgumentException("version NIP-44 non supportée")
        val nonce = raw.copyOfRange(1, 33)
        val mac = raw.copyOfRange(raw.size - 32, raw.size)
        val ciphertext = raw.copyOfRange(33, raw.size - 32)
        val convKey = conversationKey(privHex, pubHex)
        val (chachaKey, chachaNonce, hmacKey) = messageKeys(convKey, nonce)
        val expected = hmacSha256(hmacKey, nonce + ciphertext)
        if (!MessageDigest.isEqual(expected, mac)) throw IllegalArgumentException("MAC NIP-44 incorrect")
        val padded = chacha20Xor(chachaKey, chachaNonce, ciphertext)
        return unpad(padded)
    }
}

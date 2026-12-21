package com.proappli.browser.nostr

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Chiffrement des secrets du profil avec une clé gardée par Android Keystore (AES-256-GCM).
 * Équivalent Android de core/secret_box.py (trousseau Linux / DPAPI Windows).
 * Le préfixe "pbsec1:" est le même que sur le bureau : un fichier de profil copié
 * reste reconnu comme chiffré (la clé, elle, ne quitte pas l'appareil).
 */
class SecretCipher(private val alias: String = "proappli_browser_profile_key") {

    companion object {
        const val PREFIX = "pbsec1:"
        fun isEncrypted(value: String?): Boolean = value != null && value.startsWith(PREFIX)
    }

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    @Synchronized
    fun encrypt(plaintext: String, aad: String = ""): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        if (aad.isNotEmpty()) cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        val ct = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return PREFIX + Base64.getEncoder().encodeToString(iv + ct)
    }

    /** Renvoie null si la valeur est illisible (clé perdue) ; la valeur chiffrée doit alors être gardée telle quelle. */
    @Synchronized
    fun decrypt(value: String, aad: String = ""): String? {
        if (!isEncrypted(value)) return value
        return try {
            val raw = Base64.getDecoder().decode(value.removePrefix(PREFIX))
            if (raw.size < 12 + 16) return null
            val iv = raw.copyOfRange(0, 12)
            val ct = raw.copyOfRange(12, raw.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            if (aad.isNotEmpty()) cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }
}

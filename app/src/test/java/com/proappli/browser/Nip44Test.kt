package com.proappli.browser

import com.proappli.browser.nostr.Nip44
import com.proappli.browser.nostr.NostrCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Vecteurs NIP-44 v2 calculés avec core/nostr_nip44.py du dépôt private-browser. */
class Nip44Test {
    private val alicePriv = "0000000000000000000000000000000000000000000000000000000000000003"
    private val alicePub = "f9308a019258c31049344f85f89d5229b531c845836f99b08601f113bce036f9"
    private val bobPriv = "0000000000000000000000000000000000000000000000000000000000000005"
    private val bobPub = "2f8bde4d1a07209355b4a7250a5c5128e88b84bddc619ab7cba8d569b240efe4"
    private val vectorB64 = "AgABAgMEBQYHCAkKCwwNDg8QERITFBUWFxgZGhscHR4fd+QO1Bkgo9iUr3t99xbT9tIBnHjG1o6MlG6hRH7+Qu/Te4FPGuGsSdWUdzN2VSuB+N7YurWz+cPQTImJi7glflJu"

    @Test
    fun conversationKeyAndMessageKeysMatchDesktop() {
        assertEquals(
            "49ee34f4238ceaf33d8e41e65bf9275e8001758244b7ba8b8bf0ce9b43687c8d",
            NostrCrypto.bytesToHex(Nip44.conversationKey(alicePriv, bobPub)),
        )
    }

    @Test
    fun deterministicVectorEncryptsAndDecryptsLikeDesktop() {
        val nonce = ByteArray(32) { it.toByte() }
        val encrypted = Nip44.encryptWithNonce(alicePriv, bobPub, "Bonjour NIP-44 é", nonce)
        assertEquals(vectorB64, encrypted)
        assertEquals("Bonjour NIP-44 é", Nip44.decrypt(bobPriv, alicePub, vectorB64))
    }

    @Test
    fun randomRoundTripAndPaddingLengths() {
        val msg = "x".repeat(700)
        val enc = Nip44.encrypt(alicePriv, bobPub, msg)
        assertEquals(msg, Nip44.decrypt(bobPriv, alicePub, enc))
        assertEquals(32, Nip44.calcPaddedLen(1))
        assertEquals(32, Nip44.calcPaddedLen(32))
        assertEquals(64, Nip44.calcPaddedLen(33))
        assertEquals(128, Nip44.calcPaddedLen(100))
        assertEquals(768, Nip44.calcPaddedLen(700))
    }

    @Test
    fun tamperedPayloadIsRejected() {
        val enc = Nip44.encrypt(alicePriv, bobPub, "secret")
        val raw = java.util.Base64.getDecoder().decode(enc)
        raw[raw.size - 1] = (raw[raw.size - 1].toInt() xor 1).toByte()
        try {
            Nip44.decrypt(bobPriv, alicePub, java.util.Base64.getEncoder().encodeToString(raw))
            fail("MAC invalide accepté")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("MAC"))
        }
    }
}

package com.proappli.browser

import com.proappli.browser.data.NostrEvents
import com.proappli.browser.nostr.Nip17
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class Nip17Test {
    private val alicePriv = "0000000000000000000000000000000000000000000000000000000000000003"
    private val alicePub = "f9308a019258c31049344f85f89d5229b531c845836f99b08601f113bce036f9"
    private val bobPriv = "0000000000000000000000000000000000000000000000000000000000000005"
    private val bobPub = "2f8bde4d1a07209355b4a7250a5c5128e88b84bddc619ab7cba8d569b240efe4"

    @Test
    fun recipientUnwrapsGiftWrap() {
        val wrap = NostrEvents.toJson(Nip17.buildDm(alicePriv, alicePub, bobPub, "Bonjour Bob"))
        assertEquals(1059, wrap.optInt("kind"))
        val un = Nip17.unwrap(wrap, bobPriv, bobPub)
        assertEquals("Bonjour Bob", un.content)
        assertEquals(alicePub, un.sender)
        assertEquals(alicePub, un.peer)
        assertEquals(14, un.kind)
        // Le destinataire ne peut pas lire un wrap qui ne lui est pas adressé.
        try {
            Nip17.unwrap(wrap, alicePriv, alicePub)
            fail("wrap d'un autre destinataire déballé")
        } catch (_: Exception) {
        }
    }

    @Test
    fun senderCopyIsReadableBySender() {
        val wrap = NostrEvents.toJson(Nip17.buildDmForSenderCopy(alicePriv, alicePub, bobPub, "Copie expéditeur"))
        val un = Nip17.unwrap(wrap, alicePriv, alicePub)
        assertEquals(alicePub, un.sender)
        assertEquals(bobPub, un.peer)
        assertEquals("Copie expéditeur", un.content)
    }

    @Test
    fun tamperedWrapIsRejected() {
        val wrap = NostrEvents.toJson(Nip17.buildDm(alicePriv, alicePub, bobPub, "secret"))
        wrap.put("content", "AAAA" + wrap.getString("content").drop(4))
        try {
            Nip17.unwrap(wrap, bobPriv, bobPub)
            fail("wrap altéré accepté")
        } catch (_: Exception) {
        }
        val wrap2 = NostrEvents.toJson(Nip17.buildDm(alicePriv, alicePub, bobPub, "secret"))
        wrap2.put("sig", "00".repeat(64))
        try {
            Nip17.unwrap(wrap2, bobPriv, bobPub)
            fail("signature altérée acceptée")
        } catch (_: Exception) {
        }
        assertTrue(true)
    }
}

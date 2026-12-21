package com.proappli.browser

import com.proappli.browser.nostr.Bech32
import com.proappli.browser.nostr.NostrCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Vecteurs calculés avec core/nostr_nip.py et core/nostr_nip04.py du dépôt private-browser. */
class NostrCryptoTest {

    private val priv = "0000000000000000000000000000000000000000000000000000000000000003"
    private val pub = "f9308a019258c31049344f85f89d5229b531c845836f99b08601f113bce036f9"
    private val recipientPriv = "0000000000000000000000000000000000000000000000000000000000000005"
    private val recipientPub = "2f8bde4d1a07209355b4a7250a5c5128e88b84bddc619ab7cba8d569b240efe4"

    @Test
    fun pubkeyAndNip19MatchDesktop() {
        assertEquals(pub, NostrCrypto.pubkeyHexFromPriv(priv))
        val nsec = Bech32.nsecFromHex(priv)
        val npub = Bech32.npubFromHex(pub)
        assertEquals("nsec1qqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqps52s3re", nsec)
        assertEquals("npub1lycg5qvjtrp3qjf5f7zl382j9x6nrjz9sdhenvyxq8c3808qxmus6gq266", npub)
        assertEquals(priv, Bech32.hexFromNsec(nsec))
        assertEquals(pub, Bech32.hexFromNpub(npub))
        assertEquals(pub, Bech32.pubhexFromAny(npub))
        assertEquals(pub, Bech32.pubhexFromAny("nostr:$npub"))
        assertEquals(pub, Bech32.pubhexFromAny(pub))
    }

    @Test
    fun nprofileDecoding() {
        // TLV : type 0 (clé publique), longueur 32, valeur pub.
        val tlv = byteArrayOf(0, 32) + NostrCrypto.hexToBytes(pub)
        val nprofile = Bech32.nip19Encode("nprofile", tlv)
        assertEquals(pub, Bech32.pubhexFromAny(nprofile))
    }

    @Test
    fun bip340SignMatchesVector() {
        val sig = NostrCrypto.schnorrSign(ByteArray(32), NostrCrypto.hexToBytes(priv), ByteArray(32))
        assertEquals(
            "e907831f80848d1069a5371b402410364bdf1c5f8307b0084c55f1ce2dca821525f66a4a85ea8b71e482a74f382d2ce5ebeee8fdb2172f477df4900d310536c0",
            NostrCrypto.bytesToHex(sig)
        )
        assertTrue(NostrCrypto.schnorrVerify(ByteArray(32), NostrCrypto.hexToBytes(pub), sig))
        val tampered = sig.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }
        assertFalse(NostrCrypto.schnorrVerify(ByteArray(32), NostrCrypto.hexToBytes(pub), tampered))
    }

    @Test
    fun eventIdAndSignatureMatchDesktop() {
        val event = mapOf<String, Any?>(
            "kind" to 1,
            "content" to "Bonjour Nostr é / \"quote\"\nline",
            "tags" to listOf(listOf("e", "abcd"), listOf("p", pub)),
            "created_at" to 1700000000L,
            "pubkey" to pub,
        )
        val signed = NostrCrypto.signEvent(event, priv, pub)
        // id identique au bureau (JSON canonique) ; la signature BIP-340 utilise un aux aléatoire,
        // on vérifie donc sa validité au lieu de comparer un octet-à-octet non déterministe.
        assertEquals("fc4ef1f8127613cc406b7dd318caabe354855ee9ba37919ab3f8d169a6f079fb", signed["id"])
        val sig = NostrCrypto.hexToBytes(signed["sig"] as String)
        assertTrue(
            NostrCrypto.schnorrVerify(
                NostrCrypto.hexToBytes(signed["id"] as String),
                NostrCrypto.hexToBytes(pub),
                sig
            )
        )
    }

    @Test
    fun nip04DecryptsDesktopVectorAndRoundTrips() {
        val vec = "P7exd0PEIR8Q4i/kZb1zz4PKInQCGXtjL0IksbbyZuo=?iv=AAECAwQFBgcICQoLDA0ODw=="
        assertEquals("secret message é", NostrCrypto.nip04Decrypt(recipientPriv, pub, vec))
        assertEquals(recipientPub, NostrCrypto.pubkeyHexFromPriv(recipientPriv))
        val enc = NostrCrypto.nip04Encrypt(priv, recipientPub, "bonjour privé")
        assertTrue(enc.contains("?iv="))
        assertEquals("bonjour privé", NostrCrypto.nip04Decrypt(recipientPriv, pub, enc))
    }
}

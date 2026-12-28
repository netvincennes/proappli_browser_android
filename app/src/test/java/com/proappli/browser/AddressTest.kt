package com.proappli.browser

import com.proappli.browser.nostr.Bech32
import org.junit.Assert.assertEquals
import org.junit.Test

class AddressTest {
    private val npub = "npub1jj9cn042kzz3gczm4k6j9awzl448xzprj6jnmyq9wawxzuyqz5rsh4rp34"

    @Test
    fun findsAddressInAnyText() {
        assertEquals(npub, Bech32.findAddress("Salut ! Mon adresse : $npub, à bientôt"))
        assertEquals(npub, Bech32.findAddress("nostr:$npub"))
        assertEquals(npub, Bech32.findAddress(npub.uppercase()))
        assertEquals(npub, Bech32.findAddress("voici " + npub.take(30) + "\r\n> " + npub.drop(30)))
    }

    @Test
    fun refusesWrongOrSecretKeys() {
        assertEquals("", Bech32.findAddress(npub.dropLast(1) + "5"))
        assertEquals("", Bech32.findAddress("nsec1" + "q".repeat(58)))
        assertEquals("", Bech32.findAddress("bonjour"))
    }
}

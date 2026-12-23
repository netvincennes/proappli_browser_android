package com.proappli.browser

import com.proappli.browser.data.ZapException
import com.proappli.browser.data.Zaps
import com.proappli.browser.nostr.Bech32
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/** Vecteurs LNURL calculés avec core/zaps.py du dépôt private-browser. */
class ZapsTest {

    @Test
    fun lud16ToLnurlAndBech32MatchDesktop() {
        assertEquals(
            "https://blink.sv/.well-known/lnurlp/proappli",
            Zaps.lud16ToLnurl("proappli@blink.sv"),
        )
        assertEquals(
            "https://proappli.com/.well-known/lnurlp/proappli",
            Zaps.lud16ToLnurl("  proappli@PROAPPLI.com  "),
        )
        assertEquals(
            "https://blink.sv/.well-known/lnurlp/ProAppli",
            Zaps.lud16ToLnurl("ProAppli@blink.sv"),
        )
        assertEquals(
            "lnurl1dp68gurn8ghj7urjdashqurvdyhxxmmd9uh8wetvdskkkmn0wahz7mrww4excup0wpex7ctswpkxjyxd535",
            Bech32.lnurlEncode("https://proappli.com/.well-known/lnurlp/proappli"),
        )
        assertEquals(
            "lnurl1dp68gurn8ghj7cnvd9hxktnnwchjuam9d3kz66mwdamkutmvde6hymrs9ac8ymmpwpcxc6g4z6u3h",
            Bech32.lnurlEncode("https://blink.sv/.well-known/lnurlp/proappli"),
        )
    }

    @Test
    fun invalidLightningAddressIsRejected() {
        for (bad in listOf("", "proappli", "@blink.sv", "proappli@", "a@b@c", "x@localhost")) {
            try {
                Zaps.lud16ToLnurl(bad)
                fail("adresse acceptée : $bad")
            } catch (_: ZapException) {
            }
        }
    }
}

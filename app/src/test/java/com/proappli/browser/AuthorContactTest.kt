package com.proappli.browser

import com.proappli.browser.data.AuthorContact
import com.proappli.browser.nostr.Bech32
import org.junit.Assert.assertEquals
import org.junit.Test

class AuthorContactTest {
    @Test
    fun npubEtCleConcordent() {
        assertEquals(AuthorContact.PUBKEY, Bech32.pubhexFromAny(AuthorContact.NPUB))
    }
}

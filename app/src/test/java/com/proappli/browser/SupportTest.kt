package com.proappli.browser

import com.proappli.browser.data.BrowserSettings
import com.proappli.browser.data.SettingsStore
import com.proappli.browser.data.Support
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportTest {
    @Test
    fun demandeAuBonMoment() {
        assertFalse(Support.isDue(0, 1000, false))
        assertFalse(Support.isDue(1001, 1000, false))
        assertTrue(Support.isDue(1000, 1000, false))
        assertFalse(Support.isDue(1000, 1000, true))
    }

    @Test
    fun dateRelue() {
        val f = File.createTempFile("settings", ".json")
        SettingsStore(f).save(BrowserSettings(support_next = 1_800_000_000L))
        assertEquals(1_800_000_000L, SettingsStore(f).load().support_next)
        assertEquals("bottom", SettingsStore(f).load().bar_position)       // barre du bas par défaut
        SettingsStore(f).save(BrowserSettings(bar_position = "top"))
        assertEquals("top", SettingsStore(f).load().bar_position)
        f.delete()
    }
}

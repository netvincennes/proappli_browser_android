package com.proappli.browser

import com.proappli.browser.browser.InternalPage
import com.proappli.browser.ui.HomeTiles
import com.proappli.browser.ui.MenuAction
import com.proappli.browser.ui.MenuTiles
import com.proappli.browser.ui.TextZoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Une page ou une action retirée du menu par erreur fait échouer ces tests. */
class MenuTest {
    @Test
    fun chaquePageEstDansLeMenu() {
        val urls = MenuTiles.ALL.map { it.url }.toSet()
        // L'accueil a son bouton dans la barre ; « indisponible » n'est pas une page que l'on ouvre soi-même.
        val missing = InternalPage.entries.filter { it != InternalPage.HOME && it != InternalPage.UNAVAILABLE }
            .filter { "pb://" + it.name.lowercase() !in urls }
        assertTrue("Pages absentes du menu : $missing", missing.isEmpty())
        assertTrue(HomeTiles.DISCOVER.all { it.url in urls } && HomeTiles.TALK.all { it.url in urls })
    }

    @Test
    fun chaqueActionEstDansLeMenuUneSeuleFois() {
        assertEquals(MenuAction.entries.toSet(), MenuTiles.ALL.mapNotNull { it.action }.toSet())
        assertEquals(MenuTiles.ALL.size, MenuTiles.ALL.distinctBy { it.label }.size)
        assertEquals(MenuTiles.ALL.size, MenuTiles.ALL.distinctBy { it.url + it.action }.size)
        assertTrue(MenuTiles.ALL.all { it.url.isNotEmpty() != (it.action != null) })
    }

    @Test
    fun tailleDuTexte() {
        assertEquals(1.1f, TextZoom.step(1f, true))
        assertEquals(0.9f, TextZoom.step(1f, false))
        assertEquals(2f, TextZoom.step(2f, true))
        assertEquals(0.5f, TextZoom.step(0.5f, false))
        var z = 0.5f
        repeat(15) { z = TextZoom.step(z, true) }
        assertEquals(200, TextZoom.percent(z))
    }
}

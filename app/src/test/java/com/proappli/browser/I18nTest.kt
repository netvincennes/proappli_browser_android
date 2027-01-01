package com.proappli.browser

import com.proappli.browser.data.I18n
import com.proappli.browser.data.t
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Une phrase t("…") oubliée dans un fichier de langue, ou dont les {0} ne correspondent pas, fait échouer ces tests. */
class I18nTest {
    private val hole = Regex("\\{\\d\\}")
    private val files = File("src/main/assets/lang").listFiles()!!.filter { it.extension == "json" }.associate { it.nameWithoutExtension to I18n.parse(it.readText()) }
    private val calls = Regex("(?<![\\w.])t\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")

    private fun used(): Set<String> = File("src/main/java").walk().filter { it.extension == "kt" && it.name != "I18n.kt" }
        .flatMap { f -> calls.findAll(f.readText()).map { m -> assertTrue("« $ » interdit dans t() : ${f.name} ${m.value}", !Regex("(?<!\\\\)\\$").containsMatchIn(m.groupValues[1])); JSONObject("{\"x\":\"${m.groupValues[1].replace("\\$", "$").replace("\\'", "'")}\"}").getString("x") } }.toSet()

    /** Tableaux traduits au moment de l'affichage par I18n.text : tuiles, jeux, DNS, listes, langues. */
    private fun tables(): Set<String> {
        fun all(f: String, r: String) = Regex(r).findAll(File("src/main/java/com/proappli/browser/$f").readText()).map { it.groupValues[1] }.toList()
        return (all("ui/HomeScreen.kt", "HomeTile\\(\"([^\"]+)\"") + all("ui/PlayScreen.kt", "PlayGame\\(\"[^\"]+\", \"[^\"]+\", \"([^\"]+)\"") + all("ui/DnsScreen.kt", "DnsEntry\\(\"[^\"]+\", \"[^\"]+\", \"([^\"]+)\"") +
            all("ui/BrowserMenu.kt", "HomeTile\\(\"([^\"]+)\"").map { it.replace("\\u00ad", "\u00ad") } + com.proappli.browser.data.Iptv.PACKS.values.flatMap { listOf(it.first, it.second) } + com.proappli.browser.data.BookSearch.LANGS.values.map { it.first }).toSet()
    }

    @Test
    fun tableauxTraduits() {
        val want = tables() - setOf("ProAppli")
        assertTrue(want.size > 60)
        for ((code, m) in files) want.filter { m[it].isNullOrEmpty() }.let { assertTrue("$code : $it", it.isEmpty()) }
    }

    @After
    fun fin() { I18n.use(emptyMap()); I18n.choice = I18n.AUTO }

    @Test
    fun chaqueLangueEstComplete() {
        val want = used()
        assertTrue(want.size > 50 && "en" in files)
        for ((code, m) in files) {
            assertTrue("$code : _name absent", !m["_name"].isNullOrEmpty())
            val missing = want.filter { m[it].isNullOrEmpty() }
            assertTrue("$code : ${missing.size} phrase(s) à traduire : $missing", missing.isEmpty())
            for (k in want) assertEquals("$code : $k", hole.findAll(k).map { it.value }.toSet(), hole.findAll(m[k]!!).map { it.value }.toSet())
        }
    }

    @Test
    fun choixEtRemplacement() {
        I18n.use(mapOf("en" to mapOf("_name" to "English", "Bonjour {0}" to "Hello {0}", "Seul" to "Alone"), "es" to mapOf("_name" to "Español", "Bonjour {0}" to "Hola {0}")))
        I18n.choice = "fr"; assertEquals("Bonjour {1} \$x", t("Bonjour {0}", "{1} \$x"))
        I18n.choice = "en"; assertEquals("Hello Ana", t("Bonjour {0}", "Ana"))
        I18n.choice = "es"; assertEquals("Hola Ana", t("Bonjour {0}", "Ana"))
        assertEquals("Alone", t("Seul"))                 // pas encore traduit : anglais
        assertEquals("Inconnu", t("Inconnu"))
        I18n.choice = "xx"; assertEquals("Alone", t("Seul"))
        assertEquals(listOf("fr", "en", "es"), I18n.languages().map { it.first })
    }
}

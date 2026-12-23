package com.proappli.browser

import com.proappli.browser.data.PasswordStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Base64

class PasswordsTest {

    private fun newStore(): Pair<PasswordStore, File> {
        val dir = Files.createTempDirectory("pwtest").toFile()
        val store = PasswordStore(
            dir,
            { raw -> Base64.getEncoder().encodeToString(raw) },
            { stored -> runCatching { Base64.getDecoder().decode(stored) }.getOrNull() },
        )
        return store to dir
    }

    @Test
    fun originOfMatchesDesktop() {
        assertEquals("https://www.exemple.fr", PasswordStore.originOf("https://www.Exemple.fr/login?x=1"))
        assertEquals("https://exemple.fr", PasswordStore.originOf("https://exemple.fr:443/path"))
        assertEquals("http://exemple.fr:8080", PasswordStore.originOf("http://exemple.fr:8080/a"))
        assertEquals("https://exemple.fr", PasswordStore.originOf("exemple.fr/path"))
        assertEquals("", PasswordStore.originOf("ftp://exemple.fr/"))
        assertEquals("", PasswordStore.originOf(""))
    }

    @Test
    fun vaultIsEncryptedAndPersists() {
        val (store, dir) = newStore()
        assertEquals("added", store.upsert("https://exemple.fr/login", "alice", "s3cret!"))
        store.upsert("https://exemple.fr/other", "bob", "hunter2")
        store.save()
        val encText = File(dir, "passwords.enc").readText()
        assertFalse(encText.contains("s3cret!"))
        assertFalse(encText.contains("alice"))
        // relecture avec une nouvelle instance
        val store2 = PasswordStore(
            dir,
            { raw -> Base64.getEncoder().encodeToString(raw) },
            { stored -> runCatching { Base64.getDecoder().decode(stored) }.getOrNull() },
        )
        store2.load()
        assertEquals(2, store2.logins.size)
        val alice = store2.forOrigin("https://exemple.fr/page").first { it.username == "alice" }
        assertEquals("s3cret!", alice.password)
        assertEquals("https://exemple.fr", alice.origin)
        // upsert : inchangé, mis à jour, ignoré
        assertEquals("unchanged", store2.upsert("https://exemple.fr", "alice", "s3cret!"))
        assertEquals("updated", store2.upsert("https://exemple.fr", "alice", "nouveau"))
        assertEquals("nouveau", store2.get(alice.guid)?.password)
        assertEquals("skipped", store2.upsert("https://exemple.fr", "carol", ""))
        // jamais enregistré
        store2.addNever("https://banque.fr/login")
        assertTrue(store2.isNever("https://banque.fr/autre"))
        store2.removeNever("https://banque.fr")
        assertFalse(store2.isNever("https://banque.fr"))
        // suppression
        assertTrue(store2.delete(alice.guid))
        assertFalse(store2.delete(alice.guid))
        store2.deleteAll()
        assertEquals(0, store2.logins.size)
        dir.deleteRecursively()
    }

    @Test
    fun csvImportAndExport() {
        val (store, dir) = newStore()
        val firefox = "url,username,password,httpRealm,formActionOrigin,guid,timeCreated,timeLastUsed,timePasswordChanged\r\n" +
            "\"https://site.fr\",\"moi\",\"p@ss, \"\"quote\"\"\",,https://site.fr,\"{guid-1}\",1000,0,1000\r\n" +
            "\"https://site.fr\",\"moi\",\"nouveau\",,https://site.fr,\"{guid-2}\",2000,0,2000\r\n" +
            "\"https://autre.fr\",\"\",\"secret\",,,,0,0,0\r\n" +
            "\"https://vide.fr\",\"x\",\"\",,,,0,0,0\r\n"
        val res = store.importCsvText(firefox)
        assertEquals("Firefox", res.fmt)
        assertEquals(2, res.added)
        assertEquals(1, res.updated)
        assertEquals(1, res.skipped)
        assertEquals("nouveau", store.search("site.fr").first().password)
        val exported = store.exportCsvText("chrome")
        assertTrue(exported.startsWith("\"name\",\"url\",\"username\",\"password\",\"note\""))
        assertTrue(exported.contains("\"secret\""))
        // aller-retour export Chrome → import
        val (store2, dir2) = newStore()
        val res2 = store2.importCsvText(exported)
        assertEquals("Chrome / Edge / Brave", res2.fmt)
        assertEquals(2, res2.added)
        // Bitwarden : URL avec virgules
        val (store3, dir3) = newStore()
        val bw = "folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp\n" +
            ",,login,Site,,,0,\"https://bw.fr,androidapp://bw.fr\",user,pass,\n"
        val res3 = store3.importCsvText(bw)
        assertEquals("Bitwarden", res3.fmt)
        assertEquals(1, res3.added)
        assertEquals("https://bw.fr", store3.logins.first().origin)
        assertNotNull(store3.logins.first().guid)
        dir.deleteRecursively(); dir2.deleteRecursively(); dir3.deleteRecursively()
    }
}

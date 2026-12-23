package com.proappli.browser

import com.proappli.browser.data.Blossom
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class BlossomTest {
    private val priv = "0000000000000000000000000000000000000000000000000000000000000003"
    private val pub = "f9308a019258c31049344f85f89d5229b531c845836f99b08601f113bce036f9"

    @Test
    fun authHeaderIsSignedKind24242Event() {
        val sha = "a".repeat(64)
        val header = Blossom.authHeader(priv, pub, sha, 1234, "photo.png", "image/png")
        assertTrue(header.startsWith("Nostr "))
        val raw = String(Base64.getDecoder().decode(header.removePrefix("Nostr ")), Charsets.UTF_8)
        val ev = JSONObject(raw)
        assertEquals(24242, ev.getInt("kind"))
        assertEquals(pub, ev.getString("pubkey"))
        assertEquals("Upload photo.png", ev.getString("content"))
        val tags = ev.getJSONArray("tags")
        val map = HashMap<String, String>()
        for (i in 0 until tags.length()) {
            val t = tags.getJSONArray(i)
            map[t.getString(0)] = t.getString(1)
        }
        assertEquals("upload", map["t"])
        assertEquals(sha, map["x"])
        assertEquals("1234", map["size"])
        assertEquals("image/png", map["m"])
        assertTrue(map.containsKey("expiration"))
        assertTrue(ev.getString("id").length == 64)
        assertTrue(ev.getString("sig").length == 128)
    }
}

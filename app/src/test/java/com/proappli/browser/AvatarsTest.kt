package com.proappli.browser

import com.proappli.browser.data.AvatarStyle
import com.proappli.browser.data.Portrait
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/** Même npub, même visage que DiceBear et que la version ordinateur. */
class AvatarsTest {
    @Test
    fun sameAsDiceBear() {
        val style = AvatarStyle(JSONObject(File("src/main/assets/avatars/office-portraits.json").readText()))
        val ref = JSONObject(File("src/test/resources/avatars_ref.json").readText())
        val keys = listOf("d", "fill", "stroke", "stroke-width", "stroke-linejoin", "stroke-linecap", "opacity", "stroke-opacity")
        for (seed in ref.keys()) {
            val p = Portrait(style, seed)
            val text = (listOf(p.color("background")) + p.shapes().map { s -> keys.joinToString("|") { s[it].orEmpty() } }).joinToString("\n")
            val hash = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
            assertEquals(seed, ref.getString(seed), hash)
        }
    }
}

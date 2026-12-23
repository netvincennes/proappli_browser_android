package com.proappli.browser

import com.proappli.browser.data.FollowEntry
import com.proappli.browser.data.FollowsStore
import com.proappli.browser.data.SocialEvents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SocialTest {
    private val priv = "0000000000000000000000000000000000000000000000000000000000000003"
    private val pub = "f9308a019258c31049344f85f89d5229b531c845836f99b08601f113bce036f9"
    private val target = "a".repeat(64)
    private val targetPub = "b".repeat(64)

    @Test
    fun reactionAndRepostEventsMatchDesktopShape() {
        val reaction = SocialEvents.buildReaction(priv, pub, target, targetPub)
        assertEquals(7, reaction["kind"])
        assertEquals(pub, reaction["pubkey"])
        assertEquals("+", reaction["content"])
        val tags = reaction["tags"] as List<*>
        assertEquals(listOf("e", target), tags[0])
        assertEquals(listOf("p", targetPub), tags[1])
        assertTrue((reaction["id"] as String).length == 64)
        assertTrue((reaction["sig"] as String).length == 128)

        val repost = SocialEvents.buildRepost(priv, pub, target, targetPub, """{"id":"$target"}""")
        assertEquals(6, repost["kind"])
        assertEquals("""{"id":"$target"}""", repost["content"])
        val rtags = repost["tags"] as List<*>
        assertEquals(listOf("e", target), rtags[0])
        assertEquals(listOf("p", targetPub), rtags[1])
    }

    @Test
    fun followsFileIsCompatible() {
        val tmp = File.createTempFile("follows", ".json")
        tmp.writeText("""{"pubkeys":[{"pubkey":"${"A".repeat(64)}","label":"Alice","added_at":"123"}, "${"c".repeat(64)}", {"pubkey":"court"}]}""")
        val list = FollowsStore.load(tmp)
        assertEquals(2, list.size)
        assertEquals("a".repeat(64), list[0].pubkey)
        assertEquals("Alice", list[0].label)
        assertEquals("c".repeat(64), list[1].pubkey)
        FollowsStore.save(tmp, list + FollowEntry("d".repeat(64), "Bob", "456"))
        val reloaded = FollowsStore.load(tmp)
        assertEquals(3, reloaded.size)
        assertEquals("Bob", reloaded[2].label)
        tmp.delete()
    }
}

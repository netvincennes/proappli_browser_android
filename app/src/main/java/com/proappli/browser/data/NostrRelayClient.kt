package com.proappli.browser.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Client relais Nostr minimal (OkHttp WebSocket), équivalent Android de core/nostr_client.py
 * (query_events / publish_event) : REQ jusqu'à EOSE avec délai max, EVENT jusqu'à OK.
 * Aucune connexion en arrière-plan : uniquement sur action explicite (rafraîchir, envoyer).
 */
class NostrRelayClient {
    data class PublishResult(val url: String, val ok: Boolean, val reason: String)

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    suspend fun query(relays: List<String>, filters: List<JSONObject>, timeoutMs: Long = 8000): List<JSONObject> {
        if (relays.isEmpty() || filters.isEmpty()) return emptyList()
        val perRelay = withContext(Dispatchers.IO) {
            coroutineScope {
                relays.map { url -> async { queryOne(url, filters, timeoutMs) } }.awaitAll()
            }
        }
        val seen = HashSet<String>()
        val out = ArrayList<JSONObject>()
        for (list in perRelay) {
            for (ev in list) {
                val id = ev.optString("id", "")
                if (id.isEmpty() || !seen.add(id)) continue
                out.add(ev)
            }
        }
        out.sortBy { it.optLong("created_at", 0) }
        return out
    }

    suspend fun publish(relays: List<String>, event: JSONObject, timeoutMs: Long = 8000): List<PublishResult> {
        if (relays.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            coroutineScope {
                relays.map { url -> async { publishOne(url, event, timeoutMs) } }.awaitAll()
            }
        }
    }

    private fun queryOne(url: String, filters: List<JSONObject>, timeoutMs: Long): List<JSONObject> {
        val events = Collections.synchronizedList(ArrayList<JSONObject>())
        val latch = CountDownLatch(1)
        val sub = "pb" + System.nanoTime().let { (it % 100000000).toString().padStart(8, '0') }
        val ws = try {
            client.newWebSocket(
                Request.Builder().url(url).build(),
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        val arr = JSONArray().put("REQ").put(sub)
                        for (f in filters) arr.put(f)
                        webSocket.send(arr.toString())
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        try {
                            val data = JSONArray(text)
                            when (data.optString(0)) {
                                "EVENT" -> data.optJSONObject(2)?.let { events.add(it) }
                                "EOSE" -> {
                                    runCatching { webSocket.send(JSONArray().put("CLOSE").put(sub).toString()) }
                                    runCatching { webSocket.close(1000, null) }
                                    latch.countDown()
                                }
                            }
                        } catch (_: Exception) {
                        }
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        latch.countDown()
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        latch.countDown()
                    }
                }
            )
        } catch (_: Exception) {
            return emptyList()
        }
        try {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
        }
        runCatching { ws.cancel() }
        return events.toList()
    }

    private fun publishOne(url: String, event: JSONObject, timeoutMs: Long): PublishResult {
        val eventId = event.optString("id", "")
        val done = CountDownLatch(1)
        val okRef = AtomicBoolean(false)
        val reasonRef = AtomicReference("")
        val ws = try {
            client.newWebSocket(
                Request.Builder().url(url).build(),
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        webSocket.send(JSONArray().put("EVENT").put(event).toString())
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        try {
                            val data = JSONArray(text)
                            if (data.optString(0) == "OK" && data.optString(1) == eventId) {
                                okRef.set(data.optBoolean(2, false))
                                reasonRef.set(data.optString(3, ""))
                                runCatching { webSocket.close(1000, null) }
                                done.countDown()
                            }
                        } catch (_: Exception) {
                        }
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        reasonRef.set(t.message ?: t("erreur réseau"))
                        done.countDown()
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reasonText: String) {
                        done.countDown()
                    }
                }
            )
        } catch (e: Exception) {
            return PublishResult(url, false, e.message ?: "connexion impossible")
        }
        try {
            done.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
        }
        runCatching { ws.cancel() }
        val reason = if (!okRef.get() && reasonRef.get().isEmpty()) t("pas de réponse OK") else reasonRef.get()
        return PublishResult(url, okRef.get(), reason)
    }
}

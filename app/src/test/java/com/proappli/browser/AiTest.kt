package com.proappli.browser

import com.proappli.browser.data.AiAccount
import com.proappli.browser.data.AiClient
import com.proappli.browser.data.AiException
import com.proappli.browser.data.AiSettings
import com.proappli.browser.data.AiStop
import com.proappli.browser.data.AiTurn
import com.proappli.browser.data.BookAi
import com.proappli.browser.data.BookChapter
import com.proappli.browser.data.BookContent
import com.proappli.browser.data.BookIndex
import com.proappli.browser.data.BookPara
import com.proappli.browser.data.BookTalks
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** Une requête reçue par le faux serveur. */
private class Exchange(private val out: java.io.OutputStream, val body: String, val auth: String?) {
    fun reply(code: Int, text: String, vararg headers: String) {
        val b = text.toByteArray()
        out.write("HTTP/1.1 $code X\r\nContent-Length: ${b.size}\r\nConnection: close\r\n${headers.joinToString("") { it + "\r\n" }}\r\n".toByteArray())
        out.write(b)
        out.flush()
    }

    fun begin(text: String) {
        out.write("HTTP/1.1 200 X\r\nConnection: close\r\n\r\n$text".toByteArray())
        out.flush()
    }
}

/** Faux serveur d'IA, sur cet ordinateur seulement. */
private class FakeServer {
    private val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    private val open = CopyOnWriteArrayList<Socket>()
    val port = socket.localPort
    val pages = ConcurrentHashMap<String, (Exchange) -> Unit>()

    init {
        thread(isDaemon = true) {
            while (true) {
                val s = try { socket.accept() } catch (_: Exception) { break }
                open.add(s)
                thread(isDaemon = true) { runCatching { s.use(::serve) } }
            }
        }
    }

    private fun serve(s: Socket) {
        val input = s.getInputStream().buffered()
        fun line(): String { val b = java.io.ByteArrayOutputStream(); while (true) { val c = input.read(); if (c < 0 || c == '\n'.code) break; b.write(c) }; return b.toString("UTF-8").trim() }
        val path = line().split(' ')[1]
        val head = generateSequence { line().ifEmpty { null } }.associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        val body = ByteArray(head["content-length"]?.toInt() ?: 0)
        var n = 0
        while (n < body.size) { val k = input.read(body, n, body.size - n); if (k < 0) break; n += k }
        val x = Exchange(s.getOutputStream(), String(body, Charsets.UTF_8), head["authorization"])
        (pages[path] ?: { it.reply(404, "{}") })(x)
    }

    fun stop() {
        socket.close()
        open.forEach { runCatching { it.close() } }
    }
}

class AiTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val http = FakeServer()
    private val base = "http://127.0.0.1:${http.port}"
    private val asked = CopyOnWriteArrayList<JSONObject>()

    @After
    fun end() = http.stop()

    private fun ollama(answer: (String) -> String) {
        http.pages["/api/tags"] = { it.reply(200, """{"models":[{"name":"gemma3:4b"},{"name":"embeddinggemma:latest"}]}""") }
        http.pages["/api/show"] = { it.reply(200, """{"capabilities":["completion","thinking"],"model_info":{"gemma3.context_length":8192}}""") }
        http.pages["/api/chat"] = { x ->
            val d = JSONObject(x.body)
            asked.add(d)
            val m = d.getJSONArray("messages")
            val text = answer(m.getJSONObject(m.length() - 1).getString("content"))
            x.reply(200, text.chunked(7).joinToString("") { JSONObject().put("message", JSONObject().put("content", it)).toString() + "\n" } + "{\"done\":true}\n")
        }
    }

    private val account get() = AiClient.details(AiAccount("ollama", server = base, model = "gemma3:4b"))

    private fun book(chapters: Int, paras: Int = 40) = BookContent(
        "Le Verger", "", "fr",
        (0 until chapters).map { c ->
            BookChapter("${c + 1}. Saison $c", (0 until paras).map { BookPara("Au chapitre $c, paragraphe $it, le jardinier taille ses arbres et note la récolte dans son grand carnet bleu.") } + BookPara("Le mot secret est zébulon$c."))
        },
    )

    @Test
    fun address_local_ou_https() {
        assertEquals("http://192.168.1.20:11434", AiClient.address(" 192.168.1.20 "))
        assertEquals("http://10.0.0.2:8080", AiClient.address("http://10.0.0.2:8080/v1/"))
        assertEquals("https://8.8.8.8/ia", AiClient.address("https://8.8.8.8/ia/api"))
        assertEquals("http://[::1]:11434", AiClient.address("http://[::1]"))
        for (bad in listOf("", "8.8.8.8", "http://1.1.1.1:11434", "http://moi:secret@192.168.1.2", "192.168.1.2/?a=1", "ftp://192.168.1.2")) {
            assertThrows(bad, AiException::class.java) { AiClient.address(bad) }
        }
        assertTrue(AiClient.isNear(InetAddress.getByName("100.100.1.1")) && AiClient.isNear(InetAddress.getByName("fd00::1")))
        assertFalse(AiClient.isNear(InetAddress.getByName("100.200.1.1")) || AiClient.isNear(InetAddress.getByName("172.32.0.1")))
    }

    @Test
    fun serveur_modeles_et_details() {
        ollama { "Bonjour" }
        val (kind, list) = AiClient.look(base, "")
        assertEquals("ollama" to listOf("gemma3:4b"), kind to list.map { it.id })
        assertEquals(8192 to true, account.ctx to account.think)
        val seen = ArrayList<String>()
        assertEquals("Bonjour", AiClient.chat(account, listOf("user" to "x"), AiStop()) { seen.add(it) })
        assertTrue(seen.isNotEmpty())
        assertFalse(asked[0].getBoolean("think"))
    }

    @Test
    fun serveur_sans_carte_graphique_et_modele_cloud() {
        ollama { "ok" }
        http.pages["/api/show"] = { it.reply(200, """{"model_info":{"x.context_length":131072}}""") }
        http.pages["/api/generate"] = { it.reply(200, "{\"done\":true}") }
        http.pages["/api/ps"] = { it.reply(200, """{"models":[{"name":"gemma3:4b","size":100,"size_vram":0}]}""") }
        assertEquals(4096, account.ctx)
        assertTrue(account.room in 6000..8000)
        http.pages["/api/ps"] = { it.reply(200, """{"models":[{"name":"gemma3:4b","size":100,"size_vram":100}]}""") }
        assertEquals(16384, account.ctx)
        assertTrue(com.proappli.browser.data.isCloud("a/qwen:397b-cloud") && com.proappli.browser.data.isCloud("gpt-oss:cloud") && !com.proappli.browser.data.isCloud("cloudy:7b"))
    }

    @Test
    fun serveur_compatible_openai() {
        http.pages["/v1/models"] = { it.reply(200, """{"data":[{"id":"mistral"}]}""") }
        http.pages["/v1/chat/completions"] = { x ->
            assertEquals("Bearer cle", x.auth)
            x.reply(200, "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\",\"content\":null}}]}\n\n: attente\n\ndata: {\"choices\":[{\"delta\":{\"content\":\"<think>hum</think>Oui\"}}]}\n\ndata: [DONE]\n\n")
        }
        assertEquals("openai", AiClient.look(base, "cle").first)
        assertEquals("Oui", AiClient.chat(AiAccount("openai", "cle", base, "mistral"), listOf("user" to "x"), AiStop()))
    }

    @Test
    fun erreurs_claires_et_redirection_refusee() {
        val own = AiAccount("ollama", "cle-secrete", base, "m")
        http.pages["/api/chat"] = { it.reply(302, "", "Location: https://example.com/") }
        assertThrows(AiException::class.java) { AiClient.chat(own, listOf("user" to "x"), AiStop()) }
        http.pages["/api/chat"] = { it.reply(401, "{}") }
        val e = assertThrows(AiException::class.java) { AiClient.chat(own, listOf("user" to "x"), AiStop()) }
        assertTrue(e.message!!.contains("clé d’accès") && !e.message!!.contains("cle-secrete"))
        http.pages["/api/chat"] = { it.reply(200, "{\"error\":\"modèle absent\"}\n") }
        assertTrue(assertThrows(AiException::class.java) { AiClient.chat(own, listOf("user" to "x"), AiStop()) }.message!!.contains("modèle absent"))
        assertTrue(assertThrows(AiException::class.java) { AiClient.look("http://127.0.0.1:1", "") }.message!!.contains("ne répond pas"))
        assertThrows(AiException::class.java) { AiClient.checkKey("mauvaise") }
    }

    @Test(timeout = 15_000)
    fun arret_immediat() {
        http.pages["/api/chat"] = { x -> x.begin("{\"message\":{\"content\":\"a\"}}\n"); Thread.sleep(60_000) }
        val stop = AiStop()
        Thread { Thread.sleep(800); stop.stop() }.start()
        val t = System.currentTimeMillis()
        assertEquals("Arrêté.", assertThrows(AiException::class.java) { AiClient.chat(AiAccount("ollama", server = base, model = "m"), listOf("user" to "x"), stop) }.message)
        assertTrue(System.currentTimeMillis() - t < 8000)
    }

    @Test
    fun openrouter_modeles_et_confidentialite() {
        fun m(id: String, p: String, extra: String = "") =
            """{"id":"$id","name":"$id","context_length":200000,"created":${id.length},"pricing":{"prompt":"$p","completion":"$p"},"architecture":{"input_modalities":["text"],"output_modalities":["text"]}$extra}"""
        val list = AiClient.parseModels(
            JSONObject(
                """{"data":[${m("mistralai/mistral-small-1", "0.0000001")},${m("mistralai/mistral-small-26", "0.0000001", ",\"reasoning\":{\"supported_efforts\":[\"none\",\"low\"]}")},
                ${m("mistralai/mistral-small-26:batch", "0.00000005")},${m("a/gratuit:free", "0")},${m("a/auto", "-1")},
                {"id":"a/image","context_length":200000,"architecture":{"input_modalities":["text"],"output_modalities":["image"]}}]}""",
            ),
        )
        assertEquals(listOf("a/gratuit:free", "mistralai/mistral-small-1", "mistralai/mistral-small-26"), list.map { it.id })
        assertEquals(listOf("mistralai/mistral-small-26"), AiClient.advised(list).map { it.id })
        val paid = AiAccount(AiAccount.OPENROUTER, "sk-or-x", model = "m", effort = "none")
        assertEquals("deny", AiClient.request(paid, listOf("user" to "x"), 100).getJSONObject("provider").getString("data_collection"))
        assertFalse(AiClient.request(paid.copy(free = true), listOf("user" to "x"), 100).has("provider"))
        assertFalse(AiClient.request(paid, listOf("user" to "x"), 100).toString().contains("sk-or-"))
    }

    @Test
    fun cle_chiffree_et_illisible() {
        val f = File(tmp.root, "ia.json")
        val s = AiSettings(f, { "pbsec1:" + it.reversed() }, { it.removePrefix("pbsec1:").reversed() })
        val a = AiAccount(AiAccount.OPENROUTER, "sk-or-secret", model = "m", label = "M", ctx = 9000, priceIn = 0.5)
        s.save(a)
        s.save(a)
        assertEquals(a, s.load())
        assertFalse(f.readText().contains("sk-or-secret"))
        assertNull(AiSettings(f, { it }, { null }).load())
        s.forget()
        assertNull(s.load())
    }

    @Test
    fun recherche_dans_tout_le_livre() {
        val i = BookIndex(book(30))
        assertTrue(i.size > 100_000)
        val r = i.search("Où parle-t-on de ZEBULON29 ?", 8000)
        assertTrue(r.any { it.text.contains("zébulon29") && it.chapter == 29 })
        assertTrue(r.sumOf { it.text.length } <= 8000)
        assertEquals(r.sortedWith(compareBy({ it.chapter }, { it.para })), r)
        assertTrue(i.search("De quoi parle ce livre ?", 8000).map { it.chapter }.distinct().size > 5)       // aucun mot utile : partout
        assertEquals(BookIndex(book(1)).passages, BookIndex(book(1)).search("x", 100_000))
    }

    @Test
    fun decoupage_complet_puis_partiel() {
        val i = BookIndex(book(30))
        val (all, pct) = i.pieces(20_000)
        assertEquals(100, pct)
        (0 until 30).forEach { c -> assertTrue(all.any { it.contains("zébulon$c.") }) }
        assertTrue(all.all { it.length <= 21_000 })
        val (some, read) = i.pieces(6_000)
        assertEquals(BookIndex.PIECES, some.size)
        assertTrue(read in 10..90 && some.first().contains("Saison 0") && some.last().contains("Saison 29"))
        assertTrue(BookIndex(BookContent("x", "", "", listOf(BookChapter("t", emptyList())))).passages.isEmpty())
    }

    @Test
    fun question_avec_citations_renumerotees() {
        ollama { q -> if (q.contains("<texte>")) "Le mot est **zébulon7** [" + Regex("\\[(\\d+)] \\([^\\n]*\\n[^\\[]*zébulon7\\.").find(q)!!.groupValues[1] + "][99]." else "zébulon7 mot secret" }
        val t = BookAi.ask(account, "Le Verger", BookIndex(book(30)), "Quel est le mot du chapitre sept ?", emptyList(), AiStop()) {}
        assertEquals("Le mot est **zébulon7** [1].", t.answer)
        assertEquals(1, t.sources.size)
        assertEquals(7, t.sources[0].chapter)
        assertEquals(2, asked.size)         // mots à chercher, puis réponse
        assertTrue(asked[1].toString().length < 60_000)
    }

    @Test
    fun resume_par_etapes() {
        ollama { q -> if (q.contains("notes prises")) "Résumé final" else "note" }
        val i = BookIndex(book(30))
        val steps = ArrayList<Int>()
        val t = BookAi.summary(account, "Le Verger", i, AiStop(), { n, of -> steps.add(n); assertEquals(BookAi.cost(account, i).first, of) }) {}
        assertTrue(t.answer.startsWith("Résumé final"))
        assertEquals((1..steps.size).toList(), steps)
        assertEquals(steps.size, asked.size)
    }

    @Test
    fun discussions_gardees_puis_oubliees() {
        val s = BookTalks(File(tmp.root, "d/livres-ia.json"))
        val t = AiTurn("q", "a [1]", BookIndex(book(1)).passages.take(1))
        s.save("un", listOf(t), setOf("un"))
        s.save("deux", listOf(t), setOf("un", "deux"))
        assertEquals(listOf(t), s.load("un"))
        s.save("deux", List(30) { t }, setOf("deux"))
        assertTrue(s.load("un").isEmpty())
        assertEquals(20, s.load("deux").size)
        s.save("deux", emptyList(), setOf("deux"))
        assertTrue(s.load("deux").isEmpty())
    }

    /** Essai réel, seulement si IA_LIVRE (un EPUB) et IA_SERVEUR + IA_MODELE, ou IA_CLE, sont donnés. */
    @Test
    fun essai_reel() {
        val file = System.getenv("IA_LIVRE")
        val key = System.getenv("IA_CLE") ?: ""
        val server = System.getenv("IA_SERVEUR") ?: ""
        org.junit.Assume.assumeTrue(file != null && (key.isNotEmpty() || server.isNotEmpty()))
        val book = com.proappli.browser.data.BookReader.open(File(file!!))
        val index = BookIndex(book)
        val a = if (server.isNotEmpty()) {
            val s = AiClient.address(server)
            val (kind, list) = AiClient.look(s, "")
            AiClient.details(AiAccount(kind, server = s, model = list.first { it.id == System.getenv("IA_MODELE") }.id))
        } else {
            AiClient.checkKey(key)
            val m = AiClient.advised(AiClient.remoteModels()).also { l -> println("conseillés : " + l.map { it.id }) }.first()
            AiAccount(AiAccount.OPENROUTER, key, model = m.id, ctx = m.ctx, effort = m.effort, priceIn = m.priceIn, priceOut = m.priceOut)
        }
        println("livre ${book.title}, ${book.chapters.size} parties, ${index.size} caractères ; IA ${a.model}, ${a.room} à la fois ; résumé ${BookAi.cost(a, index)}")
        for (q in System.getenv("IA_QUESTIONS").split("|")) {
            val t0 = System.currentTimeMillis()
            val t = BookAi.ask(a, book.title, index, q, emptyList(), AiStop()) {}
            println("Q $q (${(System.currentTimeMillis() - t0) / 1000} s)\n${t.answer}\nSOURCES ${t.sources.map { "${it.title} : ${it.text.take(110)}" }}")
        }
        if (System.getenv("IA_RESUME") == "1") println("RÉSUMÉ " + BookAi.summary(a, book.title, index, AiStop(), { n, of -> println("étape $n/$of") }) {}.answer)
    }
}

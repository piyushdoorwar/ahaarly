package com.piyushdoorwar.ahaarly.cost

import android.app.Application
import com.sun.net.httpserver.HttpServer
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.io.RandomAccessFile
import java.math.BigDecimal
import java.net.InetSocketAddress
import java.util.Collections
import java.util.UUID
import javax.imageio.ImageIO
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode

/** MR-11, `--reply`: an operator who is a list of lines, against a provider on this machine. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoTalkTest {
    /** Not in any source or class file, so a search of app/build for it means something. */
    private val word = "Q" + UUID.randomUUID().toString().take(8)
    private lateinit var server: HttpServer
    private lateinit var folder: File
    private lateinit var out: File
    private val requests = Collections.synchronizedList(mutableListOf<JsonObject>())
    private val printed = ByteArrayOutputStream()
    private var answers = listOf<(JsonObject) -> String>()

    private class Operator(vararg lines: String?) : Terminal {
        val left = ArrayDeque(lines.toList())
        val screen = StringBuilder()
        override var stopped = false
        override fun show(text: String) { screen.append(text).append('\n') }
        override fun line(): String? = left.removeFirst().also { screen.append("> ").append(it).append('\n') }
    }

    @Before fun open() {
        folder = createTempDirectory("photo-talk").toFile()
        out = File(folder, "results/one")
        for (name in listOf("a", "b")) ImageIO.write(BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB), "jpg", File(folder, "$name.jpg"))
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange -> exchange.use {
            val body = Json.parseToJsonElement(exchange.requestBody.readBytes().decodeToString()).jsonObject
            requests += body
            val text = answers[minOf(requests.size, answers.size) - 1](body)
            val data = text.encodeToByteArray()
            exchange.responseHeaders.add("Content-Type", if (text.isEmpty()) "application/json" else "text/event-stream")
            exchange.sendResponseHeaders(if (text.isEmpty()) 529 else 200, if (text.isEmpty()) -1 else data.size.toLong())
            exchange.responseBody.write(data)
        } }
        server.start()
    }

    @After fun close() { server.stop(0); folder.deleteRecursively() }

    private val asks = { body: JsonObject -> CostFixtures.textReply(body.string("model")!!, "\u001b[31mIs $word all yours?\u0007") }
    private val chooses = { body: JsonObject -> CostFixtures.toolReply(body.string("model")!!, "ask_choice",
        """{"question":"How much of $word?","multi":false,"options":[{"label":"Half $word","value":"half"},{"label":"All","value":"all"}]}""") }
    private val meal = { body: JsonObject -> CostFixtures.toolReply(body.string("model")!!, "propose_food_entries",
        """{"items":[{"name":"Glim roti","quantity":2,"unit":"piece","meal_type":"lunch","kcal":300,"protein_g":10,"carbs_g":40,"fat_g":8,"extra_nutrients":[],"confidence":"high"},{"name":"Zorb dal","quantity":1,"unit":"bowl","meal_type":"lunch","kcal":180,"protein_g":9,"carbs_g":25,"fat_g":4,"extra_nutrients":[],"confidence":"low"}],"drinks":[]}""") }
    private val dropped = { _: JsonObject -> "" }

    private fun photo(id: String) = TestPhoto(id, "$id.jpg", "meal", "inventedset", "estimate", "invented", false,
        listOf(listOf("glim roti"), listOf("zorb dal")), kcal = 400.0)

    /** Runs with the default log, which prints, so that what Gradle would keep is checked too. */
    private fun run(terminal: Terminal, vararg photos: String = arrayOf("a"), models: List<String> = listOf(HAIKU), cap: String = "4"): PhotoReport {
        val before = System.out
        System.setOut(PrintStream(printed, true))
        try {
            return PhotoTestRun(PhotoTestConfig(RuntimeEnvironment.getApplication(), folder, PhotoManifest(1, photos = photos.map(::photo)),
                Upstream.direct("inventedkey", "http://127.0.0.1:${server.address.port}"), out, 1, BigDecimal(cap), models = models,
                talk = PhotoTalk(terminal))).execute()
        } finally { System.setOut(before) }
    }

    private fun rows() = File(out, "answers.jsonl").readLines().map { Json.parseToJsonElement(it).jsonObject }
    private fun noWords(vararg more: String) {
        val kept = printed.toString() + out.walk().filter { it.isFile && it.name != "cards.jsonl" }.joinToString("\n") { it.readText() }
        assertTrue("MR RESULT" in kept)
        (listOf(word, "Glim", "Zorb", "I ate", folder.path) + more).forEach { assertFalse(it, it in kept) }
    }

    @Test fun `MR-11 a question then a card goes through the same chat and the words stay in cards_jsonl`() {
        answers = listOf(asks, meal)
        val operator = Operator("Yes $word, only mine")
        val report = run(operator)
        assertEquals(2, requests.size)
        val last = requests[1].getValue("messages").jsonArray
        assertEquals(listOf("user", "assistant", "user"), last.map { it.jsonObject.string("role") })
        assertTrue("Yes $word, only mine" in last.last().toString())
        // CL-09c: the photo was read once; CL-04a: a typed follow-up has the longer limit.
        assertTrue("base64" in requests[0].toString() && "base64" !in requests[1].toString())
        assertEquals(listOf(8_000, 16_000), requests.map { it.getValue("max_tokens").jsonPrimitive.int })
        val row = rows().single()
        assertEquals(listOf("text", "card"), listOf("first", "ended").map { row.string(it) })
        assertEquals(JsonNull, row.getValue("kcalError"))
        report.groups.first().run { assertEquals(listOf(0, 1, 0, 0), listOf(cardAtOnce, cardAfterReply, noCard, kcalScored)) }
        assertEquals(PhotoScore.EARLY_SIGNAL, report.verdicts.single().verdict)
        val screen = operator.screen.toString()
        listOf("photo 1 of 1 (fast): ${folder.absolutePath}/a.jpg", "Claude: [31mIs $word all yours?\n", "Glim roti, 2 piece: 300 kcal, protein 10 g",
            "Total: 480 kcal, protein 19 g, carbs 65 g, fat 12 g").forEach { assertTrue(it + "\n" + screen, it in screen) }
        assertFalse(screen.any { it != '\n' && it.isISOControl() })
        val card = Json.parseToJsonElement(File(out, "cards.jsonl").readText()).jsonObject
        assertEquals("Yes $word, only mine", card.getValue("turns").jsonArray.single().jsonObject.string("reply"))
        assertEquals(listOf("Glim roti", "Zorb dal"), card.getValue("foods").jsonArray.map { it.jsonObject.string("name") })
        noWords("only mine")
    }

    @Test fun `MR-11 a choice number answers the card as a tap does`() {
        answers = listOf(chooses, meal)
        val operator = Operator("1")
        run(operator)
        val answer = requests[1].getValue("messages").jsonArray.last().jsonObject.getValue("content").jsonArray
        assertEquals("""{"selected":["half"]}""", answer.first().jsonObject.string("content"))
        assertTrue("Half $word" in answer.toString())
        assertEquals("question", rows().single().string("first"))
        assertTrue("  1  Half $word\n  2  All\n" in operator.screen)
        noWords()
    }

    @Test fun `MR-11 Enter sends the fixed text and keeps the calories scored`() {
        answers = listOf(chooses, asks, meal)
        val report = run(Operator("", ""))
        assertTrue("I ate all of it." in requests[1].toString())
        assertTrue("answered_in_text" in requests[1].toString())
        assertEquals("2", rows().single().getValue("replies").jsonPrimitive.content)
        assertEquals(0.2, report.groups.first().medianKcalError, 1e-9)
        assertEquals(1, report.groups.first().kcalScored)
        noWords()
    }

    @Test fun `MR-11 three replies without a card end the photo`() {
        answers = listOf(asks)
        val operator = Operator("one $word", "2", "three")
        val report = run(operator)
        assertEquals(4, requests.size)
        assertEquals(1, report.groups.first().noCard)
        assertEquals(listOf("text", "text"), listOf("first", "ended").map { rows().single().string(it) })
        assertTrue(operator.left.isEmpty())
        noWords("three")
    }

    @Test fun `MR-11 stop keeps what is done and reports it`() {
        answers = listOf(meal, asks)
        for (last in listOf("stop", null)) {
            requests.clear()
            out.deleteRecursively()
            val operator = Operator(last).also { it.left.size }
            val terminal = object : Terminal by operator {
                override val stopped get() = operator.left.isEmpty()
            }
            val report = run(terminal, "a", "b")
            assertEquals("operator", report.stopped)
            assertEquals(listOf("a"), rows().map { it.string("photo") })
            assertEquals(1, report.groups.first().photos)
            assertEquals(PhotoScore.INCOMPLETE, report.verdicts.single().verdict)
        }
        noWords()
    }

    @Test fun `MR-11 a dropped follow-up is sent once more and a failed second try counts as rejected`() {
        answers = listOf(asks, dropped, meal)
        run(Operator("mine"))
        assertEquals(3, requests.size)
        assertEquals("card", rows().single().string("ended"))
        requests.clear()
        out.deleteRecursively()
        answers = listOf(asks) + (1..5).map { n -> { body: JsonObject -> CostFixtures.toolReply(body.string("model")!!, "propose_food_entries", """{"wrong":$n}""") } }
        run(Operator("mine"))
        assertEquals("rejected", rows().single().string("ended"))
        assertEquals(setOf(HAIKU), requests.map { it.string("model") }.toSet())
    }

    @Test fun `MR-11 the cap holds for replies and a follow-up to the deep model's photo goes to fast`() {
        answers = listOf(asks, meal)
        run(Operator("mine"), models = listOf(SONNET), cap = "4")
        assertEquals(listOf(SONNET, HAIKU), requests.map { it.string("model") })
        requests.clear()
        val report = run(Operator("mine"), cap = "0.009")
        assertEquals("spend_cap", report.stopped)
        assertEquals(1, requests.size)
    }

    @Test fun `MR-11 the pipes carry lines both ways, drop what was typed early and end on stop`() {
        for (name in listOf("screen", "keys"))
            assertEquals(0, ProcessBuilder("mkfifo", File(folder, name).path).start().waitFor())
        val screen = RandomAccessFile(File(folder, "screen"), "rw")
        val keys = RandomAccessFile(File(folder, "keys"), "rw")
        PipeTerminal(folder).use { terminal ->
            terminal.show("नमस्ते $word")
            assertEquals("नमस्ते $word", screen.readLine().toByteArray(Charsets.ISO_8859_1).decodeToString())
            keys.write("early\n".encodeToByteArray())
            val typing = thread { Thread.sleep(300); keys.write("आधा\n".encodeToByteArray()) }
            assertEquals("आधा", terminal.line())
            typing.join()
            assertFalse(terminal.stopped)
            File(folder, "stop").createNewFile()
            assertTrue(terminal.stopped)
            assertNull(terminal.line())
        }
        screen.close(); keys.close()
    }
}

package com.piyushdoorwar.ahaarly.ui.foods

import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.AppContainer
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.core.barcode.CaptureRow
import com.piyushdoorwar.ahaarly.core.barcode.LabelRules
import com.piyushdoorwar.ahaarly.cost.CostFixtures
import com.piyushdoorwar.ahaarly.cost.CostMeter
import com.piyushdoorwar.ahaarly.cost.PriceTable
import com.piyushdoorwar.ahaarly.data.images.PhotoLabelRead
import com.piyushdoorwar.ahaarly.data.secure.SessionStore
import com.piyushdoorwar.ahaarly.ui.day.ChatDraft
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** One key for the whole class: the stored session outlives each test's application. */
private val wrapping: Aead by lazy {
    AeadConfig.register()
    KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, RegistryConfiguration.get()).getPrimitive(RegistryConfiguration.get(), Aead::class.java)
}

class CaptureFlowApp : AhaarlyApp() {
    lateinit var url: String
    override fun createContainer() = AppContainer(this,
        claudeService = ClaudeService(loadTool = { File("src/main/assets/$it.json").readText() },
            connect = { token, purpose -> ClaudeService.client(token, purpose, url) }),
        // Its own file: the app's store is one per process, so other tests in the same worker would share it.
        sessionStore = SessionStore(androidx.datastore.preferences.core.PreferenceDataStoreFactory.create {
            File(cacheDir, "flow-session-${java.util.UUID.randomUUID()}.preferences_pb") }, { wrapping }, { wrapping }), startBackground = false)
    override fun onCreate() = Unit
}

/** LR-12, LR-14, LR-16..18 through the My Foods session itself: an invented pack, and no network beyond this machine. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = CaptureFlowApp::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class PackCaptureFlowTest {
    private val app get() = RuntimeEnvironment.getApplication() as CaptureFlowApp
    private val sent = mutableListOf<JsonObject>()
    private lateinit var answer: (Int) -> String
    private lateinit var meter: CostMeter
    private val code = "4006381333931"
    private val table = "Per 100 g\nEnergy 120 kcal\nProtein 10 g\nCarbohydrate 11 g\nFat 4 g"
    private val texts = mutableMapOf<String, Pair<String, Set<String>>>()

    /** Robolectric tests with Conscrypt on leave it installed in the worker, and the client then mixes two TLS stacks. */
    private val conscrypt = java.security.Security.getProvider("Conscrypt")

    @Before fun start() {
        conscrypt?.let { java.security.Security.removeProvider(it.name) }
        meter = CostMeter(null, PriceTable(10.0, emptyMap()), canned = { body -> synchronized(sent) { sent += body; answer(sent.size) } })
        app.url = meter.url
        // JVM tests cannot read the app's SQL assets, so the gate gets a database without the sync triggers.
        val gate = app.container.databaseGate
        gate.javaClass.getDeclaredField("instance").apply { isAccessible = true }.set(gate, androidx.room.Room.inMemoryDatabaseBuilder(
            app, com.piyushdoorwar.ahaarly.data.db.AhaarlyDatabase::class.java).build())
        runBlocking { app.container.sessions.save("invented-session") }
        app.container.photos.labelReader = { _, file ->
            val (text, codes) = texts.getValue(file.name)
            PhotoLabelRead(codes, text, LabelRules.read(text))
        }
    }
    @After fun stop() {
        meter.close()
        conscrypt?.let { java.security.Security.insertProviderAt(it, 1) }
    }

    private fun photo(name: String, text: String, codes: Set<String> = emptySet()): File {
        texts[name] = text to codes
        return app.container.photos.draftPhoto(name).apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }
    }
    private fun draft(name: String, brand: String? = "Invented", size: String? = "200 g") = CostFixtures.toolReply("claude-haiku-5-5", "draft_my_food",
        """{"name":"$name","brand":${brand?.let { "\"$it\"" }},"size":${size?.let { "\"$it\"" }},"aliases":[],"portion":100,"unit":"g","equivalent_amount":null,"equivalent_unit":null,"values":[],"kcal":120,"protein_g":10,"carbs_g":11,"fat_g":4,"packaged":true,"capture_source":"label_photo","counts_as_fluid":false}""")
    private fun send(vm: MyFoodsViewModel, vararg photos: File) {
        @Suppress("UNCHECKED_CAST")
        val state = MyFoodsViewModel::class.java.getDeclaredField("_session").apply { isAccessible = true }
            .get(vm) as kotlinx.coroutines.flow.MutableStateFlow<FoodSession>
        state.value = state.value.copy(draft = ChatDraft(photos = photos.toList()))
        vm.send()
        await(vm)
    }
    private fun await(vm: MyFoodsViewModel) {
        val end = System.currentTimeMillis() + 20_000
        while (vm.session.value.action.busy && System.currentTimeMillis() < end) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10)
        }
        assertFalse("still working", vm.session.value.action.busy)
        vm.session.value.let { state -> assertTrue("No request was made: ${state.action.error} " +
            state.turns.map { listOf(it.unanswered, it.replyFailure, it.failureDetail) }, sent.isNotEmpty()) }
        // The message's own clean-up runs just after it stops being busy.
        repeat(20) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(5) }
    }
    private fun last(index: Int) = sent[index].getValue("messages").let { it as kotlinx.serialization.json.JsonArray }.last().toString()
    private fun images(text: String) = Regex("\"type\":\"image\"").findAll(text).count()

    @Test fun `LR-12 LR-17 the five photos send the front at once and the table as text`() {
        answer = { draft("Invented snack") }
        val vm = MyFoodsViewModel(app).apply { start() }
        send(vm, photo("table.jpg", table), photo("front.jpg", ""), photo("ingredients.jpg", "Ingredients: oats"),
            photo("code.jpg", "", setOf(code)), photo("side.jpg", ""))
        assertEquals(1, sent.size)
        assertEquals(4, images(last(0)))
        assertTrue("Photo 1: nutrition table; text only" in last(0))
        assertEquals("Invented snack", vm.session.value.food.name)
        assertEquals("0$code", vm.session.value.food.barcode)
        assertEquals("claude_text", vm.session.value.labelReader)
    }

    @Test fun `LR-14 a gap after the first reply sends the text-only photo once and keeps what was read`() {
        answer = { if (it == 1) draft("", size = "200 g") else draft("Invented snack", brand = null, size = null) }
        val vm = MyFoodsViewModel(app).apply { start() }
        send(vm, photo("table.jpg", table, setOf(code)), photo("front.jpg", "Something"))
        assertEquals(2, sent.size)
        assertEquals(1, images(last(0)))
        assertEquals(1, images(last(1)))
        val session = vm.session.value
        assertEquals(listOf("Invented snack", "Invented", "200 g"), listOf(session.food.name, session.food.brand, session.food.size))
        assertEquals("one visible reply", 1, session.turns.count { !it.user && !it.hidden })
        assertNull(session.action.capture)
        assertEquals("claude_image", session.labelReader)
    }

    @Test fun `LR-14 a gap left after the second look is asked, not sent again`() {
        answer = { draft("") }
        val vm = MyFoodsViewModel(app).apply { start() }
        send(vm, photo("table.jpg", table, setOf(code)), photo("front.jpg", "Something"))
        assertEquals(2, sent.size)
        assertNull(vm.session.value.food.name)
        assertTrue(vm.session.value.turns.none { it.unanswered })
    }

    @Test fun `LR-14 a failed second look keeps the first draft and is not a failed message`() {
        answer = { if (it == 1) draft("") else "not a stream" }
        val vm = MyFoodsViewModel(app).apply { start() }
        send(vm, photo("table.jpg", table, setOf(code)), photo("front.jpg", "Something"))
        val session = vm.session.value
        assertTrue("a second request was made", sent.size >= 2)
        assertEquals("Invented", session.food.brand)
        assertTrue(session.turns.none { it.unanswered || it.replyFailure != null })
        assertEquals(1, session.turns.count { !it.user && !it.hidden })
        assertNull(session.action.capture)
    }

    @Test fun `LR-12 LR-14 a later photo keeps the earlier messages, and known nutrition stays as text`() {
        answer = { if (it <= 2) draft("") else draft("Invented snack") }
        val vm = MyFoodsViewModel(app).apply { start() }
        send(vm, photo("table.jpg", table, setOf(code)), photo("blur.jpg", "x"))
        val earlier = vm.session.value.turns.map { it.id }
        assertEquals(2, sent.size)
        send(vm, photo("front.jpg", ""))
        assertEquals(3, sent.size)
        assertEquals(1, images(last(2)))
        assertEquals(earlier, vm.session.value.turns.map { it.id }.take(earlier.size))
        assertEquals("Invented snack", vm.session.value.food.name)
        assertEquals(120.0, vm.session.value.food.nutrients.getValue("kcal"), 0.0)
    }

    @Test fun `LR-16 a text-only photo whose file is gone is not sent and the gap is asked`() {
        lateinit var gone: File
        answer = { gone.delete(); draft("") }
        val vm = MyFoodsViewModel(app).apply { start() }
        gone = photo("table.jpg", table, setOf(code))
        send(vm, gone, photo("front.jpg", "Something"))
        assertEquals(1, sent.size)
        assertTrue(vm.session.value.turns.none { it.unanswered })
    }

    @Test fun `LR-16 LR-18 a failed message keeps its choice and what the phone read, and retry repeats it`() {
        answer = { if (it == 1) "not a stream" else draft("Invented snack") }
        val vm = MyFoodsViewModel(app).apply { start() }
        send(vm, photo("table.jpg", table, setOf(code)), photo("front.jpg", ""))
        val failed = vm.session.value.turns.single { it.unanswered }
        assertEquals(setOf(CaptureRow.NUTRITION, CaptureRow.BARCODE), failed.phoneRead)
        assertTrue("${failed.replyFailure} ${failed.failureDetail}", com.piyushdoorwar.ahaarly.core.chat.ReplyFailure.canRetry(failed.replyFailure))
        val first = images(last(0))
        val before = sent.size
        vm.retryReply(failed.id)
        await(vm)
        assertEquals(first, images(last(before)))
        assertEquals("Invented snack", vm.session.value.food.name)
    }
}

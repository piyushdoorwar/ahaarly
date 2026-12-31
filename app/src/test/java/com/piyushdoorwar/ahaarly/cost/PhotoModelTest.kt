package com.piyushdoorwar.ahaarly.cost

import android.app.Application
import com.piyushdoorwar.ahaarly.core.auth.AuthConfig
import java.io.File
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode

/** MR-11: what scripts/photo_model_test.sh passes in. Nothing is read further without the opt-in. */
class PhotoTestOptions(
    val dryRun: Boolean, val folder: File, val key: String?, val session: String?, val out: File?, val runs: Int,
    val cap: BigDecimal, val fastOnly: Boolean = false,
    /** The private folder with the two pipes of `--reply`. */
    val talk: File? = null, val replying: Boolean = false,
) {
    companion object {
        const val OPT_IN = "AHAARLY_PHOTO_TEST"

        fun from(env: (String) -> String?): PhotoTestOptions? {
            val mode = env(OPT_IN)
            if (mode != "run" && mode != "dry") return null
            fun value(name: String) = env(name)?.takeIf(String::isNotBlank)
            return PhotoTestOptions(mode == "dry", File(requireNotNull(value("AHAARLY_PHOTO_FOLDER")) { "no photo folder" }),
                value("AHAARLY_PHOTO_KEY"), value("AHAARLY_PHOTO_SESSION"), value("AHAARLY_PHOTO_OUT")?.let(::File),
                (value("AHAARLY_PHOTO_RUNS") ?: "${PhotoScore.RUNS}").toInt().also { require(it in 1..PhotoScore.RUNS) },
                BigDecimal(value("AHAARLY_PHOTO_CAP") ?: "4").also { require(it.signum() > 0) },
                value("AHAARLY_PHOTO_FAST_ONLY") == "1", value("AHAARLY_PHOTO_TALK")?.let(::File),
                value("AHAARLY_PHOTO_REPLY") == "1")
        }
    }
}

/** MR-11: the paid photo test. Opt-in only; a plain unit test run skips it. Never in CI. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoModelTest {
    @Test fun `MR-11 compare the fast and the deep model on the same photos`() {
        val options = PhotoTestOptions.from(System::getenv)
        assumeTrue("Run scripts/photo_model_test.sh to compare the models on photos", options != null)
        requireNotNull(options)
        val repository = File("..").canonicalFile
        listOfNotNull(options.folder, options.out).forEach {
            require(!it.canonicalFile.startsWith(repository)) { "Keep the photos and results outside the repository (MR-11)" }
        }
        // A parser message quotes the file, so only this phrase is shown.
        val manifest = runCatching { PhotoScore.parse(File(options.folder, "manifest.json").readText()) }.getOrNull()
            ?.let { all -> if (System.getenv("AHAARLY_PHOTO_MEALS_ONLY") == "1") all.copy(photos = all.photos.filter { it.kind == "meal" }) else all }
        val problems = if (manifest == null) listOf("manifest.json is missing or not in the format of scripts/photo_model_test.sh")
            else PhotoScore.problems(manifest, options.folder)
        problems.forEach { println("MR problem: $it") }
        assertEquals("the photo list is not usable", 0, problems.size)
        val upstream = when {
            options.dryRun -> null
            options.session != null -> Upstream.proxy(AuthConfig.BASE_URL, options.session)
            else -> Upstream.direct(requireNotNull(options.key) { "no key" })
        }
        val terminal = options.talk?.takeUnless { options.dryRun }?.let(::PipeTerminal)
        val run = PhotoTestRun(PhotoTestConfig(RuntimeEnvironment.getApplication(), options.folder, requireNotNull(manifest),
            upstream, options.out.takeUnless { options.dryRun }, options.runs, options.cap,
            // HA-17 allows 20 AI requests a minute for one account.
            minIntervalMs = if (options.session != null) 3_100 else 0,
            models = if (options.fastOnly) listOf(HAIKU) else PhotoScore.BOTH, talk = terminal?.let(::PhotoTalk), replying = options.replying))
        terminal.use { if (options.dryRun) run.dryRun() else run.execute() }
    }
}

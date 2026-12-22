package com.piyushdoorwar.ahaarly.cost

import android.app.Application
import com.piyushdoorwar.ahaarly.core.auth.AuthConfig
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** CM-01, CM-02: what the script passes in. Nothing is read further without the opt-in. */
class CostOptions(
    val session: String?, val key: String?, val inputFile: File, val out: File,
    val mealPhoto: File?, val labelPhoto: File?,
) {
    companion object {
        const val OPT_IN = "AHAARLY_COST_MEASUREMENT"

        fun from(env: (String) -> String?): CostOptions? {
            if (env(OPT_IN) != "1") return null
            fun value(name: String) = env(name)?.takeIf(String::isNotBlank)
            return CostOptions(value("AHAARLY_COST_SESSION"), value("AHAARLY_COST_KEY"),
                File(requireNotNull(value("AHAARLY_COST_INPUT")) { "AHAARLY_COST_INPUT is not set" }),
                File(value("AHAARLY_COST_OUT") ?: "build/cost-measurement"),
                value("AHAARLY_COST_MEAL_PHOTO")?.let(::File), value("AHAARLY_COST_LABEL_PHOTO")?.let(::File))
        }
    }
}

/**
 * Spec 46, CM-01: the paid measurement. Opt-in only, started by scripts/cost_measurement.sh;
 * a plain unit test run skips it. Never in CI.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class CostMeasurementTest {
    @Test fun `CM-07 measure the cost of each AI action`() {
        val options = CostOptions.from(System::getenv)
        assumeTrue("Run scripts/cost_measurement.sh to measure AI costs", options != null)
        requireNotNull(options)
        // CM-03: the operator's own photos stay outside the repository.
        val repository = File("..").canonicalFile
        listOfNotNull(options.mealPhoto, options.labelPhoto).forEach {
            require(!it.canonicalFile.startsWith(repository)) { "Keep your own photos outside the repository (CM-03)" }
        }
        val context = RuntimeEnvironment.getApplication()
        val report = CostRun(CostConfig(
            context = context,
            input = CostMath.parseInput(options.inputFile.readText()),
            proxy = options.session?.let { Upstream.proxy(AuthConfig.BASE_URL, it) },
            direct = options.key?.let { Upstream.direct(it) },
            out = options.out,
            photos = Photos(File(context.cacheDir, "cost-photos"), options.mealPhoto, options.labelPhoto),
            // HA-17 allows 20 AI requests a minute for one account.
            minIntervalMs = if (options.session != null) 3_100 else 0,
        )).execute()
        println("CM verdict=${report.verdict} spentUsd=${report.spentUsd}")
        report.failures.forEach { println("CM failed: $it") }
        report.incomplete.forEach { println("CM incomplete: $it") }
        report.warnings.forEach { println("CM warning: $it") }
        report.value.forEach { value -> value.needsAcceptance.forEach { println("CM needs written acceptance (CM-14): $it") } }
        assertEquals("the measurement did not pass", "pass", report.verdict)
    }
}

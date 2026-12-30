import java.time.LocalDate
import java.time.Month
import java.time.ZoneOffset
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import java.time.format.TextStyle
import java.util.Locale

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// RL-02: version name from the release tag (CI sets AHAARLY_VERSION from `v1.2.3`),
// version code = major*10000 + minor*100 + patch. Local builds are 0.0.0-dev / 1.
val ahaarlyVersion: String = System.getenv("AHAARLY_VERSION") ?: "0.0.0-dev"
val ahaarlyVersionCode: Int = Regex("""^(\d+)\.(\d+)\.(\d+)$""").matchEntire(ahaarlyVersion)
    ?.destructured?.let { (major, minor, patch) -> major.toInt() * 10000 + minor.toInt() * 100 + patch.toInt() }
    ?: 1

// RL-04: release signing only from CI secrets, passed as environment variables.
val signingEnv = listOf("AHAARLY_KEYSTORE_FILE", "AHAARLY_KEYSTORE_PASSWORD", "AHAARLY_KEY_ALIAS", "AHAARLY_KEY_PASSWORD")
    .associateWith { System.getenv(it) }
val hasReleaseSigning = signingEnv.values.all { !it.isNullOrBlank() }
val signingEnvUpload = listOf("AHAARLY_UPLOAD_KEYSTORE_FILE", "AHAARLY_UPLOAD_KEYSTORE_PASSWORD",
    "AHAARLY_UPLOAD_KEY_ALIAS", "AHAARLY_UPLOAD_KEY_PASSWORD").associateWith { System.getenv(it) }
val hasUploadSigning = signingEnvUpload.values.all { !it.isNullOrBlank() }

// ON-04: copy the Terms body and its version out of the site page. Fails the build if either is missing.
val generateTermsAsset = tasks.register("generateTermsAsset") {
    val page = rootProject.file("site/terms/index.html")
    val out = layout.buildDirectory.dir("generated/terms/assets")
    inputs.file(page)
    outputs.dir(out)
    doLast {
        val html = page.readText()
        val match = Regex("""class="updated">Version: (\d{1,2}) ([A-Z][a-z]+) (\d{4})<""").find(html)
            ?: error("The Terms page has no visible version date (ON-04)")
        val month = Month.entries.first { it.getDisplayName(TextStyle.FULL, Locale.ENGLISH) == match.groupValues[2] }
        val version = "%s-%02d-%02d".format(match.groupValues[3], month.value, match.groupValues[1].toInt())
        val start = html.indexOf("<div class=\"page-body\">")
        val end = html.lastIndexOf("</main>")
        check(start in 0 until end) { "The Terms page body was not found (ON-04)" }
        val dir = out.get().asFile
        dir.mkdirs()
        val body = html.substring(start, end)
            .replace(Regex("""<section class="prose-card"><h2>Contents</h2>.*?</section>""", RegexOption.DOT_MATCHES_ALL), "")
        File(dir, "terms-body.html").writeText(body)
        File(dir, "terms-version.txt").writeText(version)
    }
}

android {
    namespace = "com.piyushdoorwar.ahaarly"
    // Compose 1.13 needs compileSdk 37.1+; the newest stable platform is 37.2.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.piyushdoorwar.ahaarly"
        testInstrumentationRunner = "com.piyushdoorwar.ahaarly.smoke.SmokeRunner"
        minSdk = 34
        targetSdk = 37
        versionCode = ahaarlyVersionCode
        versionName = ahaarlyVersion
        // LI-22: enable release builds only in a reviewed spec/code change after the Terms are live.
        buildConfigField("boolean", "LABEL_INSIGHTS_AVAILABLE", "false")
        // QR-01: a phone date before this one can't be right.
        buildConfigField("long", "BUILD_EPOCH_DAY", "${LocalDate.now(ZoneOffset.UTC).toEpochDay()}L")
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("siteRelease") {
                storeFile = file(signingEnv.getValue("AHAARLY_KEYSTORE_FILE")!!)
                storePassword = signingEnv["AHAARLY_KEYSTORE_PASSWORD"]
                keyAlias = signingEnv["AHAARLY_KEY_ALIAS"]
                keyPassword = signingEnv["AHAARLY_KEY_PASSWORD"]
            }
        }
        if (hasUploadSigning) {
            create("playUpload") {
                storeFile = file(signingEnvUpload.getValue("AHAARLY_UPLOAD_KEYSTORE_FILE")!!)
                storePassword = signingEnvUpload["AHAARLY_UPLOAD_KEYSTORE_PASSWORD"]
                keyAlias = signingEnvUpload["AHAARLY_UPLOAD_KEY_ALIAS"]
                keyPassword = signingEnvUpload["AHAARLY_UPLOAD_KEY_PASSWORD"]
            }
        }
    }

    // UP-09: identical application ID and version; only distribution differs.
    flavorDimensions += "distribution"
    productFlavors {
        create("site") {
            dimension = "distribution"
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("siteRelease")
        }
        create("play") {
            dimension = "distribution"
            if (hasUploadSigning) signingConfig = signingConfigs.getByName("playUpload")
        }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "LABEL_INSIGHTS_AVAILABLE", "true")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // LI-15: both flavor runners consume the single shared ruleset and golden vectors.
    sourceSets.getByName("main").resources.srcDir(rootProject.file("shared/label-insights"))

    // ON-04: the Terms page is bundled at build time, so the in-app reader works offline and can
    // never differ from site/terms/index.html. The version is its visible "Version: 17 December 2026" date.
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/terms/assets").get().asFile)

    buildFeatures {
        buildConfig = true
        compose = true
    }

    packaging {
        resources {
            // Transitive jars of the Anthropic SDK ship duplicate META-INF files (R-02).
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/INDEX.LIST",
                "META-INF/*.kotlin_module",
            )
        }
    }
}

// ON-04: anything that reads the assets (merge, lint, packaging) runs after the Terms copy exists.
tasks.configureEach {
    if (name != "generateTermsAsset" && (Regex("merge.*Assets").matches(name) || name.contains("Lint", ignoreCase = true))) {
        dependsOn(generateTermsAsset)
    }
}

// UP-15: the site release APK carries phone ABIs only; debug, the CI emulator and the Play AAB are unchanged.
androidComponents {
    onVariants(selector().withBuildType("release").withFlavor("distribution" to "site")) { variant ->
        variant.packaging.jniLibs.excludes.addAll("**/x86/**", "**/x86_64/**")
    }
}

// PI-01, BL-01: only the Play build links Play Integrity and the Play Billing Library. CI runs this
// check with the unit tests.
tasks.register("checkPlayIntegrityClasspath") {
    group = "verification"
    description = "PI-01, BL-01: siteRelease has no com.google.android.play:integrity or com.android.billingclient; playRelease has both."
    val siteRoot = configurations.named("siteReleaseRuntimeClasspath").flatMap { it.incoming.resolutionResult.rootComponent }
    val playRoot = configurations.named("playReleaseRuntimeClasspath").flatMap { it.incoming.resolutionResult.rootComponent }
    doLast {
        fun modules(root: ResolvedComponentResult): Set<String> {
            val seen = mutableSetOf<ResolvedComponentResult>()
            val found = mutableSetOf<String>()
            val queue = ArrayDeque(listOf(root))
            while (queue.isNotEmpty()) {
                val component = queue.removeFirst()
                if (!seen.add(component)) continue
                (component.id as? ModuleComponentIdentifier)?.let { found += "${it.group}:${it.module}" }
                component.dependencies.filterIsInstance<ResolvedDependencyResult>().forEach { queue += it.selected }
            }
            return found
        }
        val site = modules(siteRoot.get())
        val play = modules(playRoot.get())
        val integrity = "com.google.android.play:integrity"
        check(integrity !in site) { "PI-01: the siteRelease runtime classpath must not have $integrity" }
        check(integrity in play) { "PI-01: the playRelease runtime classpath must have $integrity" }
        // BL-01: no module of the billing group in the site APK (billing, billing-ktx or anything they pull in).
        val billing = "com.android.billingclient:billing"
        check(site.none { it.startsWith("com.android.billingclient:") }) {
            "BL-01: the siteRelease runtime classpath must not have com.android.billingclient"
        }
        check(billing in play) { "BL-01: the playRelease runtime classpath must have $billing" }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.datastore.preferences)
    implementation(libs.tink.android)
    implementation(libs.anthropic.java)
    implementation(libs.commonmark.core)
    implementation(libs.commonmark.tables)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.health.connect)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.google.id)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    // UP-11: bundled models for the site APK, Google Play services models for the Play AAB.
    "siteImplementation"(libs.mlkit.barcode.scanning)
    "siteImplementation"(libs.mlkit.text.latin)
    "siteImplementation"(libs.mlkit.text.devanagari)
    "playImplementation"(libs.gms.mlkit.barcode.scanning)
    "playImplementation"(libs.gms.mlkit.text.latin)
    "playImplementation"(libs.gms.mlkit.text.devanagari)
    // UP-13: Play in-app updates in the Play AAB only; the site APK carries none of it.
    "playImplementation"(libs.play.app.update)
    // PI-01: Play Integrity standard requests in the Play AAB only; the site APK carries none of it.
    "playImplementation"(libs.play.integrity)
    // BL-01: Google Play Billing in the Play AAB only; the site APK carries none of it.
    "playImplementation"(libs.play.billing)
    implementation(libs.google.play.auth)
    implementation(libs.work.runtime)

    constraints {
        // SEC-20: only raises the version that other libraries bring in.
        implementation(libs.guava) { because("GHSA-xxph-c9ww-hj94 is fixed in 33.7.2") }
        implementation(libs.opentelemetry.api) { because("SEC-22: brought in by the Anthropic SDK") }
    }

    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)

    // PL-26: production Compose components in an isolated instrumentation application.
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    debugImplementation(libs.compose.ui.test.manifest)
}

// SEC-22: lint and the symbol processor run on their own classpaths, outside the app's.
configurations.matching { it.name == "androidLintTool" || it.name.startsWith("ksp") }.configureEach {
    val tool = name
    listOf(libs.bouncycastle.bcprov, libs.bouncycastle.bcpkix, libs.commons.lang3, libs.httpclient, libs.guava.jre)
        .forEach { project.dependencies.constraints.add(tool, it) }
}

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

// UP-10: the site release APK carries phone ABIs only; debug, the CI emulator and the Play AAB are unchanged.
androidComponents {
    onVariants(selector().withBuildType("release").withFlavor("distribution" to "site")) { variant ->
        variant.packaging.jniLibs.excludes.addAll("**/x86/**", "**/x86_64/**")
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
    implementation(libs.google.play.auth)
    implementation(libs.work.runtime)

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

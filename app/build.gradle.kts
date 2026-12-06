plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// RL-02: version name from the release tag (CI sets THALI_VERSION from `v1.2.3`),
// version code = major*10000 + minor*100 + patch. Local builds are 0.0.0-dev / 1.
val thaliVersion: String = System.getenv("THALI_VERSION") ?: "0.0.0-dev"
val thaliVersionCode: Int = Regex("""^(\d+)\.(\d+)\.(\d+)$""").matchEntire(thaliVersion)
    ?.destructured?.let { (major, minor, patch) -> major.toInt() * 10000 + minor.toInt() * 100 + patch.toInt() }
    ?: 1

// RL-04: release signing only from CI secrets, passed as environment variables.
val signingEnv = listOf("THALI_KEYSTORE_FILE", "THALI_KEYSTORE_PASSWORD", "THALI_KEY_ALIAS", "THALI_KEY_PASSWORD")
    .associateWith { System.getenv(it) }
val hasReleaseSigning = signingEnv.values.all { !it.isNullOrBlank() }

android {
    namespace = "com.piyushdoorwar.thali"
    // Compose 1.13 needs compileSdk 37.1+; the newest stable platform is 37.2.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.piyushdoorwar.thali"
        minSdk = 34
        targetSdk = 37
        versionCode = thaliVersionCode
        versionName = thaliVersion
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(signingEnv.getValue("THALI_KEYSTORE_FILE")!!)
                storePassword = signingEnv["THALI_KEYSTORE_PASSWORD"]
                keyAlias = signingEnv["THALI_KEY_ALIAS"]
                keyPassword = signingEnv["THALI_KEY_PASSWORD"]
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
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

    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
}

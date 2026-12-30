// AGP 9 compiles Kotlin itself (built-in Kotlin), so there is no kotlin-android plugin.
// SEC-22: the build tools bring older libraries with known advisories; this only raises them.
buildscript {
    dependencies {
        constraints {
            classpath(libs.bouncycastle.bcprov)
            classpath(libs.bouncycastle.bcpkix)
            classpath(libs.jose4j)
            classpath(libs.jdom2)
            classpath(libs.commons.lang3)
            classpath(libs.httpclient)
            classpath(libs.guava.jre)
        }
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
}

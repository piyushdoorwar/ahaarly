package com.piyushdoorwar.ahaarly.ui.onboarding

import android.content.Context

/**
 * ON-04: the Terms body and version bundled at build time from `site/terms/index.html`
 * (see `generateTermsAsset` in app/build.gradle.kts), so the reader works offline and cannot drift
 * from the website. The version is the page's visible date as `YYYY-MM-DD`.
 */
internal object TermsAsset {
    fun version(context: Context): String = read(context, "terms-version.txt").trim()
    fun body(context: Context): String = read(context, "terms-body.html")

    private fun read(context: Context, name: String): String =
        context.assets.open(name).bufferedReader().use { it.readText() }
}

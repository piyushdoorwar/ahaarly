package com.piyushdoorwar.ahaarly.data.integrity

import android.content.Context
import com.piyushdoorwar.ahaarly.core.integrity.IntegrityConfig
import com.piyushdoorwar.ahaarly.core.integrity.IntegrityGate
import kotlinx.coroutines.CoroutineScope

/**
 * PI-01: the site APK has no Play Integrity dependency, never requests a token and never sends an
 * `Ahaarly-Integrity-*` header, whatever the credits summary says.
 */
@Suppress("UNUSED_PARAMETER")
class AppIntegrity(context: Context, scope: CoroutineScope) {
    val gate: IntegrityGate get() = IntegrityGate.None

    fun configure(config: IntegrityConfig) = Unit
}

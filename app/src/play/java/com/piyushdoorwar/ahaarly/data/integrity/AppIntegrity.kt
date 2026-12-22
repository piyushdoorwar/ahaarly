package com.piyushdoorwar.ahaarly.data.integrity

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.StandardIntegrityException
import com.google.android.play.core.integrity.StandardIntegrityManager.PrepareIntegrityTokenRequest
import com.google.android.play.core.integrity.StandardIntegrityManager.StandardIntegrityTokenRequest
import com.piyushdoorwar.ahaarly.core.integrity.IntegrityConfig
import com.piyushdoorwar.ahaarly.core.integrity.IntegrityErrorCode
import com.piyushdoorwar.ahaarly.core.integrity.IntegrityException
import com.piyushdoorwar.ahaarly.core.integrity.IntegrityGate
import com.piyushdoorwar.ahaarly.core.integrity.IntegrityProviderSource
import com.piyushdoorwar.ahaarly.core.integrity.IntegrityTokenProvider
import com.piyushdoorwar.ahaarly.core.integrity.IntegrityTokens
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * PI-01, PI-10, PI-13: the Play build's integrity checks. Standard requests only (PI-02); the
 * provider and tokens stay in memory (PI-15). [scope] is the container's background scope, so
 * preparing never runs on the main thread.
 */
class AppIntegrity(context: Context, scope: CoroutineScope) {
    private val tokens = IntegrityTokens(PlayIntegritySource(context), scope)

    val gate: IntegrityGate get() = tokens

    /** PI-06, PI-10: the configuration from the last credits summary, fresh or remembered. */
    fun configure(config: IntegrityConfig) = tokens.configure(config)
}

/** The thin wrapper around Google Play's `StandardIntegrityManager`. */
private class PlayIntegritySource(context: Context) : IntegrityProviderSource {
    private val appContext = context.applicationContext
    // Created on the first prepare, which runs in the background.
    private val manager by lazy { IntegrityManagerFactory.createStandard(appContext) }

    override suspend fun prepare(cloudProjectNumber: Long): IntegrityTokenProvider {
        val provider = manager.prepareIntegrityToken(
            PrepareIntegrityTokenRequest.builder()
                .setCloudProjectNumber(cloudProjectNumber)
                .build(),
        ).await()
        return object : IntegrityTokenProvider {
            override suspend fun request(requestHash: String): String = provider.request(
                StandardIntegrityTokenRequest.builder()
                    .setRequestHash(requestHash)
                    .build(),
            ).await().token()
        }
    }
}

/** PI-13: a Play failure becomes its error code name; nothing about it is logged (PI-15). */
private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { value -> if (continuation.isActive) continuation.resume(value) }
    addOnFailureListener { error ->
        if (continuation.isActive) {
            val code = (error as? StandardIntegrityException)?.let { IntegrityErrorCode.nameOf(it.errorCode) }
            continuation.resumeWithException(IntegrityException(code))
        }
    }
    addOnCanceledListener { if (continuation.isActive) continuation.resumeWithException(IntegrityException(null)) }
}

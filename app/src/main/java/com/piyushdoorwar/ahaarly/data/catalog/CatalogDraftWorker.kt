package com.piyushdoorwar.ahaarly.data.catalog

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDraftSubmission
import com.piyushdoorwar.ahaarly.core.barcode.CatalogShareDecision
import com.piyushdoorwar.ahaarly.core.barcode.catalogShareDecision
import com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient
import com.piyushdoorwar.ahaarly.data.db.packagedShare
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json

class CatalogDraftWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = (applicationContext as AhaarlyApp).container
        if (!app.databaseGate.open()) return Result.retry() // QR-03: nothing is lost; it waits for the data.
        val dao = app.database.dayDao()
        val markerId = inputData.getString("marker")
        suspend fun finish(state: String): Result {
            if (markerId != null) listOf("ready", "queued").forEach { dao.transitionAction(markerId, it, state) }
            return Result.success()
        }
        val queuedAt = inputData.getLong("queuedAt", 0)
        if (catalogDraftExpired(queuedAt)) return finish("not_shared")
        val draft = inputData.getString("draft") ?: return finish("not_shared")
        val owner = inputData.getString("owner") ?: return finish("not_shared")
        val submission = runCatching { Json.decodeFromString<CatalogDraftSubmission>(draft) }.getOrNull()
            ?: return finish("not_shared")
        suspend fun allowed(): Boolean {
            if (catalogDraftExpired(queuedAt)) return false
            val settings = app.settings.values.first()
            if (catalogShareDecision(settings.shareCatalogProducts,
                    owner, settings.account?.id) != CatalogShareDecision.READY) return false
            if (markerId == null) return true
            val marker = dao.action(markerId) ?: return false
            val pending = marker.packagedShare() ?: return false
            return marker.state in setOf("ready", "queued") && pending.owner == owner && pending.draft == submission
        }
        val audit = app.telemetry.startWriteAttemptAudit("catalog_delivery")
        val outcome = try {
            runCatalogDraftAttempt(
                submission, draft, ::allowed, { app.sessions.useSaved() }, app.authClient,
                clientDraftId = markerId ?: "${owner}:${submission.barcode}:${queuedAt}",
            )
        } catch (e: Exception) {
            audit("uncertain")
            throw e
        }
        audit(when (outcome) {
            CatalogDraftAttempt.RETRY -> "retry_pending"
            CatalogDraftAttempt.NOT_SHARED,
            CatalogDraftAttempt.QUOTA,
            CatalogDraftAttempt.INVALID,
            CatalogDraftAttempt.FAILED -> "blocked"
            CatalogDraftAttempt.ALREADY_LISTED -> "already_listed"
            CatalogDraftAttempt.SHARED -> "acknowledged"
        })
        return when (outcome) {
            CatalogDraftAttempt.RETRY -> Result.retry()
            else -> finish(checkNotNull(outcome.markerState))
        }
    }

    companion object {
        private const val TAG = "catalog-product-draft"

        private fun request(owner: String, draft: CatalogDraftSubmission, marker: String? = null,
            queuedAt: Long = System.currentTimeMillis()) =
            OneTimeWorkRequestBuilder<CatalogDraftWorker>()
                .addTag(TAG)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(workDataOf("draft" to Json.encodeToString(draft), "owner" to owner,
                    "queuedAt" to queuedAt, "marker" to marker))
                .build()

        internal fun enqueue(context: Context, owner: String, draft: CatalogDraftSubmission) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "catalog-draft:$owner:${draft.barcode}",
                ExistingWorkPolicy.KEEP,
                request(owner, draft),
            )
        }

        /** Durable unique work per receipt. Wait only for WorkManager to persist the request, not for network I/O. */
        internal suspend fun enqueueTracked(context: Context, owner: String, draft: CatalogDraftSubmission,
            marker: String, queuedAt: Long) {
            withContext(Dispatchers.IO) {
                WorkManager.getInstance(context).enqueueUniqueWork(marker, ExistingWorkPolicy.KEEP,
                    request(owner, draft, marker, queuedAt)).result.get()
            }
        }

        /** ST-21: wait for cancellation to be persisted before permitting a new opt-in. */
        internal suspend fun cancelPendingAndWait(context: Context) = withContext(Dispatchers.IO) {
            // Invalidate durable My Foods receipts before cancelling work, even if work was never scheduled.
            (context.applicationContext as AhaarlyApp).container.database.myFoodCatalog().cancelPending()
            WorkManager.getInstance(context).cancelAllWorkByTag(TAG).result.get()
        }
    }
}

internal fun catalogDraftExpired(queuedAt: Long, now: Long = System.currentTimeMillis()): Boolean =
    queuedAt <= 0 || now - queuedAt >= Duration.ofDays(7).toMillis()

/** RL-26 / SC-09: the daily quota is terminal; transient throttling can recover. */
internal fun shouldRetryCatalogDraft(statusCode: Int, errorCode: String?): Boolean =
    statusCode == 426 || statusCode in 500..599 ||
        (statusCode == 429 && errorCode == "rate_limited")

/** RL-26: one WorkManager attempt, exercising the real HTTP client and rechecking consent
 * before mutation. The serialized input is unchanged across retries. */
internal enum class CatalogDraftAttempt(val markerState: String?, val myFoodState: String?) {
    RETRY(null, null),
    NOT_SHARED("not_shared", "not_shared"),
    ALREADY_LISTED("already_listed", "already_listed"),
    SHARED("shared", "submitted"),
    QUOTA("not_shared", "quota"),
    INVALID("not_shared", "invalid"),
    FAILED("not_shared", "failed"),
}

internal suspend fun runCatalogDraftAttempt(
    submission: CatalogDraftSubmission,
    draft: String,
    allowed: suspend () -> Boolean,
    savedSession: suspend () -> String?,
    client: BackendAuthClient,
    alwaysRecheck: Boolean = false,
    clientDraftId: String? = null,
): CatalogDraftAttempt {
    if (!allowed()) return CatalogDraftAttempt.NOT_SHARED
    val session = savedSession() ?: return CatalogDraftAttempt.RETRY
    return try {
        // PK-17 / SC-07: recheck the catalog before every automatic or web contribution.
        if (alwaysRecheck || submission.source == "web_search" || submission.capture != null) {
            try {
                client.lookupBarcode(submission.barcode, session)
                return CatalogDraftAttempt.ALREADY_LISTED
            } catch (e: BackendAuthClient.AuthHttpException) {
                if (e.statusCode != 404 || e.errorCode != "product_not_found") throw e
            }
        }
        if (!allowed()) return CatalogDraftAttempt.NOT_SHARED
        client.submitCatalogDraft(draft, session, clientDraftId = clientDraftId)
        CatalogDraftAttempt.SHARED
    } catch (e: BackendAuthClient.AuthHttpException) {
        when {
            e.statusCode == 409 && e.errorCode == "catalog_product_exists" -> CatalogDraftAttempt.ALREADY_LISTED
            shouldRetryCatalogDraft(e.statusCode, e.errorCode) -> CatalogDraftAttempt.RETRY
            e.statusCode == 429 -> CatalogDraftAttempt.QUOTA
            e.statusCode == 400 -> CatalogDraftAttempt.INVALID
            e.statusCode == 401 || e.statusCode == 403 -> CatalogDraftAttempt.NOT_SHARED
            else -> CatalogDraftAttempt.FAILED
        }
    } catch (_: IOException) {
        CatalogDraftAttempt.RETRY
    }
}

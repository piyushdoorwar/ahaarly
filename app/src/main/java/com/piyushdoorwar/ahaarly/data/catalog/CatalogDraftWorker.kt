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
        val dao = app.database.dayDao()
        val markerId = inputData.getString("marker")
        suspend fun finish(state: String): Result {
            if (markerId != null) listOf("ready", "queued").forEach { dao.transitionAction(markerId, it, state) }
            return Result.success()
        }
        val queuedAt = inputData.getLong("queuedAt", 0)
        if (System.currentTimeMillis() - queuedAt >= Duration.ofDays(7).toMillis()) return finish("not_shared")
        val draft = inputData.getString("draft") ?: return finish("not_shared")
        val owner = inputData.getString("owner") ?: return finish("not_shared")
        val submission = runCatching { Json.decodeFromString<CatalogDraftSubmission>(draft) }.getOrNull()
            ?: return finish("not_shared")
        suspend fun allowed(): Boolean {
            val settings = app.settings.values.first()
            if (catalogShareDecision(settings.shareCatalogProducts, settings.catalogSharingNoticeSeen || submission.capture == null,
                    owner, settings.account?.id) != CatalogShareDecision.READY) return false
            if (markerId == null) return true
            val marker = dao.action(markerId) ?: return false
            val pending = marker.packagedShare() ?: return false
            return marker.state in setOf("ready", "queued") && pending.owner == owner && pending.draft == submission
        }
        if (!allowed()) return finish("not_shared")
        val session = app.sessions.useSaved() ?: return Result.retry()

        return try {
            // PK-17 / SC-07: recheck the catalog before every automatic or web contribution.
            if (submission.source == "web_search" || submission.capture != null) {
                try {
                    app.authClient.lookupBarcode(submission.barcode, session)
                    return finish("already_listed")
                } catch (e: BackendAuthClient.AuthHttpException) {
                    if (e.statusCode != 404 || e.errorCode != "product_not_found") throw e
                }
            }
            if (!allowed()) return finish("not_shared")
            app.authClient.submitCatalogDraft(draft, session)
            finish("shared")
        } catch (e: BackendAuthClient.AuthHttpException) {
            if (e.statusCode == 409 && e.errorCode == "catalog_product_exists") finish("already_listed")
            else if (shouldRetryCatalogDraft(e.statusCode, e.errorCode)) Result.retry()
            else finish("not_shared")
        } catch (_: IOException) {
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "catalog-product-draft"

        private fun request(owner: String, draft: CatalogDraftSubmission, marker: String? = null) =
            OneTimeWorkRequestBuilder<CatalogDraftWorker>()
                .addTag(TAG)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(workDataOf("draft" to Json.encodeToString(draft), "owner" to owner,
                    "queuedAt" to System.currentTimeMillis(), "marker" to marker))
                .build()

        internal fun enqueue(context: Context, owner: String, draft: CatalogDraftSubmission) {
            WorkManager.getInstance(context).enqueue(request(owner, draft))
        }

        /** Durable unique work per receipt. Wait only for WorkManager to persist the request, not for network I/O. */
        internal suspend fun enqueueTracked(context: Context, owner: String, draft: CatalogDraftSubmission, marker: String) {
            withContext(Dispatchers.IO) {
                WorkManager.getInstance(context).enqueueUniqueWork(marker, ExistingWorkPolicy.KEEP,
                    request(owner, draft, marker)).result.get()
            }
        }

        internal fun cancelPending(context: Context) {
            WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
        }

        /** ST-21: wait for cancellation to be persisted before permitting a new opt-in. */
        internal suspend fun cancelPendingAndWait(context: Context) = withContext(Dispatchers.IO) {
            WorkManager.getInstance(context).cancelAllWorkByTag(TAG).result.get()
        }
    }
}

/** RL-26 / SC-09: the daily quota is terminal; transient throttling can recover. */
internal fun shouldRetryCatalogDraft(statusCode: Int, errorCode: String?): Boolean =
    statusCode == 426 || statusCode in 500..599 ||
        (statusCode == 429 && errorCode == "rate_limited")

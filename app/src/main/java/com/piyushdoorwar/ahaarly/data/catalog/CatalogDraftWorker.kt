package com.piyushdoorwar.ahaarly.data.catalog

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDraftSubmission
import com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json

class CatalogDraftWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val queuedAt = inputData.getLong("queuedAt", 0)
        if (System.currentTimeMillis() - queuedAt >= Duration.ofDays(7).toMillis()) return Result.success()
        val draft = inputData.getString("draft") ?: return Result.success()
        val owner = inputData.getString("owner") ?: return Result.success()
        val app = (applicationContext as AhaarlyApp).container
        val settings = app.settings.values.first()
        if (!settings.shareCatalogProducts || settings.account?.id != owner) return Result.success()
        val session = app.sessions.useSaved() ?: return Result.retry()

        return try {
            // SC-07: do not contribute a web result if the catalog now has an approved row.
            val submission = runCatching { Json.decodeFromString<CatalogDraftSubmission>(draft) }.getOrNull()
                ?: return Result.success()
            if (submission.source == "web_search") {
                try {
                    app.authClient.lookupBarcode(submission.barcode, session)
                    return Result.success()
                } catch (e: BackendAuthClient.AuthHttpException) {
                    if (e.statusCode != 404 || e.errorCode != "product_not_found") throw e
                }
            }
            app.authClient.submitCatalogDraft(draft, session)
            Result.success()
        } catch (e: BackendAuthClient.AuthHttpException) {
            if (e.statusCode == 429 || e.statusCode == 426 || e.statusCode in 500..599) Result.retry()
            else Result.success()
        } catch (_: IOException) {
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "catalog-product-draft"

        internal fun enqueue(context: Context, owner: String, draft: CatalogDraftSubmission) {
            val work = OneTimeWorkRequestBuilder<CatalogDraftWorker>()
                .addTag(TAG)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(workDataOf("draft" to Json.encodeToString(draft), "owner" to owner,
                    "queuedAt" to System.currentTimeMillis()))
                .build()
            WorkManager.getInstance(context).enqueue(work)
        }

        internal fun cancelPending(context: Context) {
            WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
        }
    }
}

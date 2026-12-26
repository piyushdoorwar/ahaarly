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
import com.piyushdoorwar.ahaarly.core.barcode.CatalogShareDecision
import com.piyushdoorwar.ahaarly.core.barcode.catalogShareDecision
import com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient
import com.piyushdoorwar.ahaarly.data.db.MyFoodCatalogReceipt
import com.piyushdoorwar.ahaarly.core.model.MyFood
import kotlinx.serialization.json.Json
import java.io.IOException
import kotlinx.coroutines.flow.first

/** A receipt is committed before scheduling. WorkManager may retry only the original document. */
class MyFoodCatalogWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = (applicationContext as AhaarlyApp).container
        if (!app.databaseGate.open()) return Result.retry() // QR-03: nothing is lost; it waits for the data.
        val dao = app.database.myFoodCatalog()
        val foodId = inputData.getString("foodId") ?: return Result.success()
        val operation = inputData.getString("operation") ?: return Result.success()
        val row = dao.get(foodId)?.takeIf { it.operationId == operation && it.state == "pending" }
            ?: return Result.success()
        val audit = app.telemetry.startWriteAttemptAudit("catalog_delivery")
        suspend fun finish(state: String): Result {
            val changed = try { dao.finish(foodId, operation, state) }
                catch (e: Exception) { audit("uncertain"); throw e }
            audit(if (changed != 1) "receipt_conflict" else when (state) {
                "submitted" -> "acknowledged"
                "already_listed" -> "already_listed"
                else -> "blocked"
            })
            return Result.success()
        }
        fun retry(): Result {
            audit("retry_pending")
            return Result.retry()
        }
        if (catalogDraftExpired(row.createdAt)) return finish("expired")
        val submission = row.draft() ?: return finish("invalid")
        suspend fun allowed(): Boolean {
            val settings = app.settings.values.first()
            if (catalogShareDecision(settings.shareCatalogProducts,
                    row.owner, settings.account?.id) != CatalogShareDecision.READY || dao.get(foodId) != row)
                return false
            val saved = app.database.syncOutbox().food(foodId) ?: return false
            val food = runCatching { Json.decodeFromString<MyFood>(saved.data) }.getOrNull() ?: return false
            return submission.matchesSavedFood(food)
        }
        val outcome = try {
            runCatalogDraftAttempt(
                submission = submission,
                draft = row.document,
                allowed = ::allowed,
                savedSession = { app.sessions.useSaved() },
                client = app.authClient,
                alwaysRecheck = true,
                clientDraftId = row.operationId,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            audit("uncertain")
            throw e
        }
        return when (outcome) {
            CatalogDraftAttempt.RETRY -> retry()
            else -> finish(checkNotNull(outcome.myFoodState))
        }
    }

    companion object {
        internal suspend fun enqueue(context: Context, row: MyFoodCatalogReceipt) {
            if (row.state != "pending") return
            val request = OneTimeWorkRequestBuilder<MyFoodCatalogWorker>()
                .addTag("catalog-product-draft")
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(workDataOf("foodId" to row.foodId, "operation" to row.operationId))
                .build()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                WorkManager.getInstance(context).enqueueUniqueWork("my-food-catalog:" + row.operationId,
                    ExistingWorkPolicy.KEEP, request).result.get()
            }
        }
    }
}

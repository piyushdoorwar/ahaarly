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
            if (catalogShareDecision(settings.shareCatalogProducts, settings.catalogSharingNoticeSeen,
                    row.owner, settings.account?.id) != CatalogShareDecision.READY || dao.get(foodId) != row)
                return false
            val saved = app.database.syncOutbox().food(foodId) ?: return false
            val food = runCatching { Json.decodeFromString<MyFood>(saved.data) }.getOrNull() ?: return false
            return submission.matchesSavedFood(food)
        }
        if (!allowed()) return finish("not_shared")
        val session = app.sessions.useSaved() ?: return retry()
        return try {
            try {
                app.authClient.lookupBarcode(submission.barcode, session)
                return finish("already_listed")
            } catch (e: BackendAuthClient.AuthHttpException) {
                if (e.statusCode != 404 || e.errorCode != "product_not_found") throw e
            }
            if (!allowed()) return finish("not_shared")
            app.authClient.submitCatalogDraft(row.document, session)
            finish("submitted")
        } catch (e: BackendAuthClient.AuthHttpException) {
            when {
                e.statusCode == 409 && e.errorCode == "catalog_product_exists" -> finish("already_listed")
                shouldRetryCatalogDraft(e.statusCode, e.errorCode) || e.statusCode == 401 -> retry()
                e.statusCode == 429 -> finish("quota")
                e.statusCode == 400 -> finish("invalid")
                else -> finish("failed")
            }
        } catch (_: IOException) { retry() }
        catch (e: kotlinx.coroutines.CancellationException) { audit("uncertain"); throw e }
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

internal fun myFoodCatalogStatus(state: String): String = when (state) {
    "pending" -> "Catalog submission pending"
    "submitted" -> "Submitted for review"
    "already_listed" -> "Already in the catalog"
    "not_shared" -> "Not shared — check account and sharing settings"
    "quota" -> "Daily sharing limit reached — try again another day"
    "invalid" -> "Catalog rejected the product details — check the label"
    "expired" -> "Catalog submission expired — review and retry"
    else -> "Couldn't share — review and retry"
}

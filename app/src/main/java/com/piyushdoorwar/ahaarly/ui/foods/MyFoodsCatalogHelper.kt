package com.piyushdoorwar.ahaarly.ui.foods

import com.piyushdoorwar.ahaarly.AppContainer
import com.piyushdoorwar.ahaarly.core.barcode.CaptureQuestions
import com.piyushdoorwar.ahaarly.core.barcode.CatalogCapturePolicy
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDraftSubmission
import com.piyushdoorwar.ahaarly.core.barcode.LabelBarcodeMatch
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient
import com.piyushdoorwar.ahaarly.data.db.DayLabelRouting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json

internal sealed interface SeedSubmitResult {
    data class Complete(val alreadyListed: Boolean, val markNoticeSeen: Boolean) : SeedSubmitResult
    data class Failed(val message: String) : SeedSubmitResult
}

/** APP-7: catalog submission eligibility review and direct seeding workflow extracted from MyFoodsViewModel. */
internal class MyFoodsCatalogHelper(private val container: AppContainer) {

    suspend fun reviewSubmission(snapshot: FoodSession, food: MyFood): CatalogDraftReview? {
        // A recheck can combine saved values and label gaps. It is a local review, not new label evidence.
        if (snapshot.recheckCapture || !food.sameProductValues(snapshot.food) ||
            food.equivalent_amount != snapshot.food.equivalent_amount || food.equivalent_unit != snapshot.food.equivalent_unit
        ) {
            return if (snapshot.seeding) CatalogDraftReview.Blocked("Use the verified label reference portion before submitting.", retake = false) else null
        }
        // Local OCR is not yet eligible for catalog submission; LR-10 calibration is pending.
        if (CaptureQuestions.hasManualNutrition(snapshot.userFacts)) {
            return if (snapshot.seeding) CatalogDraftReview.Blocked("Typed nutrition needs verified label values before seeding.", retake = false) else null
        }
        // PK-17a: local OCR reads share automatically; seeding stays Claude-read until LR-10 calibration.
        if (snapshot.labelReader == "ocr_rules" && snapshot.seeding) {
            return CatalogDraftReview.Blocked("OCR capture is not yet enabled for seeding.")
        }
        val barcode = snapshot.catalogBarcode
        if (snapshot.seeding && !CatalogCapturePolicy.seedReady(food, barcode, snapshot.labelReader, snapshot.userFacts)) {
            return CatalogDraftReview.Blocked("Complete the product details and read the nutrition from its label before submitting.", retake = false)
        }
        val photo = snapshot.catalogLabelPhoto?.takeIf { snapshot.catalogLabelReady }?.let(container.photos::draftPhoto)
        val version = container.versionName
        if (barcode == null || photo == null || version == null) {
            return if (snapshot.seeding) CatalogDraftReview.Blocked("Photograph the back of the pack before submitting.") else null
        }
        return try {
            val evidence = container.photos.readLabel(photo)
            val identityIssue = DayLabelRouting.captureIdentityIssue(barcode, listOf(evidence))
            val match = LabelBarcodeMatch.check(barcode, evidence.barcodes)
            val settings = container.settings.values.first()
            when {
                identityIssue != null -> CatalogDraftReview.Blocked(identityIssue.reason)
                match == LabelBarcodeMatch.MISMATCH -> CatalogDraftReview.Blocked(
                    "The label photo shows a different barcode. Retake the photo or scan the pack again before sharing.",
                )
                !settings.shareCatalogProducts || settings.account == null -> {
                    if (snapshot.seeding) CatalogDraftReview.Blocked(
                        "Sign in and turn on Share new products with Ahaarly in Settings to submit.", retake = false,
                    ) else null
                }
                else -> CatalogDraftSubmission.automaticLabel(
                    food, barcode, match, version,
                    snapshot.labelReader, if (snapshot.seeding) "seeding" else "my_foods",
                )?.let {
                    CatalogDraftReview.Ready(it, firstShare = !settings.catalogSharingNoticeSeen)
                } ?: CatalogDraftReview.Blocked(
                    "Check the label values and enter a weight or volume to share this product.", retake = false,
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            CatalogDraftReview.Blocked("The label photo couldn't be checked. Retake the photo to share it.")
        }
    }

    suspend fun submitSeed(draft: CatalogDraftSubmission): SeedSubmitResult = try {
        val settings = container.settings.values.first()
        val token = container.sessions.useSaved()
        if (!settings.shareCatalogProducts || token == null) {
            SeedSubmitResult.Failed("Sign in and enable product sharing before submitting.")
        } else {
            // SC-17 / PK-16: another contributor may have added this product since the original scan.
            // A timeout or an unrelated 404 is not evidence that the product is absent.
            var alreadyListed = false
            try {
                container.authClient.lookupBarcode(draft.barcode, token)
                alreadyListed = true
            } catch (error: BackendAuthClient.AuthHttpException) {
                if (!CatalogCapturePolicy.confirmedMiss(error.statusCode, error.errorCode)) throw error
            }
            if (alreadyListed) {
                SeedSubmitResult.Complete(alreadyListed = true, markNoticeSeen = false)
            } else {
                val audit = container.telemetry.startWriteAttemptAudit("catalog_delivery")
                try {
                    container.authClient.submitCatalogDraft(Json.encodeToString(draft), token, seeding = true)
                    audit("acknowledged")
                } catch (e: BackendAuthClient.AuthHttpException) {
                    audit(
                        when {
                            e.statusCode == 409 && e.errorCode == "catalog_product_exists" -> "already_listed"
                            e.statusCode in 400..499 && e.statusCode !in setOf(408, 429) -> "blocked"
                            else -> "uncertain"
                        },
                    )
                    throw e
                } catch (e: Exception) {
                    audit("uncertain")
                    throw e
                }
                SeedSubmitResult.Complete(alreadyListed = false, markNoticeSeen = !settings.catalogSharingNoticeSeen)
            }
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: BackendAuthClient.AuthHttpException) {
        if (error.statusCode == 409 && error.errorCode == "catalog_product_exists") {
            SeedSubmitResult.Complete(alreadyListed = true, markNoticeSeen = false)
        } else {
            val msg = when {
                error.errorCode == "catalog_seeding_forbidden" -> "This account no longer has seeding access."
                error.statusCode == 429 -> error.retryMessage()
                error.statusCode == 400 -> "Check the product details and try submitting again."
                else -> "Couldn't submit the draft. Your review is still available to retry."
            }
            SeedSubmitResult.Failed(msg)
        }
    } catch (_: Exception) {
        SeedSubmitResult.Failed("Couldn't submit the draft. Your review is still available to retry.")
    }
}

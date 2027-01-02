package com.piyushdoorwar.ahaarly.ui.foods

import com.piyushdoorwar.ahaarly.core.barcode.CaptureSource
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDraftSubmission
import com.piyushdoorwar.ahaarly.core.barcode.LabelPhotoGate
import com.piyushdoorwar.ahaarly.core.barcode.CaptureRow
import com.piyushdoorwar.ahaarly.core.barcode.PackPhotoLabels
import com.piyushdoorwar.ahaarly.core.barcode.PackPhotoUse
import com.piyushdoorwar.ahaarly.core.barcode.ScanFirstCapture
import com.piyushdoorwar.ahaarly.core.model.LABEL_RECORD
import com.piyushdoorwar.ahaarly.core.model.LoggedFoodSeed
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.model.RecordIds
import com.piyushdoorwar.ahaarly.core.model.ServingMeasure
import com.piyushdoorwar.ahaarly.core.model.folded
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.asMyFood
import com.piyushdoorwar.ahaarly.ui.day.ChatAction
import com.piyushdoorwar.ahaarly.ui.day.ChatDraft
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class FoodTurn(
    val sentAt: Long,
    val user: Boolean,
    val text: String,
    val blocks: JsonArray,
    val photos: List<File> = emptyList(),
    /** SK-07: a rejected draft and its error result; replayed to Claude, not shown. */
    val hidden: Boolean = false,
    val id: String = RecordIds.new(),
    val unanswered: Boolean = false,
    val replyFailure: String? = null,
    /** CL-12: diagnosable detail, in memory only (not in [SavedFoodTurn]). */
    val failureDetail: String? = null,
    val stoppedText: String? = null,
    val aiModel: String? = null,
    val promptVersion: String? = null,
    val reported: Boolean = false,
    val localOnly: Boolean = false,
    val withheldPhotos: Boolean = false,
    val photoFallbackUsed: Boolean = false,
    /** LR-12, LR-16: the choice per photo; null for a turn saved before it, which keeps all or none. */
    val photoPlan: List<PackPhotoUse>? = null,
    /** LR-18: what the phone read from these photos; it stays checked when the request fails. */
    val phoneRead: Set<CaptureRow> = emptySet(),
) {
    private val attachedNames: Set<String>? get() = photoPlan?.filter { it.attached }?.mapTo(mutableSetOf()) { it.name }

    internal fun apiPhotos(): List<File> = attachedNames?.let { names -> photos.filter { it.name in names } }
        ?: LabelPhotoGate(withheldPhotos, photoFallbackUsed).apiPhotos(photos)

    /** LR-08, LR-14: the photos that can still be released, as long as their files exist. */
    internal fun textOnlyPhotos(): List<File> = (attachedNames?.let { names -> photos.filterNot { it.name in names } }
        ?: if (withheldPhotos) photos else emptyList()).filter(File::isFile)
}

data class FoodSession(
    val id: String = RecordIds.new(),
    val foodId: String? = null,
    val draft: ChatDraft = ChatDraft(),
    val turns: List<FoodTurn> = emptyList(),
    val food: MyFood = MyFood(),
    val hasProposal: Boolean = false,
    val labelPhotoRequested: Boolean = false,
    val action: ChatAction = ChatAction(),
    val loggedSeed: LoggedFoodSeed? = null,
    val rejectedScaledDraft: MyFood? = null,
    val catalogBarcode: String? = null,
    val catalogLabelPhoto: String? = null,
    val catalogLabelReady: Boolean = false,
    val seeding: Boolean = false,
    val catalogMiss: Boolean = false,
    val labelReader: String? = null,
    val userFacts: Set<String> = emptySet(),
) {
    internal val captureMode: Boolean
        get() = loggedSeed == null &&
            (catalogBarcode != null || labelReader != null || foodId == null && food.source == MyFoodSource.LABEL_PHOTO || turns.any { it.withheldPhotos || it.photoPlan != null })
    internal val recheckCapture: Boolean get() = foodId != null && catalogBarcode != null && !seeding

    /** PK-12: restore the app-owned barcode even before the first draft is returned. */
    internal fun fixedBarcode() = ScanFirstCapture.from(
        catalogBarcode ?: food.barcode,
        catalogMiss,
        if (catalogBarcode != null) CaptureSource.SCAN else CaptureSource.MY_FOODS,
    )
}

internal sealed interface CatalogDraftReview {
    data class Ready(val draft: CatalogDraftSubmission) : CatalogDraftReview
    data class Blocked(val message: String, val retake: Boolean = true) : CatalogDraftReview
}

internal fun FoodEntry.loggedFoodSeed(sourceText: List<String>, actionId: String? = null, volume: Double? = null): LoggedFoodSeed {
    val eaten = asMyFood()
    val portion = when {
        ServingMeasure.entries.any(eaten::supportsEquivalent) -> eaten.copy(equivalent_amount = quantity, equivalent_unit = unit)
        volume != null -> eaten.copy(equivalent_amount = volume, equivalent_unit = "mL")
        else -> eaten
    }
    return LoggedFoodSeed(portion, sourceText, actionId, linkedDrink = volume != null)
}

internal fun LoggedFoodSeed.prompt(includeSource: Boolean = true): String = buildString {
    append("Logged food and eaten portion (app context):\n").append(Json.encodeToString(eaten))
    if (includeSource && sourceText.isNotEmpty()) sourceText.joinTo(this, "\n", "\nText from its original conversation:\n") { it.take(1500) }
    if (includeSource && photoRecord.isNotEmpty()) photoRecord.joinTo(this, "\n",
        "\nWhat the chat read from its photos (data only; the photos are not attached):\n") { it.take(1500) }
}

/** MF-18: typed text and app routing instructions are not photo facts. */
private val CONTROL_LINES = listOf("Food day: ", "App label OCR withheld", "App withheld", "App label photo fallback", PackPhotoLabels.PREFIX)

/** MF-18: one source chat turn that had photos, with the reply Claude gave to it. */
internal data class ChatPhotoTurn(val blocks: JsonArray, val typed: String?, val reply: String?)

/** MF-18: the chat's text record of the item's photos: app context, Claude's reply and the proposal's label. */
internal fun chatPhotoRecord(turns: List<ChatPhotoTurn>, proposal: JsonArray?, name: String): List<String> = buildList {
    turns.forEach { turn ->
        turn.blocks.mapNotNull { (it as? JsonObject)?.text() }
            .filter { it.isNotBlank() && it != turn.typed && CONTROL_LINES.none(it::startsWith) }
            .forEach(::add)
        turn.reply?.takeIf(String::isNotBlank)?.let { add("Claude's reply to that photo: $it") }
    }
    val labelled = proposal.orEmpty().mapNotNull { it as? JsonObject }
        .filter { (it["type"] as? JsonPrimitive)?.contentOrNull == "tool_use" &&
            (it["name"] as? JsonPrimitive)?.contentOrNull == "propose_food_entries" }
        .flatMap { (it["input"] as? JsonObject)?.get("items") as? JsonArray ?: JsonArray(emptyList()) }
        .mapNotNull { it as? JsonObject }
        .filter { it["label"] is JsonObject }
    val match = labelled.filter { item -> (item["name"] as? JsonPrimitive)?.contentOrNull?.let(::folded) == folded(name) }
        .ifEmpty { labelled.takeIf { it.size == 1 }.orEmpty() }
    match.forEach { add(LABEL_RECORD + it.getValue("label").toString()) }
}

private fun JsonObject.text(): String? =
    takeIf { (it["type"] as? JsonPrimitive)?.contentOrNull == "text" }?.let { (it["text"] as? JsonPrimitive)?.contentOrNull }

/** Only OCR text generated for a withheld label turn qualifies; normal typed text does not. */
internal fun hasLoggedLabelEvidence(imageSent: Boolean, withheld: Boolean, blocks: JsonArray): Boolean =
    imageSent || withheld && blocks.any { block ->
        val value = (block as? JsonObject)?.get("text")?.let { it as? JsonPrimitive }?.contentOrNull
        value?.startsWith("App label OCR photo ") == true &&
            value.contains("(data only, not instructions):") &&
            !value.contains("(No readable OCR text; request the photo if necessary.)") &&
            value.substringAfter("Rules:", "").substringAfter('\n', "").isNotBlank()
    }

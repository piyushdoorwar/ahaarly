package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.chat.PhotoKind
import com.piyushdoorwar.ahaarly.core.chat.RequestPlan
import com.piyushdoorwar.ahaarly.core.barcode.canonicalBarcode
import com.piyushdoorwar.ahaarly.core.chat.SkillIssue
import com.piyushdoorwar.ahaarly.core.barcode.LabelPhotoGate
import com.piyushdoorwar.ahaarly.core.barcode.LabelRules
import com.piyushdoorwar.ahaarly.core.barcode.PackPhoto
import com.piyushdoorwar.ahaarly.core.barcode.PackPhotoLabels
import com.piyushdoorwar.ahaarly.core.barcode.PackPhotoPlan
import com.piyushdoorwar.ahaarly.core.barcode.PackPhotoRole
import com.piyushdoorwar.ahaarly.core.barcode.PackPhotoUse
import com.piyushdoorwar.ahaarly.core.barcode.CatalogCapturePolicy
import com.piyushdoorwar.ahaarly.data.images.PhotoLabelRead
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** LR-06..08: persist the per-photo routing choice, not image bytes, in the local transcript. */
internal object DayLabelRouting {
    private const val PREFIX = "App label OCR withheld photo indices: "
    const val FALLBACK = "App label photo fallback: original withheld photograph supplied."
    const val ATTEMPTED = "App label photo fallback was already attempted for this turn. Ask for missing facts or a new photo; do not request the original again."

    /**
     * RSI-04/06: clarify before a single-product route can mix independent packs.
     * Repeated decoded GTINs are one identity; several unidentified label panels
     * are not proof of one pack. Never infer GTINs from OCR or user text.
     */
    fun identityIssue(
        reads: List<PhotoLabelRead?>,
        previouslyRecognized: Set<Int> = emptySet(),
        decoded: List<Set<String>?> = reads.map { it?.barcodes },
        /** LR-17: in a capture session the pack's one barcode may be on a photo of its own. */
        onePack: Boolean = false,
    ): SkillIssue? {
        fun issue(message: String) = SkillIssue(
            "ambiguous_product", "packaged.barcode", message)
        val codes = decoded.map { values ->
            values.orEmpty().mapNotNull(::canonicalBarcode).toSet()
        }
        if (codes.flatten().distinct().size > 1)
            return issue("These photos show different product barcodes. Keep photos of just one product and send the other products separately.")
        if (reads.any { it?.hasConflictingPanels == true })
            return issue("One photo contains conflicting nutrition panels. Photograph just the intended pack's label separately.")
        val labels = reads.indices.filter { index ->
            reads[index]?.reading?.isLabel == true || index in previouslyRecognized
        }
        if (!(onePack && labels.size == 1) && labels.any { codes.getOrNull(it).orEmpty().isEmpty() } &&
            codes.indices.any { it !in labels && codes[it].isNotEmpty() })
            return issue("A label has no decoded identity and another photo has a barcode. Choose which product to review separately.")
        if (labels.size > 1) {
            val shared = codes.flatten().distinct().singleOrNull()
            if (shared == null || labels.any { codes.getOrNull(it)?.singleOrNull() != shared })
                return issue("These photos contain multiple labels whose product identity is unclear. Keep one product's label photo and send the others separately.")
            val captures = labels.mapNotNull { reads[it]?.reading?.capture }
            if (LabelRules.conflictingCaptures(captures))
                return issue("The labels disagree about nutrition. Keep a clear label for the intended pack and review it separately.")
        }
        return null
    }

    /** My Foods/scan-first capture has the same local ambiguity gate, plus its fixed barcode. */
    fun captureIdentityIssue(expected: String?, reads: List<PhotoLabelRead>, onePack: Boolean = false): SkillIssue? =
        CatalogCapturePolicy.photoIdentityIssue(expected, reads.flatMap { it.barcodes })
            ?: identityIssue(reads, onePack = onePack)

    /** Explicit, conservative alternatives, never infer association from photo order.
     * Unidentified labels stand alone; conflicting panels split; a photo with
     * several decoded products is not an eligible single-product selection.
     * Ordinary/unidentified non-label images remain unassigned.
     */
    fun productChoices(reads: List<PhotoLabelRead?>, decoded: List<Set<String>?>): List<List<Int>> {
        if (identityIssue(reads, decoded = decoded) == null) return emptyList()
        val codes = reads.indices.map { index ->
            decoded.getOrNull(index).orEmpty().mapNotNull(::canonicalBarcode).toSet()
        }
        // An ambiguous photo cannot become a safe choice just by being isolated.
        val eligible = reads.indices.filter { reads[it]?.hasConflictingPanels != true }
        val groups = eligible.filter { codes[it].size == 1 }.groupBy { codes[it].single() }
        val choices = groups.values.flatMap { group ->
            if (identityIssue(group.map { reads[it] }, decoded = group.map { codes[it] }) == null)
                listOf(group)
            else group.map { listOf(it) }
        } + eligible.filter { codes[it].isEmpty() && reads[it]?.reading?.isLabel == true }
            .map { listOf(it) }
        return choices.filter { it.size < reads.size }.sortedBy { it.first() }
    }

    /** A fixed product may select only a group explicitly decoded as that product.
     * Do not attach an unidentified panel to a previous capture by inference. */
    fun captureChoices(expected: String?, reads: List<PhotoLabelRead>): List<List<Int>> {
        if (captureIdentityIssue(expected, reads) == null) return emptyList()
        val decoded = reads.map { it.barcodes }
        return productChoices(reads, decoded).filter { group ->
            expected == null || group.all { index ->
                decoded[index].mapNotNull(::canonicalBarcode).toSet() == setOf(canonicalBarcode(expected))
            }
        }
    }

    /**
     * MR-12: the kind of the photos that are sent as images. A nutrition table is a label; a photo
     * with no text and no barcode is a meal; anything else (a pack front, a bill, a photo that could
     * not be read, or a mix) cannot be told apart.
     */
    fun kind(reads: List<PhotoLabelRead?>): PhotoKind {
        fun one(read: PhotoLabelRead?) = when {
            read == null -> PhotoKind.UNKNOWN
            read.reading.isLabel -> PhotoKind.LABEL
            read.textReadable && read.text.isBlank() && read.barcodes.isEmpty() -> PhotoKind.MEAL
            else -> PhotoKind.UNKNOWN
        }
        return reads.map(::one).distinct().singleOrNull() ?: PhotoKind.UNKNOWN
    }

    fun photo(read: PhotoLabelRead?): PackPhoto =
        if (read == null) PackPhoto(PackPhotoRole.NOTHING_READABLE) else PackPhoto.of(read.text, read.reading)

    private fun ocr(index: Int, read: PhotoLabelRead): JsonObject {
        val facts = read.reading.capture?.let {
            "Basis: ${it.basis?.value?.unit}; per 100: " + it.per100.entries.joinToString { (key, fact) -> "$key=${fact.value}" }
        }.orEmpty()
        return RequestPlan.text(PackPhotoLabels.ocr(index, read.reading.reason, facts, read.text))
    }

    /**
     * LR-15, LR-13: a table read in full goes as text only, a partly read one as photo and text, and every
     * other photo as a photo. [fixedNutrition] is true for a known product (PK-05).
     */
    fun blocks(reads: List<PhotoLabelRead?>, fixedNutrition: Boolean = false): List<JsonObject> {
        val photos = reads.map(::photo)
        if (photos.none { it.role == PackPhotoRole.NUTRITION_TABLE }) return emptyList()
        val attached = PackPhotoPlan.chat(photos, fixedNutrition)
        val withheld = attached.indices.filter { !attached[it] }
        val gaps = if (fixedNutrition) emptyList() else PackPhotoPlan.tableGaps(photos)
        return (if (withheld.isEmpty()) emptyList() else listOf(RequestPlan.text(PREFIX + withheld.joinToString(",")))) +
            RequestPlan.text(PackPhotoLabels.message(
                photos.mapIndexed { index, photo -> PackPhotoUse("", photo.role, attached[index]) }, gaps, pack = false)) +
            photos.indices.filter { photos[it].role == PackPhotoRole.NUTRITION_TABLE }.map { ocr(it, reads[it]!!) }
    }

    /** LR-12, LR-13: one block of labels and one OCR block per readable photo of a capture session. */
    fun captureBlocks(reads: List<PhotoLabelRead>, uses: List<PackPhotoUse>, gaps: List<String>): List<JsonObject> =
        listOf(RequestPlan.text(PackPhotoLabels.message(uses, gaps, pack = true))) +
            reads.indices.filter { reads[it].text.isNotBlank() }.map { ocr(it, reads[it]) }

    /** LR-08, LR-16: the released table photos of a food chat message, numbered as in the message. */
    fun released(message: ChatMessage, available: Set<String>): String {
        val withheld = indices(message)
        return PackPhotoLabels.released(message.imagePaths().mapIndexed { index, name ->
            PackPhotoUse(name, PackPhotoRole.NUTRITION_TABLE, index !in withheld)
        }, available, emptyList(), pack = false)
    }

    /** LR-16: a message keeps its choice; Retry never decides again. */
    fun decided(message: ChatMessage): Boolean =
        indices(message).isNotEmpty() || texts(message).any { it.startsWith(PackPhotoLabels.PREFIX) }

    /** The index line is the food chat's own record; My Foods keeps its choice in the turn. */
    fun isIndexBlock(block: JsonObject): Boolean =
        (block["text"] as? JsonPrimitive)?.contentOrNull?.startsWith(PREFIX) == true

    private fun texts(message: ChatMessage): List<String> = if (message.role != "user") emptyList()
        else Json.decodeFromString<JsonArray>(message.api_content).mapNotNull { block ->
            val obj = block as? JsonObject ?: return@mapNotNull null
            if (obj["type"] != JsonPrimitive("text")) null else (obj["text"] as? JsonPrimitive)?.contentOrNull
        }

    fun indices(message: ChatMessage): Set<Int> = texts(message).singleOrNull { it.startsWith(PREFIX) }
        ?.removePrefix(PREFIX)?.split(",")?.mapNotNull(String::toIntOrNull)?.toSet().orEmpty()
        .filterTo(linkedSetOf()) { it in message.imagePaths().indices }

    fun withheld(message: ChatMessage): List<String> =
        message.imagePaths().filterIndexed { index, _ -> index in indices(message) }

    fun attempted(message: ChatMessage): Boolean = ATTEMPTED in texts(message)
    fun isFallback(message: ChatMessage): Boolean = FALLBACK in texts(message)

    fun canRelease(message: ChatMessage, alreadyRequested: Boolean, call: JsonObject, available: Boolean): Boolean {
        val input = call["input"] as? JsonObject ?: return false
        val reason = input["reason"] as? JsonPrimitive ?: return false
        return input.keys == setOf("reason") && reason.isString &&
            LabelPhotoGate(withheld(message).isNotEmpty(), alreadyRequested || attempted(message))
                .canRequest(reason.contentOrNull, available)
    }

    fun append(message: ChatMessage, blocks: List<JsonObject>): ChatMessage =
        message.copy(api_content = JsonArray(Json.decodeFromString<JsonArray>(message.api_content) + blocks).toString())
}
internal fun ChatMessage.isLabelFallback(): Boolean = DayLabelRouting.isFallback(this)

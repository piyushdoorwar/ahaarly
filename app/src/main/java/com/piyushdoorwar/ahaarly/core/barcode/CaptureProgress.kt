package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.MyFood
import kotlinx.serialization.Serializable

/** PK-14, LR-18: the rows of the capture checklist, in the order they are shown. */
@Serializable
enum class CaptureRow(val label: String) {
    NUTRITION("Nutrition table"), NAME("Product name"), BRAND("Brand"), PACK_SIZE("Pack size"), BARCODE("Barcode (optional)")
}

enum class CaptureRowState(val spoken: String) { FOUND("found"), LOOKING("looking"), MISSING("missing") }

/** LR-18: the work on one message. [phone] is what the phone read so far; [phoneDone] once its last photo is read. */
data class CaptureWork(val phone: Set<CaptureRow> = emptySet(), val phoneDone: Boolean = false)

/** LR-18: a pure view of what the app has. No timer and no text still arriving can fill a row. */
internal object CaptureProgress {
    fun held(food: MyFood): Set<CaptureRow> {
        val missing = CaptureQuestions.gaps(food).map { it.key }
        return buildSet {
            if (!PackPhotoPlan.nutritionGap(missing)) add(CaptureRow.NUTRITION)
            if ("name" !in missing) add(CaptureRow.NAME)
            if ("brand" !in missing) add(CaptureRow.BRAND)
            if ("pack_size" !in missing) add(CaptureRow.PACK_SIZE)
            if ("barcode" !in missing) add(CaptureRow.BARCODE)
        }
    }

    /** What the photos read so far gave: one decoded barcode and a table LR-04 accepts. */
    fun phone(barcodes: Collection<String>, accepted: Collection<ProductCapture>): Set<CaptureRow> = buildSet {
        if (barcodes.mapNotNull(::canonicalBarcode).distinct().size == 1) add(CaptureRow.BARCODE)
        if (accepted.isNotEmpty() && !LabelRules.conflictingCaptures(accepted.toList())) {
            add(CaptureRow.NUTRITION)
            if (accepted.any { it.packSize != null }) add(CaptureRow.PACK_SIZE)
        }
    }

    /**
     * [work] is null once the message is finished. [failedPhone] is what the phone read for a message that
     * is still unanswered; a finished message shows only what the draft holds.
     */
    fun rows(food: MyFood, work: CaptureWork?, failedPhone: Set<CaptureRow> = emptySet()): Map<CaptureRow, CaptureRowState> {
        val found = held(food) + (work?.phone ?: failedPhone)
        return CaptureRow.entries.associateWith { row ->
            when {
                row in found -> CaptureRowState.FOUND
                work == null || row == CaptureRow.BARCODE && work.phoneDone -> CaptureRowState.MISSING
                else -> CaptureRowState.LOOKING
            }
        }
    }

    fun asksQuestion(work: CaptureWork?): Boolean = work == null

    /** Rows to check next, in row order. */
    fun newlyFound(shown: Set<CaptureRow>, rows: Map<CaptureRow, CaptureRowState>): List<CaptureRow> =
        CaptureRow.entries.filter { rows[it] == CaptureRowState.FOUND && it !in shown }

    fun announcement(found: List<CaptureRow>): String? = found.takeIf { it.isNotEmpty() }
        ?.joinToString(", ", "Found: ") { it.label.substringBefore(" (").lowercase() }
}

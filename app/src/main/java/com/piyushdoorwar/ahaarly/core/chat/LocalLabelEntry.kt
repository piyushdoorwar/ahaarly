package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.barcode.LabelReading
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.barcode.canonicalBarcode
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog

/** LR-05: a narrow explicit local logging grammar, never a guessed product or eaten amount. */
internal object LocalLabelEntry {
    private val request = Regex("""^(?:log|i ate|i drank)\s+([0-9]+(?:\.[0-9]+)?)\s*(g|ml)\s+of\s+([\p{L}\p{N}][\p{L}\p{N} .'-]{0,79})$""", RegexOption.IGNORE_CASE)
    private val ambiguous = Regex("""\b(and|or|with|plus|without|instead|yesterday|tomorrow|today|at|for|breakfast|lunch|dinner)\b""", RegexOption.IGNORE_CASE)

    private val amountOnly = Regex("""^(?:log|i ate|i drank)\s+([0-9]+(?:\.[0-9]+)?)\s*(g|ml)$""", RegexOption.IGNORE_CASE)
    private fun simple(text: String) = text.trim().lowercase(java.util.Locale.ROOT) in
        setOf("", "log", "log this", "log food", "log this food")

    /** LR-05: the catalog supplies identity only; the accepted photo supplies nutrition. */
    data class Editor(val name: String, val amount: String, val unit: String, val catalogNamed: Boolean)

    fun editor(text: String, label: LabelReading, barcodes: Set<String>, catalog: MyFood?): Editor? {
        val unit = label.capture?.basis?.value?.unit ?: return null
        if (barcodes.size > 1) return null
        val supplied = amountOnly.matchEntire(text.trim())
        if (!simple(text) && supplied == null) return null
        if (supplied != null && !supplied.groupValues[2].equals(unit, true)) return null
        val code = barcodes.singleOrNull()?.takeIf { canonicalBarcode(it) == it }
        val name = catalog?.takeIf { code != null && it.barcode == code && it.issues().isEmpty() }
            ?.name.orEmpty()
        return Editor(name, supplied?.groupValues?.get(1).orEmpty(), unit, name.isNotBlank())
    }

    enum class ReviewIssue(val message: String) {
        NAME_REQUIRED("Enter the product name."),
        NAME_INVALID("Use a product name of at most 120 characters without control characters."),
        AMOUNT_INVALID("Enter a positive consumed amount."),
        LABEL_UNAVAILABLE("Label nutrition is unavailable. Cancel and check the label photo."),
        NUTRITION_RANGE("Nutrition exceeds supported limits. Check the consumed amount."),
    }

    data class ReviewValidation(val read: QuickRead? = null, val issue: ReviewIssue? = null)

    /** LK-27 / LR-05: one authoritative validation for feedback and actual review. */
    fun validateReview(name: String, amount: String, label: LabelReading): ReviewValidation {
        fun blocked(issue: ReviewIssue) = ReviewValidation(issue = issue)
        val capture = label.capture ?: return blocked(ReviewIssue.LABEL_UNAVAILABLE)
        val unit = capture.basis?.value?.unit ?: return blocked(ReviewIssue.LABEL_UNAVAILABLE)
        val clean = name.trim()
        if (clean.isEmpty()) return blocked(ReviewIssue.NAME_REQUIRED)
        if (clean.length > 120 || clean.any { it.isISOControl() }) return blocked(ReviewIssue.NAME_INVALID)
        val quantity = com.piyushdoorwar.ahaarly.core.format.NumberText.read(amount)
            ?.takeIf(com.piyushdoorwar.ahaarly.core.text.TextLimit::validFoodAmount) ?: return blocked(ReviewIssue.AMOUNT_INVALID)
        val values = capture.per100.mapValues { (_, fact) -> fact.value * (quantity / 100.0) }
        if (NutrientCatalog.required.any { it.key !in values }) return blocked(ReviewIssue.LABEL_UNAVAILABLE)
        if (values.any { (key, value) -> NutrientCatalog[key]?.let { value.isFinite() && value in 0.0..it.max } != true })
            return blocked(ReviewIssue.NUTRITION_RANGE)
        return ReviewValidation(read = QuickRead(listOf(QuickItem.Food(clean, quantity, unit, MealType.UNKNOWN, values)), true))
    }

    /** Structured fields are not interpreted as chat instructions. No inferred consumed portion. */
    fun review(name: String, amount: String, label: LabelReading): QuickRead? =
        validateReview(name, amount, label).read

    /** Keep the draft/photo, ask for the two facts the local parser cannot infer. */
    fun hint(text: String, label: LabelReading, hasKey: Boolean): String? {
        val dimension = label.capture?.basis?.value?.unit ?: return null
        val simpleRequest = simple(text)
        if (hasKey && !simpleRequest) return null
        return "Read from label. Enter the product name and the amount you consumed, e.g. Log 25 $dimension of product name. Your photo is still attached."
    }

    fun read(text: String, label: LabelReading): QuickRead? {
        val capture = label.capture ?: return null
        val match = request.matchEntire(text.trim()) ?: return null
        val (raw, unit, rawName) = match.destructured
        val name = rawName.trim()
        if (ambiguous.containsMatchIn(name)) return null
        val amount = raw.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 } ?: return null
        if (capture.basis?.value?.unit != unit.lowercase(java.util.Locale.ROOT)) return null
        val values = capture.per100.mapValues { (_, fact) -> fact.value * (amount / 100.0) }
        if (NutrientCatalog.required.any { it.key !in values } ||
            values.any { (key, value) -> NutrientCatalog[key]?.let { value.isFinite() && value in 0.0..it.max } != true }) return null
        return QuickRead(listOf(QuickItem.Food(name, amount, unit.lowercase(java.util.Locale.ROOT),
            MealType.UNKNOWN, values)), true)
    }
}

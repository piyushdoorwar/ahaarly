package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.folded
import kotlin.math.abs
import com.piyushdoorwar.ahaarly.core.chat.SkillIssue
import com.piyushdoorwar.ahaarly.core.chat.SkillRejected

/** PK-16: rechecks keep the original linked food; seeding never has a local save target. */
internal object CatalogCapturePolicy {
    fun initialFood(saved: FoodReference?, seed: MyFood?, labelPhoto: Boolean, seeding: Boolean): MyFood {
        require(!seeding || saved == null) { "Seeding cannot update a saved food" }
        val code = seed?.barcode?.let(::canonicalBarcode)
        if (seeding) require(code != null) { "Seeding requires a valid scanned barcode" }
        if (labelPhoto && saved != null && code != null && saved.food.barcode == code) return saved.food
        return seed ?: saved?.food ?: MyFood()
    }

    // LR-10: until rule accuracy has been calibrated, seed drafts must use the Claude label path.
    fun localRulesOnlyAllowed(seeding: Boolean): Boolean = !seeding

    /** PK-02/16: a recheck of a saved pack can fill gaps but cannot overwrite known values. */
    fun preserveSaved(old: MyFood, candidate: MyFood): MyFood {
        fun keep(previous: String?, next: String?, field: String): String? {
            if (previous.isNullOrBlank()) return next
            require(next.isNullOrBlank() || folded(previous) == folded(next) ||
                field == "pack_size" && parsePackMeasure(previous)?.let { it == parsePackMeasure(next) } == true) {
                "$field: differs from the saved product; review the saved values"
            }
            return previous
        }
        require(old.barcode == null || candidate.barcode == null || old.barcode == candidate.barcode) {
            "Barcode differs from the saved product"
        }
        val values = candidate.nutrients.toMutableMap()
        if (old.nutrients.isNotEmpty()) {
            val basis = CaptureQuestions.basis(old)
            val portion = if (basis != null) 100.0 else requireNotNull(old.portion) { "Saved reference portion is missing" }
            val unit = basis ?: requireNotNull(old.unit) { "Saved reference unit is missing" }
            val ratio = requireNotNull(candidate.portionRatio(portion, unit, allowNamedServing = false)) {
                "Reference portion differs from the saved product"
            }
            val known = if (basis != null) requireNotNull(old.scale(100.0, basis)) else old.nutrients
            known.forEach { (key, amount) ->
                val proposed = values[key]
                require(proposed == null || abs(proposed * ratio - amount) <= 1e-6) {
                    "$key: differs from the saved product; review the saved values"
                }
                values[key] = amount / ratio
            }
        }
        return candidate.copy(name = keep(old.name, candidate.name, "name"),
            brand = keep(old.brand, candidate.brand, "brand"),
            size = keep(old.size, candidate.size, "pack_size"),
            barcode = old.barcode ?: candidate.barcode,
            aliases = (old.aliases + candidate.aliases).distinct(), nutrients = values,
            source = if (old.nutrients.isEmpty()) candidate.source else old.source,
            sourceUrl = if (old.nutrients.isEmpty()) candidate.sourceUrl else old.sourceUrl,
            // AW-19: a gap is filled; a saved list is kept.
            ingredients = old.ingredients ?: candidate.ingredients)
    }

    /** RSI-06: reject ambiguous photo identity before either local rules or Claude can merge packs. */
    fun photoIdentityIssue(expected: String?, decoded: List<String>): SkillIssue? {
        val codes = decoded.mapNotNull(::canonicalBarcode).distinct()
        if (expected != null && codes.any { it != canonicalBarcode(expected) })
            return SkillIssue("ambiguous_target", "packaged.barcode",
                "The photo shows a different barcode. Photograph the same pack or scan again.")
        if (codes.size > 1)
            return SkillIssue("ambiguous_target", "packaged.barcode",
                "The photos show more than one product barcode. Photograph one pack at a time or scan the intended pack.")
        return null
    }

    /**
     * RSI-04/06: a missing-field follow-up is not permission to change captured facts.
     * Use the existing recheck merger before ordinary editor validation so omissions
     * are filled, while a conflict becomes a typed correction rather than a mutation.
     * The user can explicitly correct product facts in the existing manual editor.
     */
    fun preserveCaptureFollowUp(old: MyFood, candidate: MyFood, hasLabelEvidence: Boolean = false): MyFood {
        // Do not let an estimate or an unsupported claim inherit prior label provenance.
        // Typed missing nutrients use the existing local CaptureQuestions answer path.
        val addedNutrients = candidate.nutrients.keys - old.nutrients.keys
        if (addedNutrients.isNotEmpty() &&
            (!hasLabelEvidence || candidate.source != MyFoodSource.LABEL_PHOTO)) {
            throw SkillRejected(listOf(SkillIssue("invalid_label", "draft_my_food.values",
                "New nutrition requires readable label evidence or a dedicated manual answer. Keep known values and ask only for missing evidence.")))
        }
        return try {
            val merged = preserveSaved(old, candidate)
            // Keep the existing reference once known. The editor's normal update path
            // carries forward an omitted equivalent, so do not reinterpret it on unit changes.
            if (old.nutrients.isNotEmpty() && old.portion != null && old.unit != null) {
                val values = requireNotNull(
                    if (old.equivalent_amount != null && old.equivalent_unit != null)
                        merged.scale(old.equivalent_amount, old.equivalent_unit)
                    else merged.scale(old.portion, old.unit)
                ) { "Reference portion differs from the captured product" }
                merged.copy(portion = old.portion, unit = old.unit,
                    equivalent_amount = old.equivalent_amount, equivalent_unit = old.equivalent_unit,
                    nutrients = values + old.nutrients)
            } else merged
        } catch (_: IllegalArgumentException) {
            throw SkillRejected(listOf(SkillIssue("invalid_label", "draft_my_food",
                "Keep the captured product identity, nutrition values and compatible reference. Fill only missing fields; ask for review if evidence conflicts.")))
        }
    }

    /**
     * LR-14: the draft after the second look. A value read from the photo replaces the first one; a field
     * the second reply left empty keeps the first. Nutrients are combined only on a basis both drafts share.
     */
    fun secondLook(first: MyFood, second: MyFood): MyFood {
        val kept = second.copy(name = second.name?.ifBlank { null } ?: first.name,
            brand = second.brand?.ifBlank { null } ?: first.brand, size = second.size?.ifBlank { null } ?: first.size,
            aliases = (second.aliases + first.aliases).distinct(), ingredients = second.ingredients ?: first.ingredients)
        if (first.nutrients.isEmpty()) return kept
        val firstReading = kept.copy(portion = first.portion, unit = first.unit,
            equivalent_amount = first.equivalent_amount, equivalent_unit = first.equivalent_unit,
            nutrients = first.nutrients, source = first.source, sourceUrl = first.sourceUrl)
        if (second.nutrients.isEmpty()) return firstReading
        val portion = second.portion
        val unit = second.unit
        val earlier = (if (portion != null && unit != null) first.scale(portion, unit) else null)
            ?: second.equivalent_amount?.let { amount -> second.equivalent_unit?.let { first.scale(amount, it) } }
            // No shared basis: one whole reading is kept, never a mix; the photo's only when it has all four values.
            ?: return if (NutrientCatalog.required.all { it.key in second.nutrients }) kept else firstReading
        return kept.copy(nutrients = earlier + second.nutrients)
    }

    /** Recheck is a local review. Only a new capture with independently read label nutrition may seed. */
    fun seedReady(food: MyFood, expected: String?, reader: String?, userFacts: Set<String>): Boolean =
        expected != null && canonicalBarcode(expected) == expected && food.barcode == expected &&
            CaptureQuestions.complete(food) && food.source == MyFoodSource.LABEL_PHOTO &&
            reader in setOf("claude_text", "claude_image") && !CaptureQuestions.hasManualNutrition(userFacts)

    fun confirmedMiss(status: Int, errorCode: String?): Boolean =
        status == 404 && errorCode == "product_not_found"
}

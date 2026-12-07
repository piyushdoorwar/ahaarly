package com.piyushdoorwar.ahaarly.core.proposal

import com.piyushdoorwar.ahaarly.core.dashboard.validDrinkMl
import kotlinx.serialization.Serializable

@Serializable
data class DrinkProposal(
    val name: String,
    val plain_water: Boolean,
    val volume_ml: Double? = null,
    val my_bottle_fraction: Double? = null,
    val food_item_index: Int? = null,
    val existing_food_id: String? = null,
    val food_date: String? = null,
    val consumed_at_local: String? = null,
) {
    fun volume(bottleMl: Double?): Double? {
        if (my_bottle_fraction == null) return volume_ml?.takeIf(::validDrinkMl)
        if (!plain_water || volume_ml != null || my_bottle_fraction !in 0.0..1.0) return null
        return bottleMl?.times(my_bottle_fraction)?.takeIf(::validDrinkMl)
    }
}

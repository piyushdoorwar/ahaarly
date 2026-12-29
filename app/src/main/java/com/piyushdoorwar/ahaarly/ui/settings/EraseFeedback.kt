package com.piyushdoorwar.ahaarly.ui.settings

/** ST-29: what is on this phone, as the page counts it. */
internal data class EraseCounts(val foods: Int, val drinks: Int, val chats: Int, val savedFoods: Int, val photos: Int, val notInHealthConnect: Int) {
    val list: String get() = listOfNotNull(
        counted(foods, "food"), counted(drinks, "drink"), counted(chats, "chat"),
        counted(savedFoods, "saved food"), counted(photos, "photo"), "your profile and settings",
    ).joinToString(", ")

    val unsaved: String? get() = when (notInHealthConnect) {
        0 -> null
        1 -> "1 entry is not in Health Connect and will be lost."
        else -> "$notInHealthConnect entries are not in Health Connect and will be lost."
    }

    private fun counted(count: Int, name: String) = if (count == 0) null else "$count $name" + if (count == 1) "" else "s"
}

internal const val ERASE_STAYS = "Your Ahaarly account and credits, records in Health Connect, and backups in Google Drive."
internal const val ERASE_TICK = "I understand this can't be undone"

/** ST-29: why Erase data is off, in the order in which it can be put right; null when it is on. */
internal fun eraseBlockReason(replying: Boolean, saving: Boolean, backingUp: Boolean, buying: Boolean, ticked: Boolean): String? = when {
    replying -> "Wait for the reply to finish."
    saving -> "Wait for the save to finish."
    backingUp -> "Wait for the backup operation to finish."
    buying -> "Wait for your purchase to finish."
    !ticked -> "Tick the box to turn this on."
    else -> null
}

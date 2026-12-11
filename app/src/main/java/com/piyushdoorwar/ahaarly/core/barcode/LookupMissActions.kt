package com.piyushdoorwar.ahaarly.core.barcode

/** SC-04: what a barcode lookup offers once My Foods and the Ahaarly catalog have no answer. */
internal enum class MissAction { PHOTOGRAPH_LABEL, SEARCH_WEB, ENTER_MANUALLY }

/**
 * [missing]: the catalog answered with no product. [unavailable]: offline, `429` or `503`.
 * [updateBlocked]: the app must update before using the catalog. [seeding]: the operator
 * seeding loop handles its own misses. [recheck]: rechecking a saved food, which keeps it.
 */
internal fun missActions(
    hasCode: Boolean,
    missing: Boolean,
    unavailable: Boolean,
    updateBlocked: Boolean,
    seeding: Boolean,
    recheck: Boolean,
): List<MissAction> {
    if (!hasCode || seeding) return emptyList()
    val noAnswer = missing || unavailable
    return buildList {
        if (noAnswer || updateBlocked && !recheck) {
            add(MissAction.PHOTOGRAPH_LABEL)
            if (!recheck && !updateBlocked && noAnswer) add(MissAction.SEARCH_WEB)
        }
        if (noAnswer || updateBlocked && !recheck) add(MissAction.ENTER_MANUALLY)
    }
}

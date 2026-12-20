package com.piyushdoorwar.ahaarly.core.barcode

/**
 * PK-18 (2026-12-20): there is no first-share note, so sharing is silent while the switch is
 * on; an enabled switch is enough. A queue still belongs to its original account.
 */
internal enum class CatalogShareDecision { BLOCKED, READY }

internal fun catalogShareDecision(enabled: Boolean, owner: String?, currentOwner: String?): CatalogShareDecision = when {
    !enabled || owner.isNullOrBlank() || owner != currentOwner -> CatalogShareDecision.BLOCKED
    else -> CatalogShareDecision.READY
}

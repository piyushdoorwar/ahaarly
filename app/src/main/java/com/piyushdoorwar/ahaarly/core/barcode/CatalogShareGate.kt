package com.piyushdoorwar.ahaarly.core.barcode

/** PK-18: an enabled preference is not consent, and a queue belongs to its original account. */
internal enum class CatalogShareDecision { BLOCKED, CONSENT, READY }

internal fun catalogShareDecision(enabled: Boolean, noticeSeen: Boolean,
    owner: String?, currentOwner: String?): CatalogShareDecision = when {
    !enabled || owner.isNullOrBlank() || owner != currentOwner -> CatalogShareDecision.BLOCKED
    !noticeSeen -> CatalogShareDecision.CONSENT
    else -> CatalogShareDecision.READY
}

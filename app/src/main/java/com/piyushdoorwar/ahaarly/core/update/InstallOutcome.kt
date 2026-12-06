package com.piyushdoorwar.ahaarly.core.update

/**
 * UP-04a: what the system installer reported, and what the banner says about it.
 * Status codes are `android.content.pm.PackageInstaller.STATUS_*` (stable public API values),
 * repeated here so this stays pure Kotlin and testable on the JVM.
 */
sealed interface InstallOutcome {
    data object Succeeded : InstallOutcome
    data class Failed(val message: String, val canRetry: Boolean) : InstallOutcome

    companion object {
        const val STATUS_SUCCESS = 0
        const val STATUS_FAILURE_ABORTED = 3
        const val STATUS_FAILURE_CONFLICT = 5
        const val STATUS_FAILURE_INCOMPATIBLE = 7

        fun fromStatus(status: Int): InstallOutcome = when (status) {
            STATUS_SUCCESS -> Succeeded
            STATUS_FAILURE_ABORTED -> Failed("Update cancelled", canRetry = true)
            // A different signing key (or another app holding the package name) shows up as a conflict.
            STATUS_FAILURE_CONFLICT, STATUS_FAILURE_INCOMPATIBLE -> Failed(
                "This update is signed with a different key and cannot be installed over this app",
                canRetry = false,
            )
            else -> Failed("Update could not be installed", canRetry = true)
        }
    }
}

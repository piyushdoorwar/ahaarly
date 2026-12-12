package com.piyushdoorwar.ahaarly.data.drive

internal enum class BackupTransferPhase { PREPARING, TRANSFERRING, FINALIZING, MAINTENANCE }

/** Coverage of the captured batch, including verified reuse. Head commit is a separate phase. */
internal data class BackupTransferProgress(
    val phase: BackupTransferPhase,
    val coveredBytes: Long = 0,
    val totalBytes: Long = 0,
) {
    val percent: Int? get() = if (totalBytes <= 0) null
        else ((coveredBytes.coerceIn(0, totalBytes).toDouble() / totalBytes) * 100).toInt().coerceAtMost(99)
}

/** One stable denominator, monotonic per-object offsets; retries never double-count. */
internal class BackupCoverage(private val total: Long, private val report: (BackupTransferProgress) -> Unit) {
    private var covered = 0L

    init {
        require(total >= 0)
        emit()
    }

    suspend fun cover(length: Long, transfer: suspend ((Long) -> Unit) -> Unit) {
        require(length in 0..(total - covered))
        var offset = 0L
        transfer { acknowledged ->
            offset = maxOf(offset, acknowledged.coerceIn(0, length))
            report(BackupTransferProgress(BackupTransferPhase.TRANSFERRING, covered + offset, total))
        }
        check(offset == length)
        covered += length
    }

    fun finalizing() {
        report(BackupTransferProgress(BackupTransferPhase.FINALIZING, covered, total))
    }

    private fun emit() = report(BackupTransferProgress(BackupTransferPhase.TRANSFERRING, covered, total))
}

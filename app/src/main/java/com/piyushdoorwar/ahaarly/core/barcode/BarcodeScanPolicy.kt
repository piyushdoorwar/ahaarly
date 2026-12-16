package com.piyushdoorwar.ahaarly.core.barcode

import kotlin.math.abs

internal class BarcodeReadStability {
    private var candidate: String? = null
    private var consecutiveReads = 0

    fun observe(results: List<String?>): String? {
        if (results.isEmpty() || results.any { it == null }) {
            reset()
            return null
        }
        val codes = results.map { canonicalBarcode(requireNotNull(it)) }.distinct()
        if (codes.size != 1 || codes.single() == null) {
            reset()
            return null
        }
        val code = requireNotNull(codes.single())
        if (code == candidate) consecutiveReads++ else {
            candidate = code
            consecutiveReads = 1
        }
        return code.takeIf { consecutiveReads >= REQUIRED_MATCHES }
    }

    fun reset() {
        candidate = null
        consecutiveReads = 0
    }

    private companion object {
        const val REQUIRED_MATCHES = 3
    }
}

internal data class BarcodeScanWindow(val startedAtMillis: Long) {
    fun expired(nowMillis: Long): Boolean = nowMillis - startedAtMillis >= TIMEOUT_MILLIS

    fun remaining(nowMillis: Long): Long = (TIMEOUT_MILLIS - (nowMillis - startedAtMillis)).coerceAtLeast(0)

    private companion object {
        const val TIMEOUT_MILLIS = 30_000L
    }
}

internal class BarcodeZoomSmoother(
    private val minZoomRatio: Float,
    maxZoomRatio: Float,
) {
    private val maxZoomRatio = maxZoomRatio.coerceAtMost(MAX_ZOOM_RATIO)
    private var lastAppliedAtMillis: Long? = null

    fun next(currentRatio: Float, suggestedRatio: Float, nowMillis: Long): Float? {
        if (!currentRatio.isFinite() || !suggestedRatio.isFinite() || minZoomRatio > maxZoomRatio) return null
        if (lastAppliedAtMillis?.let { nowMillis - it < MIN_INTERVAL_MILLIS } == true) return null
        val current = currentRatio.coerceIn(minZoomRatio, maxZoomRatio)
        val target = suggestedRatio.coerceIn(minZoomRatio, maxZoomRatio)
        val next = current + (target - current).coerceIn(-MAX_STEP, MAX_STEP)
        if (abs(next - current) < MIN_STEP_CHANGE) return null
        lastAppliedAtMillis = nowMillis
        return next
    }

    private companion object {
        const val MAX_ZOOM_RATIO = 2f
        const val MAX_STEP = 0.1f
        const val MIN_STEP_CHANGE = 0.001f
        const val MIN_INTERVAL_MILLIS = 250L
    }
}

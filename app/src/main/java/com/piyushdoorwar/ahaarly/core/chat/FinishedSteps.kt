package com.piyushdoorwar.ahaarly.core.chat

import kotlinx.serialization.Serializable

@Serializable
internal data class FinishedStep(val kind: String, val failed: Boolean = false)

internal fun groupFinishedSteps(steps: List<FinishedStep>): Map<FinishedStep, Int> = steps.groupingBy { it }.eachCount()

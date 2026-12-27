package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.core.dashboard.validDrinkMl
import com.piyushdoorwar.ahaarly.core.format.NumberText

/** ST-20 / PR-17: the glass size is edited in Profile > Daily targets; these checks gate its Save. */
internal const val GLASS_SIZE_ISSUE = "Enter a glass size greater than 0 and at most 100,000 mL."

internal fun glassSizeInput(text: String): Double? = NumberText.read(text)

/** ST-20 / LK-27: one check explains and gates Save for a custom glass size (DH-10 limits). */
internal fun glassSizeIssue(parsed: Double?): String? = if (validDrinkMl(parsed)) null else GLASS_SIZE_ISSUE

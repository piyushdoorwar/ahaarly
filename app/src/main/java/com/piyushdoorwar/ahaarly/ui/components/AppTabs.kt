package com.piyushdoorwar.ahaarly.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selectableGroup
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyTextTokens
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** Lets UI tests tell a tab from the Food log / My Foods switch, which shares a label. */
internal const val AppTabsTag = "app_tabs"

/** NV-01: the five fixed destinations, in their fixed order, with Chat in the centre. */
internal enum class AppTab(val label: String, @DrawableRes val icon: Int) {
    DASHBOARD("Dashboard", AppIcons.dashboard),
    FOOD_LOG("Food log", AppIcons.foodLog),
    CHAT("Chat", AppIcons.chat),
    MEAL_PLAN("Meal plan", AppIcons.calendar),
    PROFILE("Profile", AppIcons.person),
}

/** LK-112: the current tab's bar. */
internal object TabBarMark {
    val thickness = 3.dp
    val inset = 16.dp
}

/** NV-01/NV-02: the bar at the foot of every top-level screen. It pads itself for the system
 *  navigation bar and the keyboard, so it stays visible above the keyboard (NV-Q3). */
@Composable
internal fun AppBottomBar(active: AppTab, onSelect: (AppTab) -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    Column(modifier.fillMaxWidth().background(colors.surface)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))) {
        HorizontalDivider(color = colors.border)
        // LK-112: no gap above the tabs, so the current tab's bar is on the bar's top edge.
        Row(Modifier.fillMaxWidth().padding(start = AhaarlySpacing.xs, end = AhaarlySpacing.xs, bottom = AhaarlySpacing.xs)
            .testTag(AppTabsTag).semantics { selectableGroup() }, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs)) {
            AppTab.entries.forEach { tab ->
                TabItem(tab, tab == active, Modifier.weight(1f)) { onSelect(tab) }
            }
        }
    }
}

/** NV-17: the same five tabs at the start edge of a window 600dp or wider. It pads itself for the
 *  system bars at its edges and stays where it is while the keyboard is open. */
@Composable
internal fun AppNavigationRail(active: AppTab, onSelect: (AppTab) -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    Row(modifier.fillMaxHeight().background(colors.surface)
        .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))) {
        Column(Modifier.width(80.dp).fillMaxHeight().verticalScroll(rememberScrollState())
            .padding(vertical = AhaarlySpacing.xs) // LK-112: the bar is on the rail's start edge
            .testTag(AppTabsTag).semantics { selectableGroup() },
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs, Alignment.CenterVertically)) {
            AppTab.entries.forEach { tab ->
                TabItem(tab, tab == active, Modifier.fillMaxWidth(), rail = true) { onSelect(tab) }
            }
        }
        VerticalDivider(color = colors.border)
    }
}

@Composable
private fun TabItem(tab: AppTab, active: Boolean, modifier: Modifier, rail: Boolean = false, onClick: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = MaterialTheme.shapes.medium
    val tint = if (active) colors.accent else colors.muted
    // NV-02: 12sp at the default text size, growing with the Text setting to at most 14sp.
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val labelSize = minOf(AhaarlyTextTokens.tabLabelBase, AhaarlyTextTokens.tabLabelMax / fontScale).sp
    Column(modifier.heightIn(min = 56.dp).clip(shape)
        // LK-112: the current tab carries an accent bar; no pill behind its icon.
        .drawBehind {
            if (!active) return@drawBehind
            val bar = TabBarMark.thickness.toPx()
            val inset = TabBarMark.inset.toPx()
            if (rail) drawRect(colors.accent, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - bar else 0f, inset),
                Size(bar, size.height - 2 * inset))
            else drawRect(colors.accent, Offset(inset, 0f), Size(size.width - 2 * inset, bar))
        }
        .then(if (focused) Modifier.border(2.dp, colors.accent, shape) else Modifier)
        .selectable(selected = active, interactionSource = interaction, indication = LocalIndication.current,
            role = Role.Tab, onClick = onClick)
        .padding(vertical = AhaarlySpacing.xs, horizontal = AhaarlySpacing.xxs),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
        Icon(painterResource(tab.icon), null, Modifier.size(if (fontScale > 1.1f) 24.dp else 22.dp), tint = tint)
        Text(tab.label, color = tint, fontSize = labelSize, lineHeight = (labelSize.value * 4f / 3f).sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, softWrap = false,
            textAlign = TextAlign.Center)
    }
}

/** NV-05: the two-option switch between the Food log and My Foods, at the top of both screens. */
@Composable
internal fun FoodTabSwitch(myFoods: Boolean, onFoodLog: () -> Unit, onMyFoods: () -> Unit, modifier: Modifier = Modifier) {
    SegmentedControl(listOf(false, true), selected = myFoods,
        onSelect = { if (it != myFoods) { if (it) onMyFoods() else onFoodLog() } },
        label = { if (it) "My Foods" else "Food log" },
        modifier = modifier.widthIn(max = ScreenContentWidth))
}

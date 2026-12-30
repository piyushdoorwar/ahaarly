package com.piyushdoorwar.ahaarly.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * LK-62: the one motion scale. Enter uses emphasized decelerate, exit emphasized accelerate and
 * an in-place change standard (Material 3 motion tokens). Composables read durations and easing
 * only from here, and the preview mirrors them as CSS variables (`--motion-*`).
 */
object AhaarlyMotion {
    /** Icons, colour, press feedback. */
    const val SMALL = 150
    /** The held press scale. */
    const val PRESS = 100
    /** Everyday actions (LK-63: 150 to 200ms). */
    const val QUICK = 200
    /** Cards, rows and the faster sheet exit. */
    const val CARD = 250
    /** Sheets, shared photo bounds. */
    const val SHEET = 300
    /** Container transforms between a row and its page. */
    const val TRANSFORM = 350
    /** Page changes, count-ups and meter fills, the longest everyday motion. */
    const val PAGE = 400
    /** The credits ring sweep (LK-80), the one longer motion. */
    const val CREDITS = 600
    /** Progress spinner turn, and the sign-in artwork loop. */
    const val SPINNER = 900
    const val SIGN_IN_LOOP = 8000
    /** LK-61: the empty Food log's cutlery holds each position, then moves to the next. */
    const val CUTLERY_HOLD = 2000
    const val CUTLERY_MOVE = 700
    /** LK-61: one wisp of the Dashboard bowl's steam, from leaving the bowl to gone. */
    const val STEAM_RISE = 3600

    /** Stagger between rows that fade in one after another (LK-68, LK-72). */
    const val PROPOSAL_STAGGER = 30
    const val PICKER_STAGGER = 20

    /** Pressed scale (LK-64), shutter scale (LK-70) and dialog entry scale (LK-77). */
    const val PRESSED_SCALE = 0.97f
    const val SHUTTER_SCALE = 0.9f
    const val DIALOG_SCALE = 0.95f
    const val TAB_SCALE = 0.98f

    val EmphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    val Standard: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val Linear: Easing = LinearEasing
    /** One pass of a looping drawing, at a steady pace (LK-61). */
    fun <T> steady(millis: Int): androidx.compose.animation.core.DurationBasedAnimationSpec<T> = tween(millis, easing = Linear)

    fun <T> enter(millis: Int, delay: Int = 0): TweenSpec<T> = tween(millis, delay, EmphasizedDecelerate)
    fun <T> exit(millis: Int, delay: Int = 0): TweenSpec<T> = tween(millis, delay, EmphasizedAccelerate)
    fun <T> inPlace(millis: Int, delay: Int = 0): TweenSpec<T> = tween(millis, delay, Standard)
    fun <T> linear(millis: Int): TweenSpec<T> = tween(millis, easing = Linear)

    /** Position and size: Material's standard spatial spring with no overshoot. */
    fun <T> spatial(): SpringSpec<T> = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)

    /** An instant change, used when system animations are removed (LK-82). */
    fun <T> instant(): FiniteAnimationSpec<T> = tween(0)
}

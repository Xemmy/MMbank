package com.xemmy.mmbank.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.xemmy.mmbank.domain.model.MotionLevel

/** Motion tokens (Improvement Plan §1.5): short / medium / long durations and the emphasized easings. */
object MMMotion {
    const val SHORT = 150
    const val MEDIUM = 250
    const val LONG = 350

    /** Things arriving: fast start, long gentle settle. */
    val EmphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** Things leaving: slow start, quick exit. */
    val EmphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
}

/**
 * Everything an animation needs to know about the user's Motion setting, as
 * plain data so it is unit-testable. A null duration means "snap to the final
 * state"; every animation in the app reads this through [LocalMotion] (never
 * the system animator scale directly), so Full / Subtle / Off stay consistent.
 */
@Immutable
data class MotionSpec(
    val level: MotionLevel,
    /** Amounts count from the old value to the new one. */
    val countUpMillis: Int?,
    /** Donut sweep, bars growing, sparkline drawing, pacing fill. */
    val chartRevealMillis: Int?,
    /** Delay between neighbouring bars; 0 = all bars grow together. */
    val chartStaggerMillis: Int,
    /** Progress and budget bars filling to a new value. */
    val progressMillis: Int?,
    /** First-show entrance of list rows and Home cards. */
    val listEnterMillis: Int?,
    /** Delay between neighbouring rows on entrance; 0 = all together. */
    val listStaggerMillis: Int,
    /** How far (dp) a row slides up while it fades in; 0 = fade only. */
    val listSlideDp: Int,
    /** Rows animate when inserted, removed or moved (`animateItem`). */
    val itemPlacement: Boolean,
    /** Bouncy springs (detail sheet, "All caught up", tab pop). */
    val springs: Boolean,
    /** A selected bottom-bar icon pops. */
    val tabPop: Boolean,
    /** Scale of a card while pressed; 1 = no squish. */
    val pressScale: Float,
    /** Confetti on milestones (goal reached, review cleared). */
    val confetti: Boolean,
    /** Screen-to-screen transitions. */
    val navTransitions: Boolean,
    /** Looping ambient effects (loading pulse, AI shader). */
    val ambient: Boolean,
) {
    companion object {
        val FULL = MotionSpec(
            level = MotionLevel.FULL,
            countUpMillis = 650,
            chartRevealMillis = 700,
            chartStaggerMillis = 40,
            progressMillis = 600,
            listEnterMillis = 300,
            listStaggerMillis = 35,
            listSlideDp = 16,
            itemPlacement = true,
            springs = true,
            tabPop = true,
            pressScale = 0.97f,
            confetti = true,
            navTransitions = true,
            ambient = true,
        )

        val SUBTLE = MotionSpec(
            level = MotionLevel.SUBTLE,
            countUpMillis = null,
            chartRevealMillis = MMMotion.LONG,
            chartStaggerMillis = 0,
            progressMillis = MMMotion.LONG,
            listEnterMillis = 200,
            listStaggerMillis = 0,
            listSlideDp = 0,
            itemPlacement = true,
            springs = false,
            tabPop = false,
            pressScale = 1f,
            confetti = false,
            navTransitions = true,
            ambient = true,
        )

        val OFF = MotionSpec(
            level = MotionLevel.OFF,
            countUpMillis = null,
            chartRevealMillis = null,
            chartStaggerMillis = 0,
            progressMillis = null,
            listEnterMillis = null,
            listStaggerMillis = 0,
            listSlideDp = 0,
            itemPlacement = false,
            springs = false,
            tabPop = false,
            pressScale = 1f,
            confetti = false,
            navTransitions = false,
            ambient = false,
        )

        fun of(level: MotionLevel): MotionSpec = when (level) {
            MotionLevel.FULL -> FULL
            MotionLevel.SUBTLE -> SUBTLE
            MotionLevel.OFF -> OFF
        }
    }
}

/** The effective motion spec (user setting, forced Off by the system's "Remove animations"). */
val LocalMotion = staticCompositionLocalOf { MotionSpec.FULL }

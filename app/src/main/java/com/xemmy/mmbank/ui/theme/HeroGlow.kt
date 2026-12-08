package com.xemmy.mmbank.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import kotlin.math.roundToInt

/** Peak alpha of the Home hero glow: a hint of colour, never a wash. */
const val HERO_GLOW_MAX_ALPHA_DARK = 0.16f
const val HERO_GLOW_MAX_ALPHA_LIGHT = 0.10f
const val HERO_GLOW_MIN_ALPHA = 0.04f

/**
 * The accent-tinted glow behind the Home net-worth card. Starts at the max alpha
 * for the theme and steps down 1% at a time until the hero's text colours
 * (primary, secondary, accent amount and moneyOut) all still clear 4.5:1 on the
 * glow's peak over [MMColors.surface]. Pinned in ColorContrastTest.
 */
fun MMColors.heroGlow(): Color {
    val maxPercent = ((if (isDark) HERO_GLOW_MAX_ALPHA_DARK else HERO_GLOW_MAX_ALPHA_LIGHT) * 100).roundToInt()
    val minPercent = (HERO_GLOW_MIN_ALPHA * 100).roundToInt()
    val texts = listOf(textPrimary, textSecondary, accent, moneyOut)
    for (percent in maxPercent downTo minPercent) {
        val glow = accent.copy(alpha = percent / 100f)
        val peak = glow.compositeOver(surface)
        if (texts.all { contrastRatio(it, peak) >= 4.5f }) return glow
    }
    return accent.copy(alpha = HERO_GLOW_MIN_ALPHA)
}

package com.xemmy.mmbank.ui.theme

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider

/**
 * Pure-Kotlin spec for the glassmorphism treatment, split out so the API gate
 * is JVM-testable. Blurring behind a window only exists on API 31+, and even there
 * the system can have it switched off; without it the glass look degrades to a
 * nearly opaque surface with the same hairline border.
 */
object GlassSpec {
    /** RenderEffect-backed blur (window backdrop blur included) needs API 31+. */
    const val BLUR_MIN_API = 31

    /** Backdrop blur radius applied behind glass dialogs, in dp (spec 5.2). */
    const val BACKDROP_BLUR_RADIUS_DP = 22

    fun supportsBlur(apiLevel: Int): Boolean = apiLevel >= BLUR_MIN_API

    /**
     * Container translucency. See-through only in dark, over a backdrop the system is
     * really blurring: over a light panel the dimmed screen behind would grey the
     * paper and cost the text its contrast, and without blur the text behind would
     * show through the text in front.
     */
    fun containerAlpha(blurring: Boolean, dark: Boolean): Float = when {
        !blurring -> 0.96f
        dark -> 0.72f
        else -> 0.94f
    }

    /** Radius to request from the window, or 0 when blur can't work. */
    fun backdropBlurRadiusDp(apiLevel: Int): Int =
        if (supportsBlur(apiLevel)) BACKDROP_BLUR_RADIUS_DP else 0
}

/**
 * Whether the system blurs behind windows right now. API 31+ only offers it: battery
 * saver, a developer option or a slow GPU turns it off, and then nothing is blurred.
 */
@Composable
private fun rememberWindowBlur(): Boolean {
    if (Build.VERSION.SDK_INT < GlassSpec.BLUR_MIN_API) return false
    val context = LocalContext.current
    return remember(context) {
        context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
    }
}

/**
 * Shared glass treatment for major overlays: the theme's overlay surface, slightly
 * see-through ([GlassSpec.containerAlpha]), with a hairline border, clipped to [shape].
 * Pair with [GlassDialogBackdrop] inside dialogs so API 31+ devices actually
 * frost the content behind the overlay.
 */
@Composable
fun Modifier.glassSurface(shape: Shape): Modifier {
    val colors = MMTheme.colors
    val alpha = GlassSpec.containerAlpha(blurring = rememberWindowBlur(), dark = colors.isDark)
    return this
        .clip(shape)
        .background(colors.surfaceOverlay.copy(alpha = alpha), shape)
        .border(1.dp, colors.borderStrong, shape)
}

/**
 * Call inside a dialog's content to blur what's behind its window on API 31+.
 * A no-op below 31 (the glassSurface fallback opacity carries the look there).
 */
@Composable
fun GlassDialogBackdrop() {
    val radiusDp = GlassSpec.backdropBlurRadiusDp(Build.VERSION.SDK_INT)
    if (radiusDp <= 0) return
    val view = LocalView.current
    val density = LocalDensity.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        if (Build.VERSION.SDK_INT >= GlassSpec.BLUR_MIN_API) {
            window.setBackgroundBlurRadius(with(density) { radiusDp.dp.toPx() }.toInt())
        }
    }
}

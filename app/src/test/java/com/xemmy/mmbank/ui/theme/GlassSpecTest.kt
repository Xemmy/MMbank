package com.xemmy.mmbank.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The glass treatment needs API 31 and a system that is really blurring behind
 * windows: without either, blur must be off and the surface must fall back to a
 * more opaque solid, so the overlay never turns unreadable.
 */
class GlassSpecTest {

    @Test
    fun `blur is off below API 31 and on from 31 up`() {
        assertFalse(GlassSpec.supportsBlur(26))
        assertFalse(GlassSpec.supportsBlur(30))
        assertTrue(GlassSpec.supportsBlur(31))
        assertTrue(GlassSpec.supportsBlur(35))
    }

    @Test
    fun `without blur the surface is more opaque than the blurred glass, in dark and light`() {
        for (dark in listOf(true, false)) {
            val glass = GlassSpec.containerAlpha(blurring = true, dark = dark)
            val fallback = GlassSpec.containerAlpha(blurring = false, dark = dark)
            assertTrue(fallback > glass)
            // Both remain translucent surfaces per the spec — never fully solid.
            assertTrue(glass in 0f..1f)
            assertTrue(fallback < 1f)
        }
    }

    @Test
    fun `glass text stays readable over a dimmed screen in every palette`() {
        // The worst backdrop a dialog can have: plain text-coloured ink right behind the glass
        // in light, plain white behind it in dark, both after the window's own dimming.
        val palettes = mapOf(
            "obsidian dark" to darkMMColors(),
            "obsidian light" to lightMMColors(),
            "graphite dark" to graphiteDarkMMColors(),
            "graphite light" to graphiteLightMMColors(),
        )
        for ((name, c) in palettes) {
            val alpha = GlassSpec.containerAlpha(blurring = false, dark = c.isDark)
            for (behind in listOf(Color.Black, Color.White.copy(alpha = 0.4f).compositeOver(Color.Black))) {
                val panel = c.surfaceOverlay.copy(alpha = alpha).compositeOver(behind)
                for ((role, text) in listOf("primary" to c.textPrimary, "secondary" to c.textSecondary)) {
                    val ratio = contrastRatio(text, panel)
                    assertTrue("$name $role text on glass = $ratio", ratio >= 4.5f)
                }
            }
        }
    }

    @Test
    fun `backdrop blur radius is zero exactly when blur is unsupported`() {
        assertEquals(0, GlassSpec.backdropBlurRadiusDp(30))
        assertEquals(GlassSpec.BACKDROP_BLUR_RADIUS_DP, GlassSpec.backdropBlurRadiusDp(31))
        assertTrue(GlassSpec.BACKDROP_BLUR_RADIUS_DP > 0)
    }
}

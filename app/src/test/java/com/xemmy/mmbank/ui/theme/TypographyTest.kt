package com.xemmy.mmbank.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TypographyTest {
    private val styles: Map<String, TextStyle> = mapOf(
        "headlineMedium" to ObsidianTypography.headlineMedium,
        "headlineSmall" to ObsidianTypography.headlineSmall,
        "titleLarge" to ObsidianTypography.titleLarge,
        "titleMedium" to ObsidianTypography.titleMedium,
        "titleSmall" to ObsidianTypography.titleSmall,
        "bodyLarge" to ObsidianTypography.bodyLarge,
        "bodyMedium" to ObsidianTypography.bodyMedium,
        "bodySmall" to ObsidianTypography.bodySmall,
        "labelLarge" to ObsidianTypography.labelLarge,
        "labelMedium" to ObsidianTypography.labelMedium,
        "labelSmall" to ObsidianTypography.labelSmall,
    )

    @Test
    fun `no custom style is below the 11sp floor`() {
        styles.forEach { (n, s) -> assertTrue("$n ${s.fontSize}", s.fontSize.value >= 11f) }
        assertTrue(ObsidianTokens.metaFontSize.value >= 11f)
        assertTrue(ObsidianTokens.currencyFontSize.value >= 11f)
    }

    @Test
    fun `every custom style defines a line height`() {
        styles.forEach { (n, s) -> assertTrue("$n lineHeight", s.lineHeight.value > 0f) }
    }

    private fun Typography.all(): List<TextStyle> = listOf(
        displayLarge, displayMedium, displaySmall, headlineLarge, headlineMedium, headlineSmall,
        titleLarge, titleMedium, titleSmall, bodyLarge, bodyMedium, bodySmall, labelLarge, labelMedium, labelSmall,
    )

    /** A style left out would show "23 Dec 2026" as "Dec 2026 23" in an Arabic screen. */
    @Test
    fun `every style of the right-to-left scale follows its own words from the right edge`() {
        val rtl = ObsidianTypography.forRightToLeft().all()
        rtl.forEachIndexed { i, s ->
            assertEquals("style $i", TextDirection.Content, s.textDirection)
            assertEquals("style $i", TextAlign.Right, s.textAlign)
        }
        assertEquals(ObsidianTypography.all().map { it.fontSize }, rtl.map { it.fontSize })
        assertEquals(ObsidianTypography.all().map { it.fontFamily }, rtl.map { it.fontFamily })
    }
}

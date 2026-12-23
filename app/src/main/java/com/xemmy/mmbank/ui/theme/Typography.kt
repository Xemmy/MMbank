package com.xemmy.mmbank.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp

/** Screen titles; the other headings are this one at another size. */
private val titleStyle = TextStyle(
    fontFamily = AppFonts.spaceGrotesk,
    fontWeight = FontWeight.SemiBold,
    fontSize = ObsidianTokens.titleFontSize,
    letterSpacing = ObsidianTokens.displayTracking,
    lineHeight = 28.sp,
)

/**
 * Obsidian Ledger type scale (spec 5.1): Space Grotesk for display/titles,
 * Inter for body copy. Amounts and uppercase meta labels bypass this scale
 * entirely — see [com.xemmy.mmbank.ui.util.AmountText] and [MetaLabel].
 */
val ObsidianTypography = Typography(
    // Only Material's calendar and clock use these; left out, they came in the phone's own font.
    displayLarge = titleStyle.copy(fontSize = 52.sp, lineHeight = 60.sp),
    displayMedium = titleStyle.copy(fontSize = 44.sp, lineHeight = 52.sp),
    displaySmall = titleStyle.copy(fontSize = 36.sp, lineHeight = 44.sp),
    headlineLarge = titleStyle.copy(fontSize = 32.sp, lineHeight = 40.sp),
    headlineMedium = titleStyle.copy(fontSize = 28.sp, lineHeight = 36.sp),
    headlineSmall = titleStyle,
    titleLarge = titleStyle,
    titleMedium = titleStyle.copy(fontSize = 17.sp, lineHeight = 24.sp),
    titleSmall = TextStyle(
        fontFamily = AppFonts.spaceGrotesk,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = AppFonts.inter,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = AppFonts.inter,
        fontWeight = FontWeight.Medium,
        fontSize = ObsidianTokens.bodyFontSize,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = AppFonts.inter,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = AppFonts.inter,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = AppFonts.inter,
        fontWeight = ObsidianTokens.metaWeight,
        fontSize = 12.sp,
        letterSpacing = ObsidianTokens.metaTracking,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = AppFonts.inter,
        fontWeight = ObsidianTokens.metaWeight,
        fontSize = 11.sp,
        letterSpacing = ObsidianTokens.metaTracking,
        lineHeight = 16.sp,
    ),
)

/**
 * The same scale for a right-to-left screen. Each paragraph follows its own first letter, so an
 * English shop name or date in an Arabic screen keeps its order, while the text still starts at
 * the right edge. (Without this every paragraph is forced right to left: "Dec 2026, 10:05 23".)
 */
fun Typography.forRightToLeft(): Typography {
    fun TextStyle.rtl() = copy(textAlign = TextAlign.Right, textDirection = TextDirection.Content)
    return copy(
        displayLarge = displayLarge.rtl(),
        displayMedium = displayMedium.rtl(),
        displaySmall = displaySmall.rtl(),
        headlineLarge = headlineLarge.rtl(),
        headlineMedium = headlineMedium.rtl(),
        headlineSmall = headlineSmall.rtl(),
        titleLarge = titleLarge.rtl(),
        titleMedium = titleMedium.rtl(),
        titleSmall = titleSmall.rtl(),
        bodyLarge = bodyLarge.rtl(),
        bodyMedium = bodyMedium.rtl(),
        bodySmall = bodySmall.rtl(),
        labelLarge = labelLarge.rtl(),
        labelMedium = labelMedium.rtl(),
        labelSmall = labelSmall.rtl(),
    )
}

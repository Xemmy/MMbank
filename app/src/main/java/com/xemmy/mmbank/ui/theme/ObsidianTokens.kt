package com.xemmy.mmbank.ui.theme

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Type, shape and glow leaf values behind the design system. The colours here are
 * fixed: they do NOT follow Light mode or the chosen palette, so screens never use
 * them. Read [MMTheme.colors] (or `MaterialTheme.colorScheme`) instead; every
 * surface, text and border role lives there in all four palettes.
 */
object ObsidianTokens {

    // -- Color (decorative glows and the legacy chart components only) ---------
    val surfaceGlass = Color.White.copy(alpha = 0.055f)
    val credit = Color(0xFF86E3B8)
    val debit = Color(0xFFE0906F)

    val glowBinance = Color(0xFFF0BE5A)
    val glowTabby = Color(0xFF2DD4BF)
    val glowSystem = Color(0xFF96A0BE)
    const val GLOW_BINANCE_ALPHA = 0.28f
    const val GLOW_TABBY_ALPHA = 0.26f
    const val GLOW_SYSTEM_ALPHA = 0.18f

    // -- Shape ----------------------------------------------------------------
    val avatarSize = 34.dp
    val avatarRadius = 11.dp

    // -- Type -----------------------------------------------------------------
    /** Uppercase meta label letter-spacing, e.g. category/account rows. */
    val metaTracking: TextUnit = 0.06.em
    val displayTracking: TextUnit = (-0.01).em
    val currencyTracking: TextUnit = 0.1.em

    val metaFontSize = 11.sp
    val currencyFontSize = 11.sp
    val titleFontSize = 21.sp
    val bodyFontSize = 13.sp

    val metaWeight = FontWeight.Medium
}

/** Uppercase, letter-spaced micro label used for meta rows and field labels. */
@Composable
fun MetaLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MMTheme.colors.textSecondary,
    maxLines: Int = 1,
) {
    Text(
        text = text.uppercase(),
        modifier = modifier,
        color = color,
        fontFamily = AppFonts.inter,
        fontWeight = ObsidianTokens.metaWeight,
        fontSize = ObsidianTokens.metaFontSize,
        letterSpacing = ObsidianTokens.metaTracking,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

package com.xemmy.mmbank.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp

/**
 * Initials shown on a [RowAvatar]: first letter of the first two words, or
 * the first two letters of a single word. Pure string logic — JVM-testable,
 * independent of the Compose rendering.
 */
fun avatarInitials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        words.isEmpty() -> "?"
        words.size == 1 -> words[0].take(2).uppercase()
        else -> (words[0].take(1) + words[1].take(1)).uppercase()
    }
}

/**
 * Ink for a brand tone: gold for Binance, teal for Tabby, the secondary text colour
 * for an account with no registered brand. Unlike [GlowPalette] these follow the
 * theme, and each stays readable on the avatar tile in every palette (ColorContrastTest).
 */
internal fun MMColors.brandInk(tone: GlowTone): Color = when (tone) {
    GlowTone.BINANCE_GOLD -> brandGold
    GlowTone.TABBY_TEAL -> brandTeal
    GlowTone.CREDIT_MINT -> moneyIn
    GlowTone.DEBIT_COPPER -> danger
    GlowTone.SYSTEM_SLATE -> textSecondary
}

/** Row avatar: a quiet tile with the name's initials in the brand's ink ([brandInk]). */
@Composable
fun RowAvatar(
    name: String,
    tone: GlowTone,
    modifier: Modifier = Modifier,
    size: Dp = ObsidianTokens.avatarSize,
) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(ObsidianTokens.avatarRadius))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            avatarInitials(name),
            color = MMTheme.colors.brandInk(tone),
            fontFamily = AppFonts.spaceGrotesk,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
        )
    }
}

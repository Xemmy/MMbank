package com.xemmy.mmbank.ui.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.motion.pressSquish
import com.xemmy.mmbank.ui.theme.MMTheme

/**
 * Card on the `surface` token with a 1dp hairline, medium shape and 16dp padding.
 * Pass [onClick] for the interactive variant (button role, clipped ripple) and
 * [tone] for the status variant (leading accent bar). [glow] paints a soft
 * radial wash of that colour from the top start corner (the Home hero uses
 * `MMColors.heroGlow()`).
 *
 * A card always takes the width it is offered (the whole row, or its share of a weighted
 * row). A card that shrinks to its text leaves a list with a ragged right edge.
 */
@Composable
fun MMCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    tone: MMTone? = null,
    contentPadding: PaddingValues = PaddingValues(MMSpacing.cardPadding),
    glow: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MMTheme.colors
    val cardColors = CardDefaults.cardColors(
        containerColor = colors.surface,
        contentColor = colors.textPrimary,
    )
    val border = BorderStroke(1.dp, colors.borderSubtle)
    val body: @Composable ColumnScope.() -> Unit = {
        // No IntrinsicSize here: a card may hold a lazy list or other subcomposing
        // layout, which throws when asked for intrinsic measurements. The accent bar
        // is drawn behind the content instead of being sized against it.
        val accent = tone?.let { colors.toneColor(it) }
        val barWidth = if (tone != null) MMSpacing.xs else 0.dp
        Column(
            Modifier
                .fillMaxWidth()
                .then(if (glow != null) Modifier.glowWash(glow) else Modifier)
                .then(
                    if (accent != null) {
                        Modifier.drawBehind {
                            // The bar sits at the start edge, so it moves to the right in Arabic.
                            val bar = barWidth.toPx()
                            val x = if (layoutDirection == LayoutDirection.Rtl) size.width - bar else 0f
                            drawRect(accent, topLeft = Offset(x, 0f), size = Size(bar, size.height))
                        }
                    } else {
                        Modifier
                    },
                )
                .padding(start = barWidth)
                .padding(contentPadding),
            content = content,
        )
    }
    if (onClick != null) {
        // Tappable cards squish a little while pressed (Motion Full).
        val interaction = remember { MutableInteractionSource() }
        Card(
            onClick = onClick,
            modifier = modifier.pressSquish(interaction),
            shape = MaterialTheme.shapes.medium,
            colors = cardColors,
            border = border,
            interactionSource = interaction,
            content = body,
        )
    } else {
        Card(
            modifier = modifier,
            shape = MaterialTheme.shapes.medium,
            colors = cardColors,
            border = border,
            content = body,
        )
    }
}

/**
 * Radial wash of [glow] anchored near the top start corner, fading to the same
 * colour at zero alpha (not [Color.Transparent], which fades through black and
 * leaves a dark fringe). Brushes are rebuilt only when the size changes.
 */
private fun Modifier.glowWash(glow: Color): Modifier = drawWithCache {
    val brush = Brush.radialGradient(
        colors = listOf(glow, glow.copy(alpha = 0f)),
        center = Offset(size.width * if (layoutDirection == LayoutDirection.Rtl) 0.88f else 0.12f, 0f),
        radius = size.maxDimension.coerceAtLeast(1f),
    )
    onDrawBehind { drawRect(brush) }
}

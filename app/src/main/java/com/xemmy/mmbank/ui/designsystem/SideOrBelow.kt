package com.xemmy.mmbank.ui.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import com.xemmy.mmbank.ui.theme.MMSpacing

/**
 * A name with its details ([start]) and an amount ([end]). They share a line while the name has
 * room; a long name next to a wide amount gets the whole line and the amount goes under it, instead
 * of the name being squeezed into a column a few letters wide.
 */
@Composable
fun SideOrBelow(
    start: @Composable () -> Unit,
    end: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
) {
    Layout(
        content = {
            Box { start() }
            Box { end() }
        },
        modifier = modifier.fillMaxWidth(),
    ) { (name, amount), constraints ->
        val gap = MMSpacing.sm.roundToPx()
        val width = constraints.maxWidth
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val amountPlaced = amount.measure(loose)
        val beside = sharesLine(width, amountPlaced.width, gap) { name.maxIntrinsicWidth(Constraints.Infinity) }
        if (beside) {
            val namePlaced = name.measure(loose.copy(maxWidth = (width - amountPlaced.width - gap).coerceAtLeast(0)))
            val height = maxOf(namePlaced.height, amountPlaced.height)
            layout(width, height) {
                namePlaced.placeRelative(0, verticalAlignment.align(namePlaced.height, height))
                amountPlaced.placeRelative(width - amountPlaced.width, verticalAlignment.align(amountPlaced.height, height))
            }
        } else {
            val namePlaced = name.measure(loose)
            val between = MMSpacing.xs.roundToPx()
            layout(width, namePlaced.height + between + amountPlaced.height) {
                namePlaced.placeRelative(0, 0)
                amountPlaced.placeRelative(width - amountPlaced.width, namePlaced.height + between)
            }
        }
    }
}

/** Beside each other when the amount leaves the name half the line, or the whole name fits anyway. */
internal fun sharesLine(width: Int, amountWidth: Int, gap: Int, nameNeeds: () -> Int): Boolean =
    amountWidth * 2 <= width || nameNeeds() + gap + amountWidth <= width

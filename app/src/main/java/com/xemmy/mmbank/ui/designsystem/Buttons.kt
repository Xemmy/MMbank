package com.xemmy.mmbank.ui.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.ui.theme.MMTheme

/** Material's opacity for the outline of something that can't be used right now. */
private const val DISABLED_OUTLINE_ALPHA = 0.38f

/**
 * The secondary button: accent text inside an outline that can be seen.
 *
 * Material's own takes its outline from the divider colour, which is meant to be barely
 * there: on a white card the button then reads as a line of text. This one uses the same
 * `borderControl` outline as switches, checkboxes and text fields.
 */
@Composable
fun MMOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val outline = if (enabled) {
        MMTheme.colors.borderControl
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_OUTLINE_ALPHA)
    }
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        border = BorderStroke(1.dp, outline),
        content = content,
    )
}

/** The room Material leaves on each side of a text button's label. */
private val TEXT_BUTTON_INSET = 12.dp

/**
 * A text button that stands under other text: its label starts exactly where that text starts.
 * Material's own keeps room around the label, so under a paragraph it looks indented.
 */
@Composable
fun MMTextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    TextButton(
        onClick = onClick,
        // Without a smaller minimum width, a short label is centred and drifts off the edge again.
        modifier = modifier.offset(x = -TEXT_BUTTON_INSET).defaultMinSize(minWidth = 1.dp),
        enabled = enabled,
    ) { Text(text) }
}

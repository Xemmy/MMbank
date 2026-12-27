package com.xemmy.mmbank.ui.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme

/**
 * Outline of a chip that can be tapped. Material draws it in the divider colour, which all but
 * disappears on the page in both themes.
 */
@Composable
private fun chipBorder(selected: Boolean = false): BorderStroke? =
    if (selected) null else BorderStroke(1.dp, MMTheme.colors.borderControl)

/** Selectable filter chip (checkbox semantics, at least 48dp touch target). */
@Composable
fun MMFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val colors = MMTheme.colors
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        leadingIcon = leadingIcon,
        shape = MaterialTheme.shapes.small,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Transparent,
            labelColor = colors.textSecondary,
            selectedContainerColor = colors.secondaryContainer,
            selectedLabelColor = colors.onSecondaryContainer,
            selectedLeadingIconColor = colors.onSecondaryContainer,
        ),
        border = chipBorder(selected),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics { role = Role.Checkbox },
    )
}

/** Icon-only [MMFilterChip]; [contentDescription] is what TalkBack reads. */
@Composable
fun MMIconFilterChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MMTheme.colors
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            androidx.compose.material3.Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.padding(vertical = 0.dp).size(20.dp),
            )
        },
        shape = MaterialTheme.shapes.small,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Transparent,
            labelColor = colors.textSecondary,
            selectedContainerColor = colors.secondaryContainer,
            selectedLabelColor = colors.onSecondaryContainer,
            selectedLeadingIconColor = colors.onSecondaryContainer,
        ),
        border = chipBorder(selected),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics {
                role = Role.Button
                this.contentDescription = contentDescription
            },
    )
}

/** Action chip: runs something, has no selected state. */
@Composable
fun MMAssistChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    /** Cut off with … rather than wrapping: a chip is one line high, so a long name would spill out of it. */
    singleLine: Boolean = false,
) {
    val colors = MMTheme.colors
    AssistChip(
        onClick = onClick,
        label = {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = if (singleLine) 1 else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = leadingIcon,
        shape = MaterialTheme.shapes.small,
        colors = AssistChipDefaults.assistChipColors(
            containerColor = Color.Transparent,
            labelColor = colors.textPrimary,
        ),
        border = chipBorder(),
        modifier = modifier.minimumInteractiveComponentSize(),
    )
}

/** Alpha of a tag's tinted background. */
const val TAG_CONTAINER_ALPHA = 0.16f

/** Non-interactive label such as "Pending" or "Transfer". */
@Composable
fun MMTag(
    text: String,
    modifier: Modifier = Modifier,
    tone: MMTone? = null,
) {
    val colors = MMTheme.colors
    val accent = if (tone != null) colors.toneColor(tone) else colors.textSecondary
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraSmall,
        color = accent.copy(alpha = TAG_CONTAINER_ALPHA),
        contentColor = accent,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = MMSpacing.sm, vertical = MMSpacing.xs),
        )
    }
}

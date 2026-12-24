package com.xemmy.mmbank.ui.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme

/**
 * Radio buttons, tick boxes and switches, always with their text: the whole row is the control, at
 * least a finger high, and TalkBack reads it as one ("Dining, not selected, radio button"). A bare
 * control beside a Text is a small target with no name, so screens don't use one (DesignLintTest).
 */
private val NO_SIDE_PADDING = PaddingValues(vertical = MMSpacing.sm)

/** One option of a single choice. */
@Composable
fun MMRadioRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    /** Shows what the option looks like, e.g. its colour. */
    trailing: (@Composable () -> Unit)? = null,
) = ChoiceRow(
    label = label,
    supporting = supporting,
    contentPadding = NO_SIDE_PADDING,
    modifier = modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    leading = { RadioButton(selected = selected, onClick = null) },
    trailing = trailing,
)

/** One tick box of a list, or a single "also do this". */
@Composable
fun MMCheckRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
) = ChoiceRow(
    label = label,
    supporting = supporting,
    contentPadding = NO_SIDE_PADDING,
    modifier = modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange),
    leading = { Checkbox(checked = checked, onCheckedChange = null) },
)

/** Something that is on or off at once, without a Save. */
@Composable
fun MMSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    enabled: Boolean = true,
    contentPadding: PaddingValues = NO_SIDE_PADDING,
) = ChoiceRow(
    label = label,
    supporting = supporting,
    contentPadding = contentPadding,
    modifier = modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
    trailing = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
)

@Composable
private fun ChoiceRow(
    label: String,
    supporting: String?,
    contentPadding: PaddingValues,
    modifier: Modifier,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.heightIn(min = 48.dp).padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(MMSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = MMTheme.colors.textPrimary)
            if (supporting != null) {
                Text(supporting, style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.textSecondary)
            }
        }
        trailing?.invoke()
    }
}

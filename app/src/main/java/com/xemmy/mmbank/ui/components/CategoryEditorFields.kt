package com.xemmy.mmbank.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import com.xemmy.mmbank.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.domain.advice.SpendKind
import com.xemmy.mmbank.domain.advice.SpendKindResolver
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.parseMoneyInput
import com.xemmy.mmbank.ui.designsystem.sanitizeMoneyInput
import com.xemmy.mmbank.ui.util.stringResource
import java.math.BigDecimal

/** Hoisted state for [CategoryEditorFields] -- shared by [CategoryEditorDialog] and [CategoryPickerBottomSheet]'s create form. */
data class CategoryEditorFormState(
    val name: String = "",
    val icon: String = PRESET_ICONS.first(),
    val colorHex: String = PRESET_COLORS.first(),
    val monthlyCapText: String = "",
    val parent: Category? = null,
    /** The user's own pick of need or want; null = Auto (decided from the name). */
    val spendKind: SpendKind? = null,
)

/** Blank name, or a non-blank cap that fails to parse as a number. */
fun CategoryEditorFormState.isValid(): Boolean {
    val cap = monthlyCapText.trim()
    val capValid = cap.isBlank() || parseMoneyInput(cap) != null
    return name.isNotBlank() && capValid
}

/** Parses [CategoryEditorFormState.monthlyCapText] ("1,500", Arabic digits too); null when blank or unparseable. */
fun CategoryEditorFormState.capValue(): BigDecimal? = parseMoneyInput(monthlyCapText)

/**
 * The full category name/icon/color/cap/parent form, as a group of fields
 * over hoisted [state] -- embeddable directly in any dialog's `text` slot.
 */
@Composable
fun CategoryEditorFields(
    state: CategoryEditorFormState,
    onStateChange: (CategoryEditorFormState) -> Unit,
    currency: String,
    /** Categories this one can be filed under. */
    candidateParents: List<Category>,
    /** Show the "Counts as" Need / Want / Auto row; only the category editor stores it. */
    showSpendKind: Boolean = false,
) {
    var parentMenuOpen by remember { mutableStateOf(false) }
    val capValue = state.capValue()
    val capValid = state.monthlyCapText.isBlank() || capValue != null

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = state.name,
            onValueChange = { onStateChange(state.copy(name = it)) },
            label = { Text(stringResource(R.string.categories_and_people_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Text(stringResource(R.string.goals_icon), style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.height(6.dp))
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PRESET_ICONS.forEach { emoji ->
                val selected = emoji == state.icon
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        )
                        .clickable { onStateChange(state.copy(icon = emoji)) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(emoji, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = state.icon,
            onValueChange = { onStateChange(state.copy(icon = it)) },
            label = { Text(stringResource(R.string.category_type_emoji)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Text(stringResource(R.string.accounts_colour), style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.height(6.dp))
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PRESET_COLORS.forEach { hex ->
                val selected = hex == state.colorHex
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(categoryColor(hex))
                        .clickable { onStateChange(state.copy(colorHex = hex)) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = stringResource(R.string.cd_selected),
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        if (showSpendKind) {
            val suggested = SpendKindResolver.fromName(state.name)
                ?: state.parent?.let { SpendKindResolver.fromName(it.name) }
            Text(stringResource(R.string.category_counts_as), style = MaterialTheme.typography.labelMedium)
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MMFilterChip(
                    label = suggested?.let { stringResource(R.string.category_kind_auto_as, spendKindLabel(it)) } ?: stringResource(R.string.category_kind_auto),
                    selected = state.spendKind == null,
                    onClick = { onStateChange(state.copy(spendKind = null)) },
                )
                MMFilterChip(
                    label = spendKindLabel(SpendKind.NEED),
                    selected = state.spendKind == SpendKind.NEED,
                    onClick = { onStateChange(state.copy(spendKind = SpendKind.NEED)) },
                )
                MMFilterChip(
                    label = spendKindLabel(SpendKind.WANT),
                    selected = state.spendKind == SpendKind.WANT,
                    onClick = { onStateChange(state.copy(spendKind = SpendKind.WANT)) },
                )
            }
            Text(
                stringResource(R.string.category_kind_about),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        OutlinedTextField(
            value = state.monthlyCapText,
            onValueChange = { input -> onStateChange(state.copy(monthlyCapText = sanitizeMoneyInput(input))) },
            label = { Text(stringResource(R.string.category_monthly_cap, currency)) },
            supportingText = { Text(stringResource(R.string.category_monthly_cap_about, "80%")) },
            singleLine = true,
            isError = !capValid,
            modifier = Modifier.fillMaxWidth(),
        )

        Box {
            MMCard(Modifier.fillMaxWidth(), onClick = { parentMenuOpen = true }, contentPadding = PaddingValues(0.dp)) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        state.parent?.let { stringResource(R.string.category_parent, "${it.icon} ${it.name}") } ?: stringResource(R.string.category_no_parent),
                        modifier = Modifier.weight(1f),
                    )
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = stringResource(R.string.cd_choose_parent_category))
                }
            }
            DropdownMenu(expanded = parentMenuOpen, onDismissRequest = { parentMenuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.category_no_parent)) },
                    onClick = { onStateChange(state.copy(parent = null)); parentMenuOpen = false },
                )
                candidateParents.forEach { option ->
                    DropdownMenuItem(
                        text = { Text("${option.icon} ${option.name}") },
                        onClick = { onStateChange(state.copy(parent = option)); parentMenuOpen = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun spendKindLabel(kind: SpendKind): String =
    stringResource(if (kind == SpendKind.NEED) R.string.category_kind_need else R.string.category_kind_want)

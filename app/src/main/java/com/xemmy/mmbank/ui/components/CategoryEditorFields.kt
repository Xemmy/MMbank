package com.xemmy.mmbank.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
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
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.domain.advice.SpendKind
import com.xemmy.mmbank.domain.advice.SpendKindResolver
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.MMKeyboard
import com.xemmy.mmbank.ui.designsystem.MoneyField
import com.xemmy.mmbank.ui.designsystem.parseMoneyInput
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.EmojiInput
import java.math.BigDecimal

/** Hoisted state for [CategoryEditorFields] -- shared by [CategoryEditorDialog] and [CategoryPickerBottomSheet]'s create form. */
data class CategoryEditorFormState(
    val name: String = "",
    val icon: String = PRESET_ICONS.first(),
    val colorHex: String = PRESET_COLORS.first(),
    val monthlyCapText: String = "",
    val parentId: Long? = null,
    /** The user's own pick of need or want; null = Auto (decided from the name). */
    val spendKind: SpendKind? = null,
) : java.io.Serializable // so what is typed is still there after Android closed the app in the background

/** Blank name, or a non-blank cap that fails to parse as a number. */
fun CategoryEditorFormState.isValid(): Boolean {
    val cap = monthlyCapText.trim()
    val capValid = cap.isBlank() || (capValue()?.signum() ?: 0) > 0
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
    val parent = candidateParents.firstOrNull { it.id == state.parentId }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        OutlinedTextField(
            value = state.name,
            onValueChange = { onStateChange(state.copy(name = it)) },
            label = { Text(stringResource(R.string.categories_and_people_name)) },
            singleLine = true,
            keyboardOptions = MMKeyboard.Name,
            modifier = Modifier.fillMaxWidth(),
        )

        Labelled(stringResource(R.string.goals_icon)) {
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
                            .selectable(selected = selected, role = Role.RadioButton, onClick = { onStateChange(state.copy(icon = emoji)) }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(emoji, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        OutlinedTextField(
            value = state.icon,
            onValueChange = { onStateChange(state.copy(icon = EmojiInput.lastSymbol(it))) },
            label = { Text(stringResource(R.string.category_type_emoji)) },
            singleLine = true,
            keyboardOptions = MMKeyboard.Name,
            modifier = Modifier.fillMaxWidth(),
        )

        Labelled(stringResource(R.string.accounts_colour)) {
            ColourSwatches(isSelected = { it == state.colorHex }, onSelect = { onStateChange(state.copy(colorHex = it)) })
        }

        if (showSpendKind) {
            val suggested = SpendKindResolver.fromName(state.name)
                ?: parent?.let { SpendKindResolver.fromName(it.name) }
            Labelled(stringResource(R.string.category_counts_as)) {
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
        }

        MoneyField(
            value = state.monthlyCapText,
            onValueChange = { onStateChange(state.copy(monthlyCapText = it)) },
            label = stringResource(R.string.category_monthly_cap, currency),
            supporting = stringResource(R.string.category_monthly_cap_about, "80%"),
            imeAction = ImeAction.Done,
        )

        Box {
            MMCard(Modifier.fillMaxWidth(), onClick = { parentMenuOpen = true }, contentPadding = PaddingValues(0.dp)) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        parent?.let { stringResource(R.string.category_parent, "${it.icon} ${it.name}") } ?: stringResource(R.string.category_no_parent),
                        modifier = Modifier.weight(1f),
                    )
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = stringResource(R.string.cd_choose_parent_category))
                }
            }
            DropdownMenu(expanded = parentMenuOpen, onDismissRequest = { parentMenuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.category_no_parent)) },
                    onClick = { onStateChange(state.copy(parentId = null)); parentMenuOpen = false },
                )
                candidateParents.forEach { option ->
                    DropdownMenuItem(
                        text = { Text("${option.icon} ${option.name}") },
                        onClick = { onStateChange(state.copy(parentId = option.id)); parentMenuOpen = false },
                    )
                }
            }
        }
    }
}

/** A label and, close under it, what it names. */
@Composable
private fun Labelled(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        content()
    }
}

@Composable
private fun spendKindLabel(kind: SpendKind): String =
    stringResource(if (kind == SpendKind.NEED) R.string.category_kind_need else R.string.category_kind_want)

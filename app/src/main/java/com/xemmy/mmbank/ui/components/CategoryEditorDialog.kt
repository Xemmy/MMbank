package com.xemmy.mmbank.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.xemmy.mmbank.R
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.ui.util.stringResource
import java.math.BigDecimal

/**
 * Full create/edit form for a [Category], as a standalone dialog. Null
 * [initial] means create (fields start blank/defaulted); non-null means edit
 * (fields seeded from it).
 */
@Composable
fun CategoryEditorDialog(
    initial: Category?,
    currency: String,
    /** Every known category, for computing which ones are valid parents. */
    allCategories: List<Category>,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        icon: String,
        colorHex: String,
        monthlyCap: BigDecimal?,
        parentCategoryId: Long?,
        spendKind: com.xemmy.mmbank.domain.advice.SpendKind?,
    ) -> Unit,
) {
    // Two levels only: no third level and no loop (see CategoryHierarchy.validParents).
    val candidateParents = remember(allCategories, initial) {
        com.xemmy.mmbank.domain.budget.CategoryHierarchy.validParents(allCategories, initial?.id)
    }

    var state by remember(initial) {
        mutableStateOf(
            CategoryEditorFormState(
                name = initial?.name.orEmpty(),
                icon = initial?.icon ?: PRESET_ICONS.first(),
                colorHex = initial?.colorHex ?: PRESET_COLORS.first(),
                monthlyCapText = initial?.monthlyCap?.toPlainString().orEmpty(),
                parent = candidateParents.find { it.id == initial?.parentCategoryId },
                spendKind = initial?.spendKind,
            ),
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) stringResource(R.string.cd_new_category) else stringResource(R.string.cd_edit_category), style = MaterialTheme.typography.titleLarge) },
        text = {
            // The form is taller than most dialogs: scroll it so the Parent box and the rest stay reachable.
            Column(Modifier.verticalScroll(rememberScrollState())) {
                CategoryEditorFields(
                    state = state,
                    onStateChange = { state = it },
                    currency = currency,
                    candidateParents = candidateParents,
                    showSpendKind = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = state.isValid(),
                onClick = {
                    onSave(
                        state.name.trim(),
                        state.icon.trim().ifBlank { "🏷️" },
                        state.colorHex.trim(),
                        state.capValue(),
                        state.parent?.id,
                        state.spendKind,
                    )
                },
            ) { Text(stringResource(R.string.preferences_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

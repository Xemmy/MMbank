package com.xemmy.mmbank.ui.screens.review

import androidx.compose.foundation.layout.PaddingValues
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.domain.categorize.BacklogSorter
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.components.CategoryPickerBottomSheet
import com.xemmy.mmbank.ui.designsystem.MMButtonRow
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.designsystem.MoneyText
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource

/**
 * "Sort with the shop list": the payments waiting for a category, grouped by shop, each with the
 * category the shop list suggests. Accept a shop, change its category, or accept them all. The
 * same screen is the empty state once everything the list can place is filed.
 */
@Composable
fun SortBacklogScreen(
    onBack: () -> Unit,
    onOpenCoverage: () -> Unit = {},
    viewModel: SortBacklogViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var changing by remember { mutableStateOf<BacklogSorter.Group?>(null) }
    val plan = state.plan
    val say = rememberSay()

    MMScaffold(title = stringResource(R.string.sort_backlog_sort_with_the_shop_list), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = MMSpacing.gutter, end = MMSpacing.gutter, top = MMSpacing.sm, bottom = MMSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(MMSpacing.md),
        ) {
            item(key = "summary") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        summaryLine(plan, say),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (plan.groups.size > 1) {
                        Button(onClick = viewModel::acceptAll, modifier = Modifier.fillMaxWidth()) {
                            Text(pluralStringResource(R.plurals.sort_backlog_accept_all, plan.placedRows, plan.placedRows))
                        }
                    }
                }
            }
            items(plan.groups, key = { it.merchantKey + "|" + it.type.name }) { group ->
                GroupCard(
                    group = group,
                    currency = state.defaultCurrency,
                    onAccept = { viewModel.accept(group) },
                    onChange = { changing = group },
                )
            }
            item(key = "coverage") {
                TextButton(onClick = onOpenCoverage) { Text(stringResource(R.string.sort_backlog_how_well_is_sorting_working)) }
            }
            if (plan.unplacedRows > 0 || plan.heldBackRows > 0) {
                item(key = "footer") {
                    Text(
                        footerLine(plan, say),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    changing?.let { group ->
        CategoryPickerBottomSheet(
            categories = state.categories,
            currency = state.defaultCurrency,
            onSelect = { category ->
                viewModel.accept(group, category.id)
                changing = null
            },
            onCreateNew = { name, colorHex, icon, cap, parentId ->
                viewModel.createAndAccept(group, name, colorHex, icon, cap, parentId)
                changing = null
            },
            onDismiss = { changing = null },
        )
    }
}

@Composable
private fun GroupCard(
    group: BacklogSorter.Group,
    currency: String,
    onAccept: () -> Unit,
    onChange: () -> Unit,
) {
    MMCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(BacklogSorter.title(group), style = MaterialTheme.typography.titleMedium)
            Text(
                joinText(listOf(shopTypeLabel(group.type, rememberSay()), group.categoryName)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // One total only when every payment is in one currency; two currencies are never added.
            group.totals.entries.singleOrNull()?.let { (code, total) ->
                MoneyText(
                    amount = total.toDouble(),
                    currencyCode = code.ifBlank { currency },
                    kind = TransactionKind.SPEND,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            MMButtonRow {
                MMOutlinedButton(onClick = onChange) { Text(stringResource(R.string.sort_backlog_change)) }
                Button(onClick = onAccept) { Text(stringResource(R.string.sort_backlog_accept)) }
            }
        }
    }
}

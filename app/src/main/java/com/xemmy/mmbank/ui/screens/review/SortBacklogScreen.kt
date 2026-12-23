package com.xemmy.mmbank.ui.screens.review

import androidx.compose.foundation.layout.PaddingValues
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.domain.categorize.BacklogSorter
import com.xemmy.mmbank.domain.categorize.label
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.components.CategoryPickerBottomSheet
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.designsystem.MoneyText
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

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
            }
            Text(stringResource(R.string.sort_backlog_sort_with_the_shop_list), style = MaterialTheme.typography.titleLarge)
        }

        LazyColumn(
            modifier = Modifier.weight(1f).padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "summary") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        summaryLine(plan),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (plan.groups.size > 1) {
                        Button(onClick = viewModel::acceptAll, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.sort_backlog_screen_accept_all_payments, plan.placedRows))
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
                        footerLine(plan),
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
    MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(BacklogSorter.title(group), style = MaterialTheme.typography.titleMedium)
            Text(
                "${group.type.label} \u2192 ${group.categoryName}",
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MMOutlinedButton(onClick = onChange) { Text(stringResource(R.string.sort_backlog_change)) }
                Button(onClick = onAccept) { Text(stringResource(R.string.sort_backlog_accept)) }
            }
        }
    }
}

internal fun summaryLine(plan: BacklogSorter.Plan): String = when {
    plan.groups.isEmpty() && plan.unplacedRows == 0 && plan.heldBackRows == 0 ->
        "Nothing is waiting for a category."
    plan.groups.isEmpty() ->
        "The shop list can't place any of the waiting payments."
    else -> {
        val shops = if (plan.groups.size == 1) "1 shop" else "${plan.groups.size} shops"
        val rows = if (plan.placedRows == 1) "1 payment" else "${plan.placedRows} payments"
        "$rows from $shops can be sorted. Accepting a shop also files its future payments the same way. You can change any category later."
    }
}

internal fun footerLine(plan: BacklogSorter.Plan): String {
    val parts = ArrayList<String>()
    if (plan.unplacedRows > 0) parts += "${plan.unplacedRows} not recognised (they stay in To review)"
    if (plan.heldBackRows > 0) parts += "${plan.heldBackRows} left alone (Pay Later splits and closed months)"
    return parts.joinToString("; ") + "."
}

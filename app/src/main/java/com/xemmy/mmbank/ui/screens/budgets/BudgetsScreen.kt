package com.xemmy.mmbank.ui.screens.budgets

import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.domain.budget.BudgetListBuilder
import com.xemmy.mmbank.domain.budget.BudgetListRow
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.ListRow
import com.xemmy.mmbank.ui.designsystem.MMBottomSheet
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.designsystem.MMProgressBar
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.AmountInput
import java.math.BigDecimal

/** The list of everything you can budget: tap **Set** next to a category and type a number. */
@Composable
fun BudgetsScreen(
    onBack: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenUncategorized: () -> Unit,
    viewModel: BudgetsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hidden by viewModel.hideBalances.collectAsStateWithLifecycle()
    var showAll by remember { mutableStateOf(false) }
    var editingOverall by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<BudgetListRow?>(null) }
    val shown = if (showAll) state.rows else state.rows.take(BudgetListBuilder.TOP_COUNT)

    MMScaffold(title = stringResource(R.string.plan_entry_budgets), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "overall") {
                BudgetLine(
                    title = stringResource(R.string.budgets_all_spending),
                    subtitle = stringResource(R.string.budgets_all_spending_about),
                    spent = state.overallSpent,
                    cap = state.overallBudget.takeIf { it > 0.0 },
                    currency = state.currency,
                    hidden = hidden,
                    onClick = { editingOverall = true },
                )
            }
            if (state.loaded && state.rows.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.budgets_nothing_yet),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MMTheme.colors.textSecondary,
                    )
                }
            }
            items(shown, key = { "budget_${it.category.id}" }) { row ->
                BudgetLine(
                    title = "${row.category.icon} ${row.category.name}",
                    subtitle = null,
                    spent = row.spent.toDouble(),
                    cap = row.cap?.toDouble(),
                    currency = state.currency,
                    hidden = hidden,
                    onClick = { editing = row },
                )
            }
            if (!showAll && state.rows.size > BudgetListBuilder.TOP_COUNT) {
                item { TextButton(onClick = { showAll = true }) { Text(stringResource(R.string.budgets_screen_all_categories, state.rows.size)) } }
            }
            // Spend on rows with no category is in no line above but is part of "All": show it, so
            // the lines add up, and let a tap go and sort those rows.
            if (state.uncategorizedSpent > 0.0) {
                item(key = "no_category") {
                    UncategorizedLine(spent = state.uncategorizedSpent, currency = state.currency, hidden = hidden, onClick = onOpenUncategorized)
                }
            }
            item {
                TextButton(onClick = onOpenCategories) { Text(stringResource(R.string.budgets_edit_categories)) }
            }
        }
    }

    if (editingOverall) {
        CapSheet(
            title = stringResource(R.string.budgets_all_spending),
            hint = null,
            current = state.overallBudget.takeIf { it > 0.0 }?.let { BigDecimal.valueOf(it) },
            currency = state.currency,
            onDismiss = { editingOverall = false },
            onSave = { viewModel.setOverall(it?.toDouble() ?: 0.0); editingOverall = false },
        )
    }
    val say = rememberSay()
    editing?.let { row ->
        CapSheet(
            title = row.category.name,
            hint = BudgetListBuilder.suggestedCap(row)?.let { suggestion ->
                val basis = if (row.monthlyAverage.signum() > 0) row.monthlyAverage else row.spent
                capHint(basis, suggestion, state.currency, hidden, say)
            },
            current = row.cap,
            currency = state.currency,
            onDismiss = { editing = null },
            onSave = { viewModel.setCap(row.category, it); editing = null },
        )
    }
}

/** Hide balances masks every amount here and draws the bar empty (see [budgetLineText]). */
@Composable
private fun BudgetLine(title: String, subtitle: String?, spent: Double, cap: Double?, currency: String, hidden: Boolean, onClick: () -> Unit) {
    val text = budgetLineText(spent, cap, currency, hidden, rememberSay())
    MMCard(Modifier.fillMaxWidth(), onClick = onClick, contentPadding = PaddingValues(vertical = MMSpacing.xs)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ListRow(
                title = title,
                subtitle = subtitle ?: text.spentSubtitle,
                trailing = {
                    if (text.capLabel == null) {
                        Text(stringResource(R.string.budgets_set), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    } else {
                        Text(text.capLabel, style = MaterialTheme.typography.bodyMedium, color = MMTheme.colors.textPrimary)
                    }
                },
            )
            if (text.barFraction != null) {
                // While hidden the empty bar would read as "0%" to TalkBack: say nothing instead.
                val barSemantics = if (hidden) Modifier.clearAndSetSemantics {} else Modifier
                MMProgressBar(fraction = text.barFraction, modifier = Modifier.padding(horizontal = 16.dp).height(6.dp).then(barSemantics))
            }
            if (text.statusLabel != null) {
                Text(
                    text.statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MMTheme.colors.textSecondary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                )
            }
        }
    }
}

/** Read-only: spend with no category has no cap to set; tapping opens the queue that gives it one. */
@Composable
private fun UncategorizedLine(spent: Double, currency: String, hidden: Boolean, onClick: () -> Unit) {
    MMCard(Modifier.fillMaxWidth(), onClick = onClick, contentPadding = PaddingValues(vertical = MMSpacing.xs)) {
        ListRow(
            title = "\uD83C\uDFF7\uFE0F " + stringResource(R.string.budgets_no_category),
            subtitle = stringResource(R.string.budgets_no_category_about, moneyLabel(spent, currency, hidden)),
            trailing = {
                Text(stringResource(R.string.budgets_sort), style = MaterialTheme.typography.bodyMedium, color = MMTheme.colors.textPrimary)
            },
        )
    }
}

@Composable
private fun CapSheet(
    title: String,
    hint: CapHint?,
    current: BigDecimal?,
    currency: String,
    onDismiss: () -> Unit,
    onSave: (BigDecimal?) -> Unit,
) {
    var text by remember { mutableStateOf(current?.stripTrailingZeros()?.toPlainString() ?: "") }
    val value = AmountInput.parse(text)
    MMBottomSheet(onDismiss = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.budgets_screen_budget_for, title), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.budgets_screen_monthly_amount, currency)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = text.isNotBlank() && value == null,
                modifier = Modifier.fillMaxWidth(),
            )
            if (hint != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(hint.message, style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.textSecondary, modifier = Modifier.weight(1f))
                    TextButton(onClick = { text = hint.suggestion.toPlainString() }) { Text(hint.buttonLabel) }
                }
            }
            Button(enabled = value != null && value.signum() > 0, onClick = { onSave(value) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.preferences_save)) }
            if (current != null) {
                MMOutlinedButton(onClick = { onSave(null) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.budgets_remove_budget)) }
            }
        }
    }
}

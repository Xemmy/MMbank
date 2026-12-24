package com.xemmy.mmbank.ui.screens.accounts

import com.xemmy.mmbank.domain.account.AccountChangeWording
import com.xemmy.mmbank.ui.util.Say

import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.kept
import com.xemmy.mmbank.ui.util.kindLabel
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.account.AccountTimeline
import com.xemmy.mmbank.domain.ai.TransactionRetentionPlanner
import com.xemmy.mmbank.domain.ledger.DriftWindow
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.SideOrBelow
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.theme.MetaLabel
import com.xemmy.mmbank.ui.util.AMOUNT_MASK
import com.xemmy.mmbank.ui.util.stringResource
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

data class AccountHistoryUiState(
    val account: Account? = null,
    val result: AccountTimeline.Result? = null,
    val filter: AccountTimeline.Filter = AccountTimeline.Filter.ALL,
    val loaded: Boolean = false,
    /** Opened from "See what changed": the difference to explain (null window = nothing to explain now). */
    val driftRequested: Boolean = false,
    val driftWindow: DriftWindow.Window? = null,
    val driftSummary: DriftWindow.Summary? = null,
)

/** One account's transactions and change log, merged; see [AccountTimeline]. */
class AccountHistoryViewModel(
    savedStateHandle: SavedStateHandle,
    container: AppContainer,
) : ViewModel() {

    private val accountId: Long = savedStateHandle.get<Long>("accountId") ?: -1L
    private val driftRequested: Boolean = savedStateHandle.get<Boolean>("drift") ?: false
    private val retentionMonths = container.preferences.transactionRetentionMonths

    private val filter = savedStateHandle.kept("filter", AccountTimeline.Filter.ALL)

    val hideBalances: StateFlow<Boolean> = container.hideBalances

    val uiState: StateFlow<AccountHistoryUiState> = combine(
        container.accountRepository.observeActive(),
        container.accountRepository.observeArchived(),
        container.transactionRepository.observeTransactions(),
        container.accountRepository.observeChanges(accountId),
        filter,
    ) { active, archived, transactions, changes, selected ->
        val account = (active + archived).firstOrNull { it.id == accountId }
        val now = System.currentTimeMillis()
        val window = if (driftRequested && account != null) {
            DriftWindow.find(
                account,
                transactions,
                if (retentionMonths > 0) TransactionRetentionPlanner.cutoffMillis(now, retentionMonths) else null,
            )
        } else {
            null
        }
        val built = account?.let { AccountTimeline.build(it, transactions, changes, selected) }
        AccountHistoryUiState(
            account = account,
            result = if (built != null && window != null) AccountTimeline.restrictTo(built, window) else built,
            filter = selected,
            loaded = true,
            driftRequested = driftRequested,
            driftWindow = window,
            driftSummary = window?.let { DriftWindow.summarize(it, transactions, changes) },
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountHistoryUiState())

    fun setFilter(value: AccountTimeline.Filter) {
        filter.value = value
    }
}

/**
 * "+12.00" / "−12.00", or just the mask while balances are hidden -- a sign
 * alone would leak whether money came or went. [format] renders the magnitude.
 */
internal fun signedMoney(amount: BigDecimal, hidden: Boolean, format: (BigDecimal) -> String): String =
    if (hidden) AMOUNT_MASK else (if (amount.signum() < 0) "−" else "+") + format(amount.abs())

/** A change line's old -> new values, masked while hidden when they carry amounts. */
internal fun valuesLabel(
    from: String?,
    to: String?,
    sensitive: Boolean,
    hidden: Boolean,
    money: (BigDecimal) -> String = { it.toPlainString() },
): String? {
    // Amounts are stored as plain numbers ("0", "1250.5"): a bare 0 under "Account created" says nothing.
    fun shown(value: String?) = value?.let { v -> v.takeIf { sensitive }?.toBigDecimalOrNull()?.let(money) ?: v }
    return when {
        from == null && to == null -> null
        sensitive && hidden -> AMOUNT_MASK
        from != null && to != null -> "${shown(from)} → ${shown(to)}"
        to != null -> shown(to)
        else -> shown(from)
    }
}

@Composable
fun AccountHistoryScreen(
    onBack: () -> Unit,
    viewModel: AccountHistoryViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hidden by viewModel.hideBalances.collectAsStateWithLifecycle()
    val account = state.account
    val result = state.result

    MMScaffold(title = stringResource(R.string.accounts_history), onBack = onBack) { padding ->
        if (account == null || result == null) {
            Box(Modifier.fillMaxSize().padding(padding).padding(MMSpacing.xl), contentAlignment = Alignment.TopCenter) {
                Text(
                    if (state.loaded) stringResource(R.string.accounts_this_account_no_longer_exists) else stringResource(R.string.cash_flow_detail_loading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MMTheme.colors.textSecondary,
                )
            }
            return@MMScaffold
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = MMSpacing.gutter, end = MMSpacing.gutter, top = MMSpacing.sm, bottom = MMSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(MMSpacing.sm),
        ) {
            if (state.driftRequested) {
                item(key = "drift") { DriftBanner(state.driftWindow, state.driftSummary, hidden) }
            }
            item(key = "summary") { SummaryCard(account.name, result, hidden) }
            // Narrowed to the drift window, the filters would only confuse; they come back on the full history.
            if (state.driftWindow == null) {
                item(key = "filters") { FilterRow(selected = state.filter, onSelect = viewModel::setFilter) }
            }
            if (result.items.isEmpty()) {
                item(key = "empty") {
                    Text(
                        emptyMessage(state.filter, result.changeCount, rememberSay()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MMTheme.colors.textSecondary,
                        modifier = Modifier.padding(vertical = MMSpacing.lg),
                    )
                }
            }
            items(result.items, key = { it.key }) { item ->
                when (item) {
                    is AccountTimeline.ChangeItem -> ChangeRow(item, result.currencyCode, hidden)
                    is AccountTimeline.TransactionItem -> TransactionRow(item, result.currencyCode, hidden)
                }
            }
        }
    }
}

internal fun emptyMessage(filter: AccountTimeline.Filter, changeCount: Int, say: Say = Say.English): String = when {
    filter == AccountTimeline.Filter.ALL ->
        say("accounts_history_empty_all", "Nothing here yet. Transactions on this account, and every change to it, appear in this list.")
    changeCount == 0 ->
        say("accounts_history_empty_changes", "No changes recorded yet. From now on, anything that moves this balance (edits, moves, deletions, adjustments) is logged here. Earlier changes weren't recorded.")
    else -> say("accounts_history_empty_filter", "Nothing under this filter.")
}

internal fun filterLabel(filter: AccountTimeline.Filter, say: Say = Say.English): String = when (filter) {
    AccountTimeline.Filter.ALL -> say("accounts_history_filter_all", "Everything")
    AccountTimeline.Filter.BALANCE -> say("accounts_history_filter_balance", "Balance changes")
    AccountTimeline.Filter.EDITS -> say("accounts_history_filter_edits", "Edits")
}

@Composable
private fun SummaryCard(accountName: String, result: AccountTimeline.Result, hidden: Boolean) {
    MMCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MetaLabel(joinText(listOf(accountName, stringResource(R.string.accounts_balance))), maxLines = 2)
            Text(
                (if (result.mixedCurrency) "≈ " else "") + moneyLabel(result.currentBalance, result.currencyCode, hidden),
                style = MaterialTheme.typography.titleLarge,
                color = MMTheme.colors.textPrimary,
            )
            Text(
                stringResource(R.string.accounts_opening_balance_then_every_transaction_b, moneyLabel(result.openingBalance, result.currencyCode, hidden)),
                style = MaterialTheme.typography.bodySmall,
                color = MMTheme.colors.textSecondary,
            )
            if (result.mixedCurrency) {
                Text(
                    stringResource(R.string.accounts_some_transactions_are_in_another_currenc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
            }
        }
    }
}

/** Says what the list below is narrowed to: when the books and the bank's balance parted ways. */
@Composable
private fun DriftBanner(window: DriftWindow.Window?, summary: DriftWindow.Summary?, hidden: Boolean) {
    val say = rememberSay()
    val dates = rememberDateText()
    MMCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MetaLabel(stringResource(R.string.accounts_what_changed))
            Text(
                if (window == null || summary == null) {
                    stringResource(R.string.accounts_no_difference_to_explain_right_now_the_b)
                } else {
                    DriftWindow.describe(
                        window = window,
                        summary = summary,
                        hidden = hidden,
                        money = { v, c -> moneyLabel(v, c, hidden) },
                        date = { dates.dateTime(it) },
                        say = say,
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MMTheme.colors.textPrimary,
            )
            if (window != null) {
                Text(
                    stringResource(R.string.accounts_showing_only_what_could_explain_it_edits),
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterRow(selected: AccountTimeline.Filter, onSelect: (AccountTimeline.Filter) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm),
    ) {
        AccountTimeline.Filter.entries.forEach { f ->
            MMFilterChip(label = filterLabel(f, rememberSay()), selected = f == selected, onClick = { onSelect(f) })
        }
    }
}

@Composable
private fun ChangeRow(item: AccountTimeline.ChangeItem, currencyCode: String, hidden: Boolean) {
    val line = AccountChangeWording.line(item.change, item.count, rememberSay())
    MMCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(line.headline, style = MaterialTheme.typography.titleSmall, color = MMTheme.colors.textPrimary)
                valuesLabel(line.from, line.to, line.sensitive, hidden) { moneyLabel(it, currencyCode, hidden) }?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MMTheme.colors.textPrimary)
                }
                line.extra?.takeIf { !(line.sensitive && hidden) }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.textSecondary)
                }
                Text(
                    stringResource(R.string.accounts_by, rememberDateText().dateTime(item.timestampMillis), line.by),
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
            }
            // A change that moved nothing (an account opened at zero) has no figure to show.
            item.delta?.takeIf { it.signum() != 0 }?.let { d ->
                Text(
                    signedMoney(d, hidden) { moneyLabel(it, currencyCode, hidden) },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (hidden || d.signum() <= 0) MMTheme.colors.textPrimary else MMTheme.colors.moneyIn,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun TransactionRow(item: AccountTimeline.TransactionItem, currencyCode: String, hidden: Boolean) {
    val tx = item.transaction
    MMCard(Modifier.fillMaxWidth()) {
        SideOrBelow(verticalAlignment = Alignment.Top, start = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    tx.merchant?.takeIf { it.isNotBlank() } ?: kindLabel(tx.kind),
                    style = MaterialTheme.typography.titleSmall,
                    color = MMTheme.colors.textPrimary,
                )
                Text(
                    joinText(listOf(rememberDateText().dateTime(tx.timestampMillis), kindLabel(tx.kind))),
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
            }
        }, end = {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    signedMoney(item.delta, hidden) { moneyLabel(it, tx.currencyCode, hidden) },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (hidden || tx.direction == TransactionDirection.DEBIT) MMTheme.colors.textPrimary else MMTheme.colors.moneyIn,
                )
                Text(
                    stringResource(R.string.accounts_balance_2, moneyLabel(item.balanceAfter, currencyCode, hidden)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
            }
        })
    }
}

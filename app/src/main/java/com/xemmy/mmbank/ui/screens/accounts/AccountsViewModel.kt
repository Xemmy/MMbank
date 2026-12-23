package com.xemmy.mmbank.ui.screens.accounts

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.SpendingCategory
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.parser.BankDetailsParser
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.theme.GlassDialogBackdrop
import com.xemmy.mmbank.ui.theme.GlowTone
import com.xemmy.mmbank.ui.theme.GlowTones
import com.xemmy.mmbank.ui.theme.MetaLabel
import com.xemmy.mmbank.ui.theme.ObsidianTokens
import com.xemmy.mmbank.ui.theme.RowAvatar
import com.xemmy.mmbank.ui.theme.glassSurface
import com.xemmy.mmbank.ui.theme.obsidianCanvas
import com.xemmy.mmbank.ui.theme.rowEdgeGlow
import com.xemmy.mmbank.ui.util.AMOUNT_MASK
import com.xemmy.mmbank.ui.util.AmountText
import com.xemmy.mmbank.ui.util.asDate
import com.xemmy.mmbank.ui.util.asMoney
import com.xemmy.mmbank.ui.util.asMoneyOrMask
import com.xemmy.mmbank.ui.util.recoverAndRetry
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import com.xemmy.mmbank.domain.account.AccountBalanceCalculator
import com.xemmy.mmbank.domain.account.AccountUpsertResolver
import com.xemmy.mmbank.domain.account.BalanceChangeReason
import com.xemmy.mmbank.domain.account.CardPaymentReminders
import com.xemmy.mmbank.domain.account.HistoryOnlyPlanner
import com.xemmy.mmbank.domain.account.UnknownAccountSuggestions
import com.xemmy.mmbank.domain.ai.TransactionRetentionPlanner
import com.xemmy.mmbank.domain.ledger.IntegrityChecker
import com.xemmy.mmbank.domain.account.CreditCardStatusCalculator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch


data class AccountWithBalance(
    val account: Account,
    val balance: BigDecimal,
    /** Credit cards only: owed, available, statement and due date. */
    val card: CreditCardStatusCalculator.CardStatus? = null,
    /** The balance includes foreign-currency charges that were converted (or couldn't be): show "≈". */
    val approximate: Boolean = false,
)

/**
 * Money that is in the ledger but in no account, so it appears in no balance.
 * Grouped by currency because, unlike an account balance, this total has no
 * single currency to be denominated in.
 */
data class UnassignedTotal(
    val totalsByCurrency: Map<String, BigDecimal> = emptyMap(),
    val entryCount: Int = 0,
) {
    val isEmpty: Boolean get() = entryCount == 0
}

data class AccountsUiState(
    val rows: List<AccountWithBalance> = emptyList(),
    val unassigned: UnassignedTotal = UnassignedTotal(),
    /** Retired accounts, with what's left on them -- see [AccountsViewModel.archive]. */
    val archived: List<AccountWithBalance> = emptyList(),
    /** Books vs the bank's own printed balances; see [IntegrityChecker]. */
    val integrity: IntegrityChecker.Report = IntegrityChecker.Report(emptyList(), emptyMap()),
    /** Account/card endings seen in captured messages that match none of the user's accounts. */
    val suggestions: List<UnknownAccountSuggestions.Suggestion> = emptyList(),
    /** "Before I started tracking…": which unassigned rows can be set aside as history only. */
    val historyOptions: List<HistoryOnlyPlanner.Option> = emptyList(),
)

class AccountsViewModel(private val container: AppContainer) : ViewModel() {

    /** Set when a database write or the accounts list itself fails, instead of crashing. */
    val lastError = MutableStateFlow<String?>(null)

    val uiState: StateFlow<AccountsUiState> = combine(
        container.accountRepository.observeActive(),
        container.accountRepository.observeArchived(),
        // Paired to stay within combine's five-flow overload.
        combine(container.transactionRepository.observeLedgerEntries(), container.ledgerFxFlow) { entries, fx -> entries to fx },
        container.transactionRepository.observeTransactions(),
        container.integrityMuted,
    ) { accounts, archived, (entries, fx), transactions, muted ->
        val net = AccountBalanceCalculator.netByAccount(entries)
        val approximate = AccountBalanceCalculator.approximateAccounts(entries)
        val cards = CardPaymentReminders.build(accounts, transactions, entries, LocalDate.now(), fx)
            .associate { it.accountId to it.status }
        val now = System.currentTimeMillis()
        val retentionMonths = container.preferences.transactionRetentionMonths
        val integrity = IntegrityChecker.check(
            accounts = accounts,
            transactions = transactions,
            nowMillis = now,
            retentionCutoffMillis = if (retentionMonths > 0) TransactionRetentionPlanner.cutoffMillis(now, retentionMonths) else null,
            muted = muted,
        )
        AccountsUiState(
            integrity = integrity,
            suggestions = UnknownAccountSuggestions.suggest(transactions, accounts + archived),
            historyOptions = HistoryOnlyPlanner.options(transactions, accounts, now),
            rows = accounts.map { account ->
                AccountWithBalance(
                    account = account,
                    balance = AccountBalanceCalculator.balanceOf(account, net),
                    card = cards[account.id],
                    approximate = account.id in approximate,
                )
            },
            archived = archived.map { account ->
                AccountWithBalance(account, AccountBalanceCalculator.balanceOf(account, net), approximate = account.id in approximate)
            },
            unassigned = UnassignedTotal(
                totalsByCurrency = AccountBalanceCalculator.unassignedTotals(entries),
                entryCount = AccountBalanceCalculator.unassignedCount(entries),
            ),
        )
    }.recoverAndRetry("AccountsViewModel", container) { e ->
        lastError.value = container.say("vm_couldn_t_load_accounts", "Couldn't load accounts: %1\$s", e.message)
        AccountsUiState()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountsUiState())

    /** Shared, live hide-balances flag — see [AppContainer.hideBalances]. */
    val hideBalances: StateFlow<Boolean> = container.hideBalances

    /** New accounts start in the user's own currency rather than a hard-coded one. */
    val defaultCurrency: String get() = container.preferences.defaultCurrency

    /** Every account, active and archived, with what the app computes for each. */
    private fun allAccounts(): List<Account> = uiState.value.let { s -> (s.rows + s.archived).map { it.account } }

    private fun balancesById(): Map<Long, BigDecimal> =
        uiState.value.let { s -> (s.rows + s.archived).associate { it.account.id to it.balance } }

    /** Decides what a quick add does with what was typed; see [QuickAddPlanner]. */
    internal fun planQuickAdd(input: QuickAddInput): QuickAddPlan =
        QuickAddPlanner.plan(input, allAccounts(), balancesById())

    /** The plan for the account the user picked from an ambiguous list. */
    internal fun planUpdateOf(choose: QuickAddPlan.Choose, picked: Account, entered: BigDecimal?): QuickAddPlan.Update =
        QuickAddPlanner.updateOf(picked, choose.matchedOn, choose.draft, entered, balancesById())

    /** Duplicate guard for the full form's Save; null = write it as it is. */
    internal fun duplicateOf(saved: Account) = QuickAddPlanner.guardFullForm(saved, allAccounts())

    /**
     * Applies an "it already exists" decision: restores it if archived, fills
     * its blank details from what was typed, and (when [updateBalance]) posts
     * the adjustment that makes its balance what the user entered, with a
     * reason, so the history explains it. Never creates a second account.
     */
    internal fun applyUpdate(plan: QuickAddPlan.Update, updateBalance: Boolean) {
        viewModelScope.launch {
            runCatching {
                var account = plan.existing
                if (plan.archived) {
                    container.accountRepository.unarchive(account)
                    account = account.copy(archived = false)
                }
                if (plan.merge.changed) {
                    account = plan.merge.account.copy(archived = false)
                    container.accountRepository.save(account)
                }
                if (account.type == AccountType.LOAN) container.linkLoanPayments()
                val target = plan.enteredBalance
                if (updateBalance && plan.balanceDiffers && target != null) {
                    buildBalanceAdjustment(account, plan.currentBalance, target)?.let { adjustment ->
                        container.transactionRepository.recordAdjustment(
                            adjustment,
                            BalanceChangeReason.forQuickAdd(account.type).name,
                            "Set from quick add",
                        )
                    }
                }
            }.onFailure {
                container.recordError("AccountsViewModel.applyUpdate", it)
                lastError.value = container.say("vm_couldn_t_update_account", "Couldn't update account: %1\$s", it.message)
            }
        }
    }

    /** Full-form "update it": the typed details are folded into [existing]; its balance is left alone. */
    internal fun mergeInto(existing: Account, matchedOn: AccountUpsertResolver.MatchedOn, typed: Account) {
        applyUpdate(
            QuickAddPlanner.updateOf(existing, matchedOn, typed, entered = null, balances = balancesById()),
            updateBalance = false,
        )
    }

    /**
     * "Add as new account" from captured messages: creates the account with an
     * opening balance that reconciles it with the bank's printed balance, then
     * files every matching unassigned row into it.
     */
    fun addFromSuggestion(
        suggestion: UnknownAccountSuggestions.Suggestion,
        name: String,
        type: AccountType,
        creditLimit: BigDecimal?,
    ) {
        viewModelScope.launch {
            runCatching {
                val rows = unassignedRows(suggestion)
                val account = UnknownAccountSuggestions.newAccountFor(suggestion, rows, name, type, creditLimit)
                val id = container.accountRepository.save(account)
                // The opening balance above was solved to expect these rows, so they must count.
                container.transactionRepository.bulkAssignAccountCounted(rows.map { it.id }, id)
            }.onFailure {
                container.recordError("AccountsViewModel.addFromSuggestion", it)
                lastError.value = container.say("vm_couldn_t_add_account", "Couldn't add account: %1\$s", it.message)
            }
        }
    }

    /** "It's my existing account": remember the ending on [existing] and file the rows into it. */
    fun linkSuggestion(suggestion: UnknownAccountSuggestions.Suggestion, existing: Account) {
        viewModelScope.launch {
            runCatching {
                val rows = unassignedRows(suggestion)
                container.accountRepository.save(UnknownAccountSuggestions.linkTo(existing, suggestion))
                container.transactionRepository.bulkAssignAccount(rows.map { it.id }, existing.id)
            }.onFailure {
                container.recordError("AccountsViewModel.linkSuggestion", it)
                lastError.value = container.say("vm_couldn_t_link_account", "Couldn't link account: %1\$s", it.message)
            }
        }
    }

    /** "Before I started tracking": sets [ids] aside as history only, so they stop being reported as unassigned. */
    fun markHistoryOnly(ids: List<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            runCatching { container.transactionRepository.setHistoryOnly(ids, true) }
                .onFailure {
                    container.recordError("AccountsViewModel.markHistoryOnly", it)
                    lastError.value = container.say("vm_couldn_t_mark_them_as_history", "Couldn't mark them as history: %1\$s", it.message)
                }
        }
    }

    /** The rows of [suggestion] that are still unassigned right now (they may have been filed since). */
    private suspend fun unassignedRows(suggestion: UnknownAccountSuggestions.Suggestion): List<Transaction> {
        val ids = suggestion.transactionIds.toSet()
        return container.transactionRepository.observeTransactions().first()
            .filter { it.id in ids && it.needsAccount }
    }

    fun unarchive(account: Account) {
        viewModelScope.launch {
            runCatching { container.accountRepository.unarchive(account) }
                .onFailure {
                    container.recordError("AccountsViewModel.unarchive", it)
                    lastError.value = container.say("vm_couldn_t_restore_account", "Couldn't restore account: %1\$s", it.message)
                }
        }
    }

    fun save(account: Account) {
        viewModelScope.launch {
            runCatching {
                container.accountRepository.save(account)
                // Its earlier payments may only now be recognisable as this loan's.
                if (account.type == AccountType.LOAN) container.linkLoanPayments()
            }
                .onFailure {
                    container.recordError("AccountsViewModel.save", it)
                    lastError.value = container.say("vm_couldn_t_save_account", "Couldn't save account: %1\$s", it.message)
                }
        }
    }

    fun archive(account: Account) {
        viewModelScope.launch {
            runCatching { container.accountRepository.archive(account) }
                .onFailure {
                    container.recordError("AccountsViewModel.archive", it)
                    lastError.value = container.say("vm_couldn_t_archive_account", "Couldn't archive account: %1\$s", it.message)
                }
        }
    }

    fun delete(account: Account) {
        viewModelScope.launch {
            runCatching { container.accountRepository.delete(account) }
                .onFailure {
                    container.recordError("AccountsViewModel.delete", it)
                    lastError.value = container.say("vm_couldn_t_delete_account", "Couldn't delete account: %1\$s", it.message)
                }
        }
    }

    /**
     * Corrects a drifted balance (e.g. after a missed or mis-parsed capture) by
     * posting a single "Balance adjustment" transaction for the gap between the
     * computed balance and the real one, pinned to this account. It's an ordinary
     * row, so the fix is visible in Activity and reversible (just delete it).
     */
    fun adjustBalance(
        account: Account,
        computedBalance: BigDecimal,
        targetBalance: BigDecimal,
        reason: BalanceChangeReason? = null,
        note: String? = null,
    ) {
        viewModelScope.launch {
            runCatching {
                val adjustment = buildBalanceAdjustment(account, computedBalance, targetBalance)
                    ?: return@runCatching
                // The reason and note go to the account's change log with the adjustment.
                container.transactionRepository.recordAdjustment(adjustment, reason?.name, note)
            }.onFailure {
                container.recordError("AccountsViewModel.adjustBalance", it)
                lastError.value = container.say("vm_couldn_t_adjust_balance", "Couldn't adjust balance: %1\$s", it.message)
            }
        }
    }
}

/**
 * Builds the "Balance adjustment" transaction that reconciles a drifted computed
 * balance to the real one, or null when they already match. Its kind is
 * [TransactionKind.ADJUSTMENT] by construction: it corrects the ledger, it
 * isn't a real spend or income, so it never shows up in Spent/Received.
 */
internal fun buildBalanceAdjustment(
    account: Account,
    computedBalance: BigDecimal,
    targetBalance: BigDecimal,
    nowMillis: Long = System.currentTimeMillis(),
): Transaction? {
    val current = computedBalance.setScale(2, RoundingMode.HALF_UP)
    val delta = targetBalance.setScale(2, RoundingMode.HALF_UP).subtract(current)
    if (delta.signum() == 0) return null
    return Transaction(
        accountId = account.id,
        amount = delta.abs(),
        currencyCode = account.currencyCode,
        direction = if (delta.signum() > 0) TransactionDirection.CREDIT else TransactionDirection.DEBIT,
        merchant = "Balance adjustment",
        source = TransactionSource.MANUAL,
        timestampMillis = nowMillis,
        matchedRuleName = "Balance adjustment",
        spendingCategory = SpendingCategory.OTHER,
        kind = TransactionKind.ADJUSTMENT,
        kindUserSet = true,
    )
}

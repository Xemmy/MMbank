package com.xemmy.mmbank.ui.screens.integrity

import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.ai.TransactionRetentionPlanner
import com.xemmy.mmbank.domain.ledger.IntegrityChecker
import com.xemmy.mmbank.domain.ledger.IntegrityChecker.Issue
import com.xemmy.mmbank.domain.ledger.IntegrityChecker.Severity
import com.xemmy.mmbank.domain.ledger.IntegrityChecker.Type
import com.xemmy.mmbank.domain.ledger.IntegrityWording
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.designsystem.MMTone
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.screens.accounts.AccountDialog
import com.xemmy.mmbank.ui.screens.accounts.buildBalanceAdjustment
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.recoverAndRetry
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.saveable.rememberSaveable
import com.xemmy.mmbank.ui.designsystem.LoadingState
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.kindLabel
import com.xemmy.mmbank.ui.util.rememberDateText
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn

data class IntegrityUiState(
    val report: IntegrityChecker.Report = IntegrityChecker.Report(emptyList(), emptyMap()),
    val accounts: List<Account> = emptyList(),
    val transactions: Map<Long, Transaction> = emptyMap(),
    val loaded: Boolean = false,
    /** Hints the user muted that still name a live account. */
    val mutedCount: Int = 0,
)

/**
 * Runs [IntegrityChecker] over the live ledger and offers the one-tap fixes.
 * Every fix goes through an existing, reversible path (a balance adjustment
 * row, a type change), and the report recomputes by itself when it lands.
 */
class IntegrityViewModel(private val container: AppContainer) : ViewModel() {

    val uiState: StateFlow<IntegrityUiState> = combine(
        container.accountRepository.observeActive(),
        container.transactionRepository.observeTransactions(),
        container.integrityMuted,
    ) { accounts, transactions, muted ->
        val now = System.currentTimeMillis()
        val months = container.preferences.transactionRetentionMonths
        val cutoff = if (months > 0) TransactionRetentionPlanner.cutoffMillis(now, months) else null
        IntegrityUiState(
            report = IntegrityChecker.check(accounts, transactions, now, cutoff, muted),
            accounts = accounts,
            transactions = transactions.associateBy { it.id },
            loaded = true,
            mutedCount = IntegrityChecker.liveMutes(muted, accounts).size,
        )
    }.flowOn(Dispatchers.Default)
        .recoverAndRetry("IntegrityViewModel", container) { IntegrityUiState(loaded = true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), IntegrityUiState())

    val hideBalances: StateFlow<Boolean> = container.hideBalances

    /**
     * Writes the missing difference as a balance adjustment dated at the
     * moment the bank stated its balance, which is exactly what makes the
     * check pass again (it compares the books as of that moment).
     */
    /** One adjustment per difference, however fast the button is tapped. */
    private val recorded = com.xemmy.mmbank.util.WriteOnce<String>()

    fun recordDifference(issue: Issue) {
        val key = "${issue.accountId}:${issue.asOfMillis}:${issue.bankBalance}"
        if (!recorded.claim(key)) return
        launchSafely("recordDifference") {
            try {
                val account = uiState.value.accounts.firstOrNull { it.id == issue.accountId } ?: return@launchSafely
                val adjustment = buildBalanceAdjustment(
                    account = account,
                    computedBalance = issue.computedBalance ?: return@launchSafely,
                    targetBalance = issue.bankBalance ?: return@launchSafely,
                    nowMillis = issue.asOfMillis ?: return@launchSafely,
                ) ?: return@launchSafely
                container.transactionRepository.recordManual(adjustment)
            } catch (t: Throwable) {
                recorded.release(key)
                throw t
            }
        }
    }

    /** "Yes, this really is a transfer / card payment": the user vouches for it, so it stops being flagged. */
    fun markCorrect(issue: Issue) = launchSafely("markCorrect") {
        val tx = issue.transactionIds.firstOrNull()?.let { uiState.value.transactions[it] } ?: return@launchSafely
        container.ledgerRepository.setKind(tx.id, tx.kind, rememberForMerchant = false)
    }

    /** "No, it's an ordinary purchase / income": re-types it, which also releases any link. */
    fun makeOrdinary(issue: Issue) = launchSafely("makeOrdinary") {
        issue.transactionIds.mapNotNull { uiState.value.transactions[it] }.forEach { tx ->
            container.ledgerRepository.setKind(tx.id, TransactionKind.defaultFor(tx.direction), rememberForMerchant = false)
        }
    }

    /** "It's expected" / "No due day": hides that hint for this account. */
    fun mute(issue: Issue) {
        val key = IntegrityChecker.muteKeyFor(issue) ?: return
        container.setIntegrityMuted(container.integrityMuted.value + key)
    }

    /** Brings every muted hint back. */
    fun unmuteAll() = container.setIntegrityMuted(emptySet())

    /** Saves an account edited from a card-setup hint. */
    fun saveAccount(account: Account) = launchSafely("saveAccount") {
        container.accountRepository.save(account)
    }

    private fun launchSafely(what: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching { block() }.onFailure { container.recordError("IntegrityViewModel.$what", it) }
        }
    }
}

@Composable
fun IntegrityScreen(
    onBack: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenUnassigned: () -> Unit,
    onOpenStatement: () -> Unit,
    onOpenDrift: (Long) -> Unit = {},
    viewModel: IntegrityViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hidden by viewModel.hideBalances.collectAsStateWithLifecycle()
    val say = rememberSay()
    val dates = rememberDateText()
    val names = state.accounts.associate { it.id to it.name }
    val reconciled = state.report.reconciliations.values.count { it.status == IntegrityChecker.Status.MATCHES }
    var editing by remember { mutableStateOf<Account?>(null) }
    var allMovesShown by rememberSaveable { mutableStateOf(false) }
    // Moves without a partner share one explanation and one card: the same three sentences on twenty cards hid the rest.
    val moves = state.report.issues.filter { it.type == Type.UNPAIRED_MOVE }
    val others = state.report.issues.filter { it.type != Type.UNPAIRED_MOVE }

    @Composable
    fun IssueItem(issue: Issue) {
        val text = IntegrityWording.describe(
            issue = issue,
            accountName = issue.accountId?.let(names::get),
            money = { v, c -> moneyLabel(v, c, hidden) },
            date = { dates.date(it) },
            say = say,
        )
        IssueCard(
            severity = issue.severity,
            title = text.title,
            detail = text.detail,
        ) {
            IssueActions(
                issue = issue,
                onRecordDifference = { viewModel.recordDifference(issue) },
                onMakeOrdinary = { viewModel.makeOrdinary(issue) },
                onEditAccount = {
                    editing = state.accounts.firstOrNull { it.id == issue.accountId }
                    if (editing == null) onOpenAccounts()
                },
                onMute = { viewModel.mute(issue) },
                onOpenUnassigned = onOpenUnassigned,
                onSeeWhatChanged = { issue.accountId?.let(onOpenDrift) },
            )
        }
    }

    MMScaffold(title = stringResource(R.string.integrity_integrity_check), onBack = onBack) { padding ->
        if (!state.loaded) {
            LoadingState(Modifier.padding(padding))
            return@MMScaffold
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "summary") {
                val toCheck = state.report.actionableCount
                val hints = state.report.issues.size - toCheck
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (state.report.issues.isNotEmpty()) {
                        Text(
                            joinText(
                                listOfNotNull(
                                    toCheck.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.integrity_to_check, it, it.toString()) },
                                    hints.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.integrity_suggestions, it, it.toString()) },
                                ),
                            ),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    Text(
                        when {
                            state.report.issues.isNotEmpty() -> stringResource(R.string.integrity_about)
                            reconciled > 0 -> pluralStringResource(R.plurals.integrity_all_match, reconciled, reconciled)
                            else -> stringResource(R.string.integrity_nothing)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MMTheme.colors.textSecondary,
                    )
                }
            }
            item(key = "statement") {
                MMOutlinedButton(onClick = onOpenStatement) {
                    Text(stringResource(R.string.integrity_compare_with_a_bank_statement))
                }
            }
            // In the checker's order (worst first); the grouped card stands where its first row did, after the problems.
            val problems = others.filter { it.severity == Severity.PROBLEM }
            items(problems, key = ::issueKey) { issue -> IssueItem(issue) }
            if (moves.isNotEmpty()) {
                item(key = "moves") {
                    UnpairedMovesCard(
                        moves = moves,
                        names = names,
                        hidden = hidden,
                        showAll = allMovesShown,
                        onShowAll = { allMovesShown = !allMovesShown },
                        onMarkCorrect = viewModel::markCorrect,
                        onMakeOrdinary = viewModel::makeOrdinary,
                    )
                }
            }
            items(others - problems.toSet(), key = ::issueKey) { issue -> IssueItem(issue) }
            if (state.mutedCount > 0) {
                item(key = "muted") {
                    TextButton(onClick = viewModel::unmuteAll) {
                        Text(pluralStringResource(R.plurals.show_hidden_hints, state.mutedCount, state.mutedCount))
                    }
                }
            }
        }
    }
    editing?.let { account ->
        AccountDialog(
            existing = account,
            onDismiss = { editing = null },
            onSave = { saved ->
                viewModel.saveAccount(saved)
                editing = null
            },
        )
    }
}

@Composable
private fun IssueCard(severity: Severity, title: String, detail: String, actions: @Composable () -> Unit) {
    MMCard(
        Modifier.fillMaxWidth(),
        tone = when (severity) {
            Severity.PROBLEM -> MMTone.DANGER
            Severity.WARNING -> MMTone.WARNING
            Severity.INFO -> MMTone.INFO
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (detail.isNotBlank()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.textSecondary)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) { actions() }
        }
    }
}

@Composable
private fun IssueActions(
    issue: Issue,
    onRecordDifference: () -> Unit,
    onMakeOrdinary: () -> Unit,
    onEditAccount: () -> Unit,
    onMute: () -> Unit,
    onOpenUnassigned: () -> Unit,
    onSeeWhatChanged: () -> Unit,
) {
    when (issue.type) {
        Type.BALANCE_DRIFT -> {
            Button(onClick = onRecordDifference) { Text(stringResource(R.string.integrity_record_the_difference)) }
            MMOutlinedButton(onClick = onSeeWhatChanged) { Text(stringResource(R.string.integrity_see_what_changed)) }
        }
        // Listed together in UnpairedMovesCard.
        Type.UNPAIRED_MOVE -> Unit
        Type.BROKEN_LINK -> MMOutlinedButton(onClick = onMakeOrdinary) { Text(stringResource(R.string.integrity_unlink)) }
        Type.UNASSIGNED -> MMOutlinedButton(onClick = onOpenUnassigned) { Text(stringResource(R.string.integrity_assign_accounts)) }
        Type.CURRENCY_MISMATCH -> {
            Button(onClick = onMute) { Text(stringResource(R.string.integrity_it_s_expected)) }
            MMOutlinedButton(onClick = onEditAccount) { Text(stringResource(R.string.integrity_edit_account)) }
        }
        Type.CARD_SETUP -> {
            MMOutlinedButton(onClick = onEditAccount) { Text(stringResource(R.string.integrity_set_up_card)) }
            if (IntegrityChecker.muteKeyFor(issue) != null) TextButton(onClick = onMute) { Text(stringResource(R.string.integrity_no_due_day)) }
        }
    }
}

/** How many moves without a partner are listed before "Show all". */
private const val MOVES_SHOWN = 3

/** Stable through a re-check, so answering one row doesn't rebuild the others. */
private fun issueKey(issue: Issue): String =
    listOf(issue.type, issue.accountId, issue.currencyCode, issue.linkProblem, issue.transactionIds.take(2)).joinToString(":")

/**
 * Transfers and card payments whose other side was never captured: what that means once, then a short
 * row each with its two answers.
 */
@Composable
private fun UnpairedMovesCard(
    moves: List<Issue>,
    names: Map<Long, String>,
    hidden: Boolean,
    showAll: Boolean,
    onShowAll: () -> Unit,
    onMarkCorrect: (Issue) -> Unit,
    onMakeOrdinary: (Issue) -> Unit,
) {
    val dates = rememberDateText()
    MMCard(tone = MMTone.WARNING) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                pluralStringResource(R.plurals.integrity_moves_title, moves.size, moves.size.toString()),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                stringResource(R.string.integrity_moves_body),
                style = MaterialTheme.typography.bodySmall,
                color = MMTheme.colors.textSecondary,
            )
            (if (showAll) moves else moves.take(MOVES_SHOWN)).forEach { issue ->
                HorizontalDivider(Modifier.padding(top = 4.dp), color = MMTheme.colors.borderSubtle)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(kindLabel(issue.transactionKind ?: TransactionKind.TRANSFER), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            joinText(listOfNotNull(issue.asOfMillis?.let(dates::date), issue.accountId?.let(names::get))),
                            style = MaterialTheme.typography.bodySmall,
                            color = MMTheme.colors.textSecondary,
                        )
                    }
                    Text(
                        moneyLabel(issue.amount ?: BigDecimal.ZERO, issue.currencyCode.orEmpty(), hidden),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MMOutlinedButton(onClick = { onMarkCorrect(issue) }) { Text(stringResource(R.string.integrity_it_s_correct)) }
                    MMOutlinedButton(onClick = { onMakeOrdinary(issue) }) { Text(stringResource(R.string.integrity_it_s_an_ordinary_one)) }
                }
            }
            if (moves.size > MOVES_SHOWN) {
                TextButton(onClick = onShowAll) {
                    Text(
                        if (showAll) stringResource(R.string.integrity_show_fewer)
                        else stringResource(R.string.integrity_show_all, moves.size.toString()),
                    )
                }
            }
        }
    }
}

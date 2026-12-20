package com.xemmy.mmbank.ui.screens.accounts

import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import androidx.compose.ui.res.stringResource
import com.xemmy.mmbank.R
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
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
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMTone
import com.xemmy.mmbank.ui.designsystem.MoneyText
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.theme.GlassDialogBackdrop
import com.xemmy.mmbank.ui.theme.GlowTone
import com.xemmy.mmbank.ui.theme.GlowTones
import com.xemmy.mmbank.ui.theme.MetaLabel
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.theme.RowAvatar
import com.xemmy.mmbank.ui.theme.glassSurface
import com.xemmy.mmbank.ui.theme.obsidianCanvas
import com.xemmy.mmbank.ui.theme.rowEdgeGlow
import com.xemmy.mmbank.ui.util.asDate
import com.xemmy.mmbank.ui.util.recoverAndRetry
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import com.xemmy.mmbank.domain.account.AccountBalanceCalculator
import com.xemmy.mmbank.domain.account.HistoryOnlyPlanner
import com.xemmy.mmbank.domain.account.AccountUpsertResolver
import com.xemmy.mmbank.domain.account.BalanceChangeReason
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.domain.account.CardPaymentReminders
import com.xemmy.mmbank.domain.ai.TransactionRetentionPlanner
import com.xemmy.mmbank.domain.ledger.IntegrityChecker
import com.xemmy.mmbank.domain.account.CreditCardStatusCalculator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Composable
fun AccountsScreen(
    onOpenUnassigned: () -> Unit = {},
    onOpenIntegrity: () -> Unit = {},
    onOpenDebtPlanner: () -> Unit = {},
    onOpenHistory: (Long) -> Unit = {},
    viewModel: AccountsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val rows = state.rows
    val lastError by viewModel.lastError.collectAsStateWithLifecycle()
    val hidden by viewModel.hideBalances.collectAsStateWithLifecycle()
    // null = closed; an Account with id 0 = "new"; an existing Account = "edit".
    var editing by remember { mutableStateOf<Account?>(null) }
    // The account row whose balance is being corrected; null = dialog closed.
    var adjusting by remember { mutableStateOf<AccountWithBalance?>(null) }
    var showArchived by remember { mutableStateOf(false) }
    // The quick-add sheet, and the full form's "this already exists" prompt (typed account + what matched).
    var quickAdding by remember { mutableStateOf(false) }
    var duplicate by remember { mutableStateOf<Pair<Account, AccountUpsertResolver.Result>?>(null) }
    // The unknown-ending suggestion being added as a new account / linked to an existing one.
    var addingSuggestion by remember { mutableStateOf<com.xemmy.mmbank.domain.account.UnknownAccountSuggestions.Suggestion?>(null) }
    var linkingSuggestion by remember { mutableStateOf<com.xemmy.mmbank.domain.account.UnknownAccountSuggestions.Suggestion?>(null) }
    var historyDialogOpen by remember { mutableStateOf(false) }

    addingSuggestion?.let { suggestion ->
        AddFromSuggestionDialog(
            suggestion = suggestion,
            onDismiss = { addingSuggestion = null },
            onConfirm = { name, type, limit ->
                viewModel.addFromSuggestion(suggestion, name, type, limit)
                addingSuggestion = null
            },
        )
    }
    if (historyDialogOpen) {
        HistoryOnlyDialog(
            options = state.historyOptions,
            onDismiss = { historyDialogOpen = false },
            onConfirm = { ids ->
                viewModel.markHistoryOnly(ids)
                historyDialogOpen = false
            },
        )
    }
    linkingSuggestion?.let { suggestion ->
        LinkToExistingDialog(
            suggestion = suggestion,
            accounts = rows.map { it.account },
            onDismiss = { linkingSuggestion = null },
            onPick = { account ->
                viewModel.linkSuggestion(suggestion, account)
                linkingSuggestion = null
            },
        )
    }

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0),
        floatingActionButton = {
            FloatingActionButton(onClick = { quickAdding = true }) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.cd_add_account))
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .obsidianCanvas()
                .padding(padding),
            // Bottom clearance so the "+" FAB never floats over the last card's
            // adjust/delete actions (56dp FAB + 16dp margin + 16dp + extra buffer).
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = com.xemmy.mmbank.ui.theme.MMSpacing.fabClearance),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            lastError?.let { error ->
                item {
                    Text(
                        error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.clickable { viewModel.lastError.value = null },
                    )
                }
            }
            if (rows.isNotEmpty()) {
                item(key = "wealth") { WealthCard() }
            }
            if (rows.isEmpty()) {
                item {
                    Text(
                        "No accounts yet. Add your checking accounts, credit cards and loans, " +
                            "then assign captured transactions to them. Tap “+” to add one with just a name and today's balance; adding something " +
                            "you already have updates it instead of duplicating it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.integrity.actionableCount > 0) {
                item(key = "integrity_summary") {
                    IntegritySummaryCard(count = state.integrity.actionableCount, onClick = onOpenIntegrity)
                }
            }
            val owedDebts = rows.count { r ->
                (r.account.type == AccountType.CREDIT_CARD || r.account.type == AccountType.LOAN) &&
                    (r.balance.signum() < 0 || (r.account.outstandingBalance?.signum() ?: 0) > 0)
            }
            if (owedDebts > 0) {
                item(key = "debt_planner") {
                    DebtPlannerEntryCard(debts = owedDebts, onClick = onOpenDebtPlanner)
                }
            }
            items(state.suggestions, key = { "suggest_${it.digits}_${it.currencyCode}" }) { suggestion ->
                UnknownAccountSuggestionCard(
                    suggestion = suggestion,
                    hidden = hidden,
                    onAddNew = { addingSuggestion = suggestion },
                    onLinkExisting = { linkingSuggestion = suggestion },
                )
            }
            if (!state.unassigned.isEmpty) {
                item(key = "unassigned_total") {
                    UnassignedCard(
                        unassigned = state.unassigned,
                        hidden = hidden,
                        onClick = onOpenUnassigned,
                        onHistoryOnly = { historyDialogOpen = true },
                    )
                }
            }
            items(rows, key = { it.account.id }) { row ->
                AccountCard(
                    row = row,
                    reconciliation = state.integrity.reconciliations[row.account.id],
                    hidden = hidden,
                    onEdit = { editing = row.account },
                    onAdjust = { adjusting = row },
                    onHistory = { onOpenHistory(row.account.id) },
                    onArchive = { viewModel.archive(row.account) },
                    onDelete = { viewModel.delete(row.account) },
                )
            }
            if (state.archived.isNotEmpty()) {
                item(key = "archived_header") {
                    TextButton(onClick = { showArchived = !showArchived }) {
                        Text(
                            (if (showArchived) "Hide" else "Show") + " archived (${state.archived.size})",
                            color = MMTheme.colors.textSecondary,
                        )
                    }
                }
                if (showArchived) {
                    items(state.archived, key = { "archived_${it.account.id}" }) { row ->
                        ArchivedAccountRow(row = row, hidden = hidden, onRestore = { viewModel.unarchive(row.account) })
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
                val dup = viewModel.duplicateOf(saved)
                if (dup == null) {
                    viewModel.save(saved)
                    editing = null
                } else {
                    duplicate = saved to dup
                }
            },
        )
    }

    if (quickAdding) {
        QuickAddAccountSheet(
            defaultCurrency = viewModel.defaultCurrency,
            hidden = hidden,
            plan = viewModel::planQuickAdd,
            onCreate = viewModel::save,
            onUpdate = viewModel::applyUpdate,
            planUpdateOf = viewModel::planUpdateOf,
            onMoreDetails = { draft ->
                quickAdding = false
                editing = draft
            },
            onDismiss = { quickAdding = false },
        )
    }

    duplicate?.let { (saved, result) ->
        val isNew = saved.id == 0L
        val saveAnyway = DuplicateAction(if (isNew) "Create a separate account" else "Save anyway") {
            viewModel.save(saved)
            duplicate = null
            editing = null
        }
        fun updateIt(existing: Account, matchedOn: AccountUpsertResolver.MatchedOn) = DuplicateAction(
            (if (existing.archived) "Restore and update " else "Update ") + existing.name,
            primary = true,
        ) {
            viewModel.mergeInto(existing, matchedOn, saved)
            duplicate = null
            editing = null
        }
        when (result) {
            is AccountUpsertResolver.Result.Existing -> DuplicateAccountDialog(
                title = "You already have “${result.account.name}”",
                lines = listOf(
                    "Matched on ${result.matchedOn.label}.",
                    if (isNew) "Updating fills in its missing details; its balance is left as it is (use Adjust balance for that)." else "Saving would leave two accounts with the same details.",
                ),
                actions = listOfNotNull(if (isNew) updateIt(result.account, result.matchedOn) else null, saveAnyway),
                onCancel = { duplicate = null },
            )
            is AccountUpsertResolver.Result.Ambiguous -> DuplicateAccountDialog(
                title = "Which one is it?",
                lines = listOf("Several accounts match the ${result.matchedOn.label}."),
                actions = (if (isNew) result.accounts.map { updateIt(it, result.matchedOn) } else emptyList()) + saveAnyway,
                onCancel = { duplicate = null },
            )
            AccountUpsertResolver.Result.New -> Unit
        }
    }

    adjusting?.let { row ->
        AdjustBalanceDialog(
            row = row,
            onDismiss = { adjusting = null },
            onConfirm = { target, reason, note ->
                viewModel.adjustBalance(row.account, row.balance, target, reason, note)
                adjusting = null
            },
        )
    }
}

@Composable
private fun AccountCard(
    row: AccountWithBalance,
    reconciliation: IntegrityChecker.Reconciliation?,
    hidden: Boolean,
    onEdit: () -> Unit,
    onAdjust: () -> Unit,
    onHistory: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    val a = row.account
    var confirmingDelete by remember { mutableStateOf(false) }
    var confirmingArchive by remember { mutableStateOf(false) }
    // Edge glow (spec 5.3): the account's brand origin, or a neutral slate
    // for accounts with none registered.
    val originTone = GlowTones.forAccountOrigin(a.name, a.bankName) ?: GlowTone.SYSTEM_SLATE
    MMCard(
        modifier = Modifier
            .fillMaxWidth()
            // Loan-section expansion and edits glide instead of snapping.
            .animateContentSize(),
        // A tap shows the account's payments (the usual intent); editing is the button below.
        onClick = onHistory,
    ) {
        Column(Modifier.rowEdgeGlow(originTone)) {
            // Row 1: avatar, full (never-truncated) title, actions.
            Row(verticalAlignment = Alignment.Top) {
                RowAvatar(name = a.bankName ?: a.name, tone = originTone, size = 40.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    a.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MMTheme.colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Clip,
                    softWrap = true,
                    modifier = Modifier.weight(1f).padding(top = 2.dp),
                )
                IconButton(onClick = onAdjust) {
                    Icon(Icons.Filled.Tune, contentDescription = stringResource(R.string.cd_adjust_balance), tint = MMTheme.colors.textSecondary)
                }
                IconButton(onClick = { confirmingArchive = true }) {
                    Icon(Icons.Filled.Archive, contentDescription = stringResource(R.string.cd_archive_account), tint = MMTheme.colors.textSecondary)
                }
                IconButton(onClick = { confirmingDelete = true }) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.cd_delete_account), tint = MMTheme.colors.textSecondary)
                }
            }

            // Row 2: institution/type/number footer, balance on the right.
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MetaLabel(
                    buildString {
                        a.bankName?.takeIf { it.isNotBlank() }?.let { append(it); append(" · ") }
                        append(accountTypeLabel(a.type))
                        append(" · ")
                        append(a.currencyCode)
                        a.accountNumber?.takeIf { it.isNotBlank() }?.let {
                            append(" · ••")
                            append(it.takeLast(4))
                        }
                    },
                    modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp),
                )
                MoneyText(
                    amount = balanceMagnitude(row.balance),
                    currencyCode = a.currencyCode,
                    kind = balanceKind(row.balance),
                    hidden = hidden,
                    color = if (!hidden && row.balance.signum() < 0) MMTheme.colors.danger else MMTheme.colors.textPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            TextButton(onClick = onEdit, modifier = Modifier.padding(top = 2.dp)) {
                Icon(Icons.Filled.Edit, contentDescription = null, tint = MMTheme.colors.textSecondary)
                Text(stringResource(R.string.accounts_edit_details), color = MMTheme.colors.textSecondary, modifier = Modifier.padding(start = 6.dp))
            }

            if (row.approximate && !hidden) {
                MetaLabel("≈ Includes foreign-currency charges, converted at today's exchange rate where one is stored", maxLines = 2)
            }

            reconciliation?.let { BankCheckLine(it, a.currencyCode, hidden) }

            row.card?.let { CardStatusBlock(it, a.currencyCode, hidden) }

            if (a.outstandingBalance != null || a.nextInstallmentAmount != null) {
                Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    a.outstandingBalance?.let {
                        LoanLine("Outstanding", moneyLabel(it, a.currencyCode, hidden))
                    }
                    a.nextInstallmentAmount?.let {
                        val due = a.dueDayOfMonth?.let { d -> " · due day $d" }.orEmpty()
                        LoanLine("Next installment", moneyLabel(it, a.currencyCode, hidden) + (if (hidden) "" else due))
                    }
                    a.profitRatePa?.let { LoanLine("Profit rate", String.format(java.util.Locale.US, "%.2f%% p.a.", it)) }
                    a.maturityDateMillis?.let { LoanLine("Maturity", it.asDate()) }
                    a.earlySettlementFeeEstimate?.let {
                        LoanLine(
                            "Est. early-settlement fee",
                            if (hidden) moneyLabel(it, a.currencyCode, true) else "≈ " + moneyLabel(it, a.currencyCode, hidden) + " (1% of outstanding)",
                        )
                    }
                    settlementRecommendation(a)?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }

    if (confirmingArchive) {
        AlertDialog(
            onDismissRequest = { confirmingArchive = false },
            title = { Text(stringResource(R.string.accounts_archive_this_account)) },
            text = {
                Text(
                    if (row.balance.signum() == 0) {
                        "“${a.name}” moves to Archived: out of your lists and pickers, history kept. You can restore it any time."
                    } else {
                        "“${a.name}” still shows ${moneyLabel(row.balance, a.currencyCode, hidden)}. Archiving keeps that " +
                            "in your history but hides the account from lists and totals. If it's closed, " +
                            "adjust the balance to 0 first."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = { onArchive(); confirmingArchive = false }) { Text(stringResource(R.string.goals_archive)) }
            },
            dismissButton = { TextButton(onClick = { confirmingArchive = false }) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
        )
    }

    if (confirmingDelete) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text(stringResource(R.string.accounts_delete_this_account)) },
            text = {
                Text(stringResource(R.string.accounts_screen_will_be_removed_from_your, a.name))
            },
            confirmButton = {
                TextButton(onClick = { onDelete(); confirmingDelete = false }) { Text(stringResource(R.string.bills_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmingDelete = false }) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
        )
    }
}

/**
 * A credit card at a glance: how much of the limit is used, what's left, and
 * whether this statement is paid.
 */
@Composable
private fun CardStatusBlock(card: CreditCardStatusCalculator.CardStatus, currency: String, hidden: Boolean) {
    fun money(v: BigDecimal) = moneyLabel(v, currency, hidden)
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        card.utilisation?.let { used ->
            LinearProgressIndicator(
                progress = { used.toFloat().coerceIn(0f, 1f) },
                color = when {
                    used > 0.9 -> MMTheme.colors.danger
                    used > 0.3 -> MaterialTheme.colorScheme.tertiary
                    else -> MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.fillMaxWidth(),
            )
            LoanLine(
                "Available",
                "${money(card.available ?: BigDecimal.ZERO)} of ${money(card.creditLimit ?: BigDecimal.ZERO)} · " +
                    String.format(java.util.Locale.US, "%.0f%% used", used * 100),
            )
        }
        card.statementBalance?.let { LoanLine("Last statement", money(it)) }
        LoanLine("Spent this cycle", money(card.spentThisCycle))
        val dueText = when (card.status) {
            CreditCardStatusCalculator.Status.NOTHING_OWED -> "Nothing owed"
            CreditCardStatusCalculator.Status.PAID -> "Statement paid ✓"
            CreditCardStatusCalculator.Status.NO_DUE_DATE ->
                money(card.amountDue) + " owed · set a payment due day to get reminders"
            else -> {
                val days = card.daysUntilDue ?: 0L
                money(card.amountDue) + (if (card.estimated) " (all owed)" else "") + " · " +
                    when {
                        days < 0 -> "overdue by ${-days}d"
                        days == 0L -> "due today"
                        else -> "due ${card.dueDate?.asShortDate()} (${days}d)"
                    }
            }
        }
        Text(
            dueText,
            style = MaterialTheme.typography.labelSmall,
            color = if (card.status == CreditCardStatusCalculator.Status.OVERDUE) {
                MaterialTheme.colorScheme.error
            } else {
                MMTheme.colors.textPrimary
            },
        )
    }
}

private fun LocalDate.asShortDate(): String =
    "${dayOfMonth} ${month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())}"

/**
 * One line on an account card: does the app's balance agree with the one the
 * bank last printed? Silent when the bank has never reported one.
 */
@Composable
private fun BankCheckLine(rec: IntegrityChecker.Reconciliation, currency: String, hidden: Boolean) {
    val asOf = rec.asOfMillis?.asDate()
    when (rec.status) {
        IntegrityChecker.Status.MATCHES -> Text(
            "Matches your bank ✓ (${asOf.orEmpty()})",
            style = MaterialTheme.typography.labelSmall,
            color = MMTheme.colors.textSecondary,
            modifier = Modifier.padding(top = 4.dp),
        )
        IntegrityChecker.Status.DIFFERS -> Text(
            "Differs from your bank by " +
                (rec.drift?.abs()?.let { moneyLabel(it, currency, hidden) } ?: "") +
                (asOf?.let { " (as of $it)" }.orEmpty()),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 4.dp),
        )
        IntegrityChecker.Status.NO_BANK_BALANCE, IntegrityChecker.Status.CANNOT_CHECK -> Unit
    }
}

/** Entry to the integrity screen, shown only while something needs a look. */
@Composable
private fun IntegritySummaryCard(count: Int, onClick: () -> Unit) {
    MMCard(modifier = Modifier.fillMaxWidth(), onClick = onClick, tone = MMTone.DANGER) {
        Column {
            Text(
                if (count == 1) "1 thing to check against your bank" else "$count things to check against your bank",
                style = MaterialTheme.typography.titleSmall,
                color = MMTheme.colors.textPrimary,
            )
            Text(
                "Tap to see what doesn't add up",
                style = MaterialTheme.typography.labelSmall,
                color = MMTheme.colors.textSecondary,
            )
        }
    }
}

/** Entry to the debt payoff planner, shown while any card or loan owes money. */
@Composable
private fun DebtPlannerEntryCard(debts: Int, onClick: () -> Unit) {
    MMCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Column {
            Text(
                "Plan paying off ${if (debts == 1) "your debt" else "your $debts debts"}",
                style = MaterialTheme.typography.titleSmall,
                color = MMTheme.colors.textPrimary,
            )
            Text(
                "See when you'd be debt-free, and how much interest each strategy costs",
                style = MaterialTheme.typography.labelSmall,
                color = MMTheme.colors.textSecondary,
            )
        }
    }
}

/** One retired account, with what's left on it and a way back. */
@Composable
private fun ArchivedAccountRow(row: AccountWithBalance, hidden: Boolean, onRestore: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(row.account.name, style = MaterialTheme.typography.bodyMedium, color = MMTheme.colors.textSecondary)
            MetaLabel(accountTypeLabel(row.account.type) + " · " + moneyLabel(row.balance, row.account.currencyCode, hidden))
        }
        TextButton(onClick = onRestore) { Text(stringResource(R.string.subscriptions_restore)) }
    }
}

/**
 * Money in the ledger that belongs to no account, and so appears in no balance.
 *
 * Without this the total is simply invisible: a capture whose card number the
 * app could not match to an account is filed, counted in analytics, and missing
 * from every balance, with nothing on screen to say so. Tapping opens the
 * Activity tab already filtered to those rows, which is where they get fixed.
 */
@Composable
private fun UnassignedCard(
    unassigned: UnassignedTotal,
    hidden: Boolean,
    onClick: () -> Unit,
    onHistoryOnly: () -> Unit,
) {
    MMCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                if (unassigned.entryCount == 1) {
                    "1 transaction isn't in any account"
                } else {
                    "${unassigned.entryCount} transactions aren't in any account"
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MMTheme.colors.textPrimary,
            )
            unassigned.totalsByCurrency.forEach { (code, total) ->
                Text(
                    moneyLabel(total, code, hidden),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MMTheme.colors.textSecondary,
                )
            }
            Text(
                "They're counted in analytics but in no balance. Tap to assign them.",
                style = MaterialTheme.typography.bodySmall,
                color = MMTheme.colors.textSecondary,
            )
            TextButton(onClick = onHistoryOnly) { Text(stringResource(R.string.accounts_before_i_started_tracking)) }
        }
    }
}

/**
 * Sets old unassigned transactions aside as "history only": they stay in
 * Activity and in spending reports but stop being reported as unassigned.
 * The choices and their counts come from [HistoryOnlyPlanner].
 */
@Composable
private fun HistoryOnlyDialog(
    options: List<HistoryOnlyPlanner.Option>,
    onDismiss: () -> Unit,
    onConfirm: (List<Long>) -> Unit,
) {
    var picked by remember { mutableStateOf(HistoryOnlyPlanner.default(options)?.scope) }
    val chosen = options.firstOrNull { it.scope == picked }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.accounts_before_i_started_tracking_2)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Transactions you mark stay in Activity and in spending reports, in no account. " +
                        "The app stops asking you to assign them. You can undo it from the transaction.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
                options.forEach { option ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { picked = option.scope },
                    ) {
                        androidx.compose.material3.RadioButton(
                            selected = picked == option.scope,
                            onClick = { picked = option.scope },
                        )
                        Text(historyOptionLabel(option), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { chosen?.let { onConfirm(it.transactionIds) } },
                enabled = (chosen?.count ?: 0) > 0,
            ) { Text(stringResource(R.string.transactions_mark_as_history_only)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

private fun historyOptionLabel(option: HistoryOnlyPlanner.Option): String {
    val which = when (option.scope) {
        HistoryOnlyPlanner.Scope.BEFORE_TRACKING ->
            "Before ${option.beforeMillis?.asDate().orEmpty()}, your earliest balance update"
        HistoryOnlyPlanner.Scope.OLDER_THAN_30_DAYS -> "Older than 30 days"
        HistoryOnlyPlanner.Scope.ALL -> "All of them"
    }
    return "$which (${option.count})"
}

/**
 * Reconciles a drifted balance: the user types the account's real balance and a
 * single "Balance adjustment" entry is posted for the difference. Nothing happens
 * when the numbers already match.
 */
@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun AdjustBalanceDialog(
    row: AccountWithBalance,
    onDismiss: () -> Unit,
    onConfirm: (BigDecimal, BalanceChangeReason, String?) -> Unit,
) {
    val hidden = LocalHideBalances.current
    val account = row.account
    var text by remember { mutableStateOf(row.balance.setScale(2, RoundingMode.HALF_UP).toPlainString()) }
    // The reason is required: it is what the account's history says about this correction.
    var reason by remember { mutableStateOf<BalanceChangeReason?>(null) }
    var note by remember { mutableStateOf("") }
    val target = parseMoneyInput(text)
    val current = row.balance.setScale(2, RoundingMode.HALF_UP)
    val delta = target?.setScale(2, RoundingMode.HALF_UP)?.subtract(current)

    AlertDialog(
        onDismissRequest = onDismiss,
        // Glass overlay: translucent container + hairline border, with a real
        // backdrop blur on API 31+ (falls back to a more opaque surface below).
        modifier = Modifier.glassSurface(AlertDialogDefaults.shape),
        containerColor = Color.Transparent,
        title = { Text(stringResource(R.string.accounts_adjust_balance), style = MaterialTheme.typography.titleLarge) },
        text = {
            GlassDialogBackdrop()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "“${account.name}” currently computes to ${moneyLabel(row.balance, account.currencyCode, hidden)} " +
                        "from its opening balance and transactions. Enter the real balance and a matching " +
                        "“Balance adjustment” entry is added so they line up.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { MetaLabel("Actual balance (${account.currencyCode})") },
                    supportingText = { Text(stringResource(R.string.accounts_use_a_negative_number_for)) },
                    singleLine = true,
                    isError = target == null,
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MMTheme.colors.surface,
                        focusedContainerColor = MMTheme.colors.surface,
                        unfocusedBorderColor = MMTheme.colors.borderSubtle,
                        focusedBorderColor = MMTheme.colors.borderStrong,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                MetaLabel("Why is it different?")
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    BalanceChangeReason.orderedFor(account.type).forEach { option ->
                        MMFilterChip(label = option.label, selected = reason == option, onClick = { reason = option })
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { MetaLabel("Note (optional)") },
                    singleLine = true,
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MMTheme.colors.surface,
                        focusedContainerColor = MMTheme.colors.surface,
                        unfocusedBorderColor = MMTheme.colors.borderSubtle,
                        focusedBorderColor = MMTheme.colors.borderStrong,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                when {
                    delta == null -> Unit
                    delta.signum() == 0 -> Text(
                        "Already matches — no adjustment needed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MMTheme.colors.textSecondary,
                    )
                    else -> {
                        val credit = delta.signum() > 0
                        Text(
                            (if (credit) "Adds a credit of +" else "Adds a debit of −") +
                                moneyLabel(delta.abs(), account.currencyCode, hidden) + ".",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (credit) MMTheme.colors.moneyIn else MMTheme.colors.danger,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = delta != null && delta.signum() != 0 && reason != null,
                onClick = { if (target != null) reason?.let { onConfirm(target, it, note.trim().ifEmpty { null }) } },
            ) { Text(stringResource(R.string.accounts_adjust)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

@Composable
private fun LoanLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        MetaLabel(label)
        Text(
            value,
            style = MaterialTheme.typography.labelSmall,
            color = MMTheme.colors.textPrimary,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** Light, non-advisory heuristic to prompt the user to review an early settlement. */
private fun settlementRecommendation(a: Account): String? {
    val rate = a.profitRatePa ?: return null
    val outstanding = a.outstandingBalance ?: return null
    if (outstanding.signum() <= 0) return null
    return if (rate >= 5.0) {
        "High profit rate — review early settlement; it may beat the ~1% fee."
    } else {
        "Low profit rate — early settlement rarely worth the fee."
    }
}


/** Net worth over 7D / 1M / 1Y / Max as one line, with the change over the window. */
@Composable
private fun WealthCard(viewModel: WealthViewModel = viewModel(factory = AppViewModelProvider.Factory)) {
    val wealth by viewModel.state.collectAsStateWithLifecycle()
    val hidden by viewModel.hideBalances.collectAsStateWithLifecycle()
    val colors = com.xemmy.mmbank.ui.theme.MMTheme.colors
    com.xemmy.mmbank.ui.designsystem.MMCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.insights_net_worth), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
            Text(
                wealth.latest?.let { com.xemmy.mmbank.ui.designsystem.moneyLabel(it, wealth.currency, hidden) } ?: "…",
                style = MaterialTheme.typography.headlineSmall,
                color = colors.textPrimary,
            )
            wealth.change?.let { change ->
                val sign = if (change > 0.005) "+" else if (change < -0.005) "\u2212" else ""
                Text(
                    "$sign${com.xemmy.mmbank.ui.designsystem.moneyLabel(kotlin.math.abs(change), wealth.currency, hidden)} over ${wealth.range.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
            androidx.compose.runtime.CompositionLocalProvider(
                com.xemmy.mmbank.ui.designsystem.LocalHideBalances provides hidden,
            ) {
                com.xemmy.mmbank.ui.designsystem.Sparkline(
                    values = wealth.values,
                    title = "Net worth over ${wealth.range.label}",
                    valueLabel = { com.xemmy.mmbank.ui.designsystem.moneyLabel(it, wealth.currency, hidden) },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.xemmy.mmbank.domain.account.WealthRange.entries.forEach { r ->
                    com.xemmy.mmbank.ui.designsystem.MMFilterChip(label = r.label, selected = wealth.range == r, onClick = { viewModel.setRange(r) })
                }
            }
        }
    }
}

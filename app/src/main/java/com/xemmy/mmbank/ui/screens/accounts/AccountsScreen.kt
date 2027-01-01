package com.xemmy.mmbank.ui.screens.accounts

import com.xemmy.mmbank.domain.ledger.OwnMove
import com.xemmy.mmbank.domain.account.NetWorthScope
import com.xemmy.mmbank.domain.model.Currencies
import com.xemmy.mmbank.ui.designsystem.DialogKind
import com.xemmy.mmbank.ui.designsystem.MMAlertDialog
import com.xemmy.mmbank.ui.designsystem.MMAlertDialogShape
import com.xemmy.mmbank.ui.designsystem.MMDialog
import com.xemmy.mmbank.ui.designsystem.MMKeyboard
import com.xemmy.mmbank.ui.designsystem.MMRadioRow
import com.xemmy.mmbank.ui.designsystem.SignedMoneyField
import com.xemmy.mmbank.ui.designsystem.last
import com.xemmy.mmbank.ui.navigation.AppTab
import com.xemmy.mmbank.ui.screens.transactions.glassFieldColors
import com.xemmy.mmbank.ui.util.OnTabReselected
import com.xemmy.mmbank.ui.util.backToTop
import com.xemmy.mmbank.ui.designsystem.MMProgressBar
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.R
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.ui.graphics.vector.ImageVector
import com.xemmy.mmbank.ui.designsystem.EmptyState
import com.xemmy.mmbank.ui.designsystem.LoadingState
import com.xemmy.mmbank.ui.util.rowEndAlign
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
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
import com.xemmy.mmbank.ui.theme.rowEdgeGlow
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.AmountInput
import java.math.BigDecimal
import com.xemmy.mmbank.domain.account.HistoryOnlyPlanner
import com.xemmy.mmbank.domain.account.AccountUpsertResolver
import com.xemmy.mmbank.domain.account.BalanceChangeReason
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.domain.ledger.IntegrityChecker
import com.xemmy.mmbank.domain.account.CreditCardStatusCalculator
import com.xemmy.mmbank.ui.designsystem.MMAddButton
import com.xemmy.mmbank.ui.designsystem.rememberAddButtonState
import com.xemmy.mmbank.ui.util.days
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.rememberNewRowSpotlight
import com.xemmy.mmbank.ui.util.rememberOpenRow
import com.xemmy.mmbank.ui.util.rememberTopPinnedListState
import com.xemmy.mmbank.ui.util.spotlight

@Composable
fun AccountsScreen(
    onOpenUnassigned: () -> Unit = {},
    onOpenIntegrity: () -> Unit = {},
    onOpenDebtPlanner: () -> Unit = {},
    onOpenHistory: (Long) -> Unit = {},
    viewModel: AccountsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state = viewModel.uiState.collectAsStateWithLifecycle().value
    val rows = state.rows
    val loadError = viewModel.loadError.collectAsStateWithLifecycle().value
    val hidden = viewModel.hideBalances.collectAsStateWithLifecycle().value
    val exchangeAdded = viewModel.exchangeAdded.collectAsStateWithLifecycle().value
    // null = closed; an Account with id 0 = "new"; an existing Account = "edit".
    // The blank one stands in for a new account when the form comes back after Android closed the app:
    // the form itself remembers what was typed in it.
    val editable = remember(rows) { rows.map { it.account } + Account(name = "", type = AccountType.CHECKING, currencyCode = "") }
    var editing by rememberOpenRow(editable) { it.id }
    // The account row whose balance is being corrected; null = dialog closed.
    var adjusting by rememberOpenRow(rows) { it.account.id }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    // The quick-add sheet, and the full form's "this already exists" prompt (typed account + what matched).
    var quickAdding by rememberSaveable { mutableStateOf(false) }
    var duplicate by remember { mutableStateOf<Pair<Account, AccountUpsertResolver.Result>?>(null) }
    // The unknown-ending suggestion being added as a new account / linked to an existing one.
    var addingSuggestion by rememberOpenRow(state.suggestions) { "${it.digits}_${it.currencyCode}" }
    var linkingSuggestion by remember { mutableStateOf<com.xemmy.mmbank.domain.account.UnknownAccountSuggestions.Suggestion?>(null) }
    var historyDialogOpen by remember { mutableStateOf(false) }

    val listState = rememberTopPinnedListState(loadError != null, rows.isEmpty())
    val newRow = rememberNewRowSpotlight(listState, rows.map { it.account.id }.takeIf { state.loaded })
    val addButton = rememberAddButtonState()

    addingSuggestion?.let { suggestion ->
        AddFromSuggestionDialog(
            suggestion = suggestion,
            onDismiss = { addingSuggestion = null },
            onConfirm = { name, type, limit ->
                newRow.expect()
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
        modifier = Modifier.nestedScroll(addButton.scrolling),
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0),
        // The app root paints the background (theme and Settings → Appearance).
        containerColor = Color.Transparent,
        contentColor = MMTheme.colors.textPrimary,
        floatingActionButton = { MMAddButton({ quickAdding = true }, stringResource(R.string.cd_add_account), addButton) },
    ) { padding ->
        OnTabReselected(AppTab.ACCOUNTS) { animate ->
            listState.backToTop(animate)
            addButton.show()
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            // Bottom clearance so the "+" never floats over the last card.
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = com.xemmy.mmbank.ui.theme.MMSpacing.fabClearance),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            loadError?.let { error ->
                item {
                    Text(
                        error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            if (rows.isNotEmpty()) {
                item(key = "wealth") { WealthCard() }
            }
            if (rows.isEmpty()) {
                item(key = "empty") {
                    when {
                        state.loaded -> EmptyState(
                            title = stringResource(R.string.accounts_empty_title),
                            icon = Icons.Filled.AccountBalanceWallet,
                            body = stringResource(R.string.accounts_no_accounts_yet_add_your_checking_accoun),
                            actionLabel = stringResource(R.string.cd_add_account),
                            onAction = { quickAdding = true },
                        )
                        loadError == null -> LoadingState()
                    }
                }
            }
            if (state.integrity.actionableCount > 0) {
                item(key = "integrity_summary") {
                    IntegritySummaryCard(count = state.integrity.actionableCount, onClick = onOpenIntegrity)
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
            items(rows, key = { it.account.id }) { row ->
                AccountCard(
                    row = row,
                    reconciliation = state.integrity.reconciliations[row.account.id],
                    hidden = hidden,
                    countedByExchange = exchangeAdded && !row.account.excludeFromTotals &&
                        OwnMove.standsFor(row.account, NetWorthScope.EXCHANGE),
                    onEdit = { editing = row.account },
                    onAdjust = { adjusting = row },
                    onHistory = { onOpenHistory(row.account.id) },
                    onArchive = { viewModel.archive(row.account) },
                    onDelete = { viewModel.delete(row.account) },
                    modifier = Modifier.spotlight(row.account.id in newRow.lit),
                )
            }
            // The accounts are what this tab is opened for, so these two follow them.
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
            val owedDebts = rows.count { r ->
                (r.account.type == AccountType.CREDIT_CARD || r.account.type == AccountType.LOAN) &&
                    (r.balance.signum() < 0 || (r.account.outstandingBalance?.signum() ?: 0) > 0)
            }
            if (owedDebts > 0) {
                item(key = "debt_planner") {
                    DebtPlannerEntryCard(debts = owedDebts, onClick = onOpenDebtPlanner)
                }
            }
            if (state.archived.isNotEmpty()) {
                item(key = "archived_header") {
                    TextButton(onClick = { showArchived = !showArchived }) {
                        Text(
                            if (showArchived) stringResource(R.string.accounts_hide_archived, state.archived.size) else stringResource(R.string.accounts_show_archived, state.archived.size),
                            color = MMTheme.colors.textSecondary,
                        )
                    }
                }
                if (showArchived) {
                    items(state.archived, key = { "archived_${it.account.id}" }) { row ->
                        ArchivedAccountRow(row = row, hidden = hidden, onRestore = { newRow.expect(); viewModel.unarchive(row.account) })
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
                    newRow.expect()
                    viewModel.save(saved)
                    editing = null
                } else {
                    duplicate = saved to dup
                }
            },
        )
    }

    if (quickAdding) {
        QuickAddAccountDialog(
            defaultCurrency = viewModel.defaultCurrency,
            hidden = hidden,
            plan = viewModel::planQuickAdd,
            onCreate = { newRow.expect(); viewModel.save(it) },
            onUpdate = { plan, updateBalance -> newRow.expect(); viewModel.applyUpdate(plan, updateBalance) },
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
        val saveAnyway = DuplicateAction(if (isNew) stringResource(R.string.accounts_create_a_separate_account) else stringResource(R.string.accounts_save_anyway)) {
            newRow.expect()
            viewModel.save(saved)
            duplicate = null
            editing = null
        }
        val say = rememberSay()
        fun updateIt(existing: Account, matchedOn: AccountUpsertResolver.MatchedOn) = DuplicateAction(
            if (existing.archived) say("accounts_restore_and_update", "Restore and update %1\$s", existing.name)
            else say("accounts_update", "Update %1\$s", existing.name),
            primary = true,
        ) {
            newRow.expect()
            viewModel.mergeInto(existing, matchedOn, saved)
            duplicate = null
            editing = null
        }
        when (result) {
            is AccountUpsertResolver.Result.Existing -> DuplicateAccountDialog(
                title = stringResource(R.string.accounts_you_already_have, result.account.name),
                lines = listOf(
                    stringResource(R.string.accounts_matched_on, result.matchedOn.label(rememberSay())),
                    if (isNew) stringResource(R.string.accounts_updating_fills_in_its_missing_details_it) else stringResource(R.string.accounts_saving_would_leave_two_accounts_with_the),
                ),
                actions = listOfNotNull(if (isNew) updateIt(result.account, result.matchedOn) else null, saveAnyway),
                onCancel = { duplicate = null },
            )
            is AccountUpsertResolver.Result.Ambiguous -> DuplicateAccountDialog(
                title = stringResource(R.string.accounts_which_one_is_it),
                lines = listOf(stringResource(R.string.accounts_several_accounts_match_the, result.matchedOn.label(rememberSay()))),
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
    /** A connected exchange counts this account's money in net worth already. */
    countedByExchange: Boolean,
    onEdit: () -> Unit,
    onAdjust: () -> Unit,
    onHistory: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier,
) {
    val a = row.account
    var confirmingDelete by remember { mutableStateOf(false) }
    var confirmingArchive by remember { mutableStateOf(false) }
    // Edge glow (spec 5.3): the account's brand origin, or a neutral slate
    // for accounts with none registered.
    val originTone = GlowTones.forAccountOrigin(a.name, a.bankName) ?: GlowTone.SYSTEM_SLATE
    MMCard(
        modifier = modifier
            .fillMaxWidth()
            // Loan-section expansion and edits glide instead of snapping.
            .animateContentSize(),
        // A tap shows the account's payments (the usual intent); editing is the button below.
        onClick = onHistory,
    ) {
        Column(Modifier.rowEdgeGlow(originTone)) {
            Row(verticalAlignment = Alignment.Top) {
                RowAvatar(name = a.bankName ?: a.name, tone = originTone, size = 40.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        a.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MMTheme.colors.textPrimary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    MetaLabel(
                        joinText(accountDetails(a, rememberSay())),
                        maxLines = 2,
                    )
                    val headline = accountHeadline(a.type, row.balance, a.outstandingBalance)
                    MoneyText(
                        amount = balanceMagnitude(headline.amount),
                        currencyCode = a.currencyCode,
                        kind = balanceKind(headline.amount),
                        hidden = hidden,
                        color = if (!hidden && headline.amount.signum() < 0) MMTheme.colors.danger else MMTheme.colors.textPrimary,
                        style = MaterialTheme.typography.titleLarge,
                        fitWidth = true,
                        figure = true,
                    )
                    if (headline.stillOwed) {
                        Text(
                            stringResource(R.string.accounts_still_owed),
                            style = MaterialTheme.typography.labelSmall,
                            color = MMTheme.colors.textSecondary,
                        )
                    }
                }
                AccountMenu(
                    name = a.name,
                    onEdit = onEdit,
                    onAdjust = onAdjust,
                    onArchive = { confirmingArchive = true },
                    onDelete = { confirmingDelete = true },
                )
            }

            if (countedByExchange) {
                Text(
                    stringResource(R.string.accounts_counted_by_exchange, NetWorthScope.EXCHANGE),
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
            }

            if (row.approximate && !hidden) {
                Text(
                    stringResource(R.string.accounts_includes_foreign_currency_charges_conver),
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
            }

            reconciliation?.let { BankCheckLine(it, a.currencyCode, hidden) }

            row.card?.let { CardStatusBlock(it, a.currencyCode, hidden) }

            // Only a loan has these: a card's own figures are in its status block above.
            if (a.type == AccountType.LOAN) LoanBlock(a, row.balance, hidden)
        }
    }

    if (confirmingArchive) {
        MMDialog(
            title = stringResource(R.string.accounts_archive_this_account),
            text = if (row.balance.signum() == 0) {
                stringResource(R.string.accounts_moves_to_archived_out_of_your_lists_and, a.name)
            } else {
                stringResource(R.string.accounts_still_shows_archiving_keeps_that_in_your, a.name, moneyLabel(row.balance, a.currencyCode, hidden))
            },
            confirmLabel = stringResource(R.string.goals_archive),
            onConfirm = { onArchive(); confirmingArchive = false },
            onDismiss = { confirmingArchive = false },
        )
    }

    if (confirmingDelete) {
        MMDialog(
            title = stringResource(R.string.accounts_delete_this_account),
            text = stringResource(R.string.accounts_screen_will_be_removed_from_your, a.name),
            confirmLabel = stringResource(R.string.bills_delete),
            onConfirm = { onDelete(); confirmingDelete = false },
            onDismiss = { confirmingDelete = false },
            kind = DialogKind.DESTRUCTIVE,
        )
    }
}

/** Everything that changes an account, in one place, so the card's name gets the whole line. */
@Composable
private fun AccountMenu(
    name: String,
    onEdit: () -> Unit,
    onAdjust: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }

    @Composable
    fun entry(label: String, icon: ImageVector, tint: Color = MMTheme.colors.textSecondary, onClick: () -> Unit) = DropdownMenuItem(
        text = { Text(label, color = if (tint == MMTheme.colors.danger) tint else MMTheme.colors.textPrimary) },
        leadingIcon = { Icon(icon, contentDescription = null, tint = tint) },
        onClick = { open = false; onClick() },
    )

    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.cd_more_for, name), tint = MMTheme.colors.textSecondary)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            entry(stringResource(R.string.accounts_edit_details), Icons.Filled.Edit, onClick = onEdit)
            entry(stringResource(R.string.cd_adjust_balance), Icons.Filled.Tune, onClick = onAdjust)
            entry(stringResource(R.string.cd_archive_account), Icons.Filled.Archive, onClick = onArchive)
            entry(stringResource(R.string.cd_delete_account), Icons.Filled.Delete, tint = MMTheme.colors.danger, onClick = onDelete)
        }
    }
}

/** A loan's terms, as the user entered them. What is still owed is the card's headline. */
@Composable
private fun LoanBlock(a: Account, balance: BigDecimal, hidden: Boolean) {
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        a.nextInstallmentAmount?.let {
            val due = a.dueDayOfMonth?.takeIf { !hidden }?.let { d -> stringResource(R.string.accounts_due_day_n, d.toString()) }
            CardLine(
                stringResource(R.string.accounts_next_installment),
                joinText(listOfNotNull(moneyLabel(it, a.currencyCode, hidden), due)),
            )
        }
        a.profitRatePa?.let {
            CardLine(
                stringResource(R.string.accounts_profit_rate),
                stringResource(R.string.accounts_rate_a_year, String.format(java.util.Locale.US, "%.2f%%", it)),
            )
        }
        a.maturityDateMillis?.let { CardLine(stringResource(R.string.accounts_maturity), rememberDateText().date(it)) }
        a.earlySettlementFeeEstimate?.takeIf { it.signum() > 0 }?.let {
            CardLine(
                stringResource(R.string.accounts_est_early_settlement_fee),
                stringResource(R.string.accounts_about_share_of_owed, moneyLabel(it, a.currencyCode, hidden), "1%"),
            )
        }
        // The headline is the figure the user entered, so say so when the ledger holds something else.
        if (accountHeadline(a.type, balance, a.outstandingBalance).stillOwed && balance.signum() != 0) {
            CardLine(
                stringResource(R.string.accounts_balance_in_the_app),
                (if (!hidden && balance.signum() < 0) "\u2212" else "") + moneyLabel(balance.abs(), a.currencyCode, hidden),
            )
        }
        settlementRecommendation(a)?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = MMTheme.colors.textSecondary)
        }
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
            MMProgressBar(
                fraction = used.toFloat(),
                tone = when {
                    used > 0.9 -> MMTone.DANGER
                    used > 0.3 -> MMTone.WARNING
                    else -> null
                },
            )
            CardLine(
                stringResource(R.string.accounts_available),
                stringResource(
                    R.string.accounts_available_of_limit,
                    money(card.available ?: BigDecimal.ZERO),
                    money(card.creditLimit ?: BigDecimal.ZERO),
                    String.format(java.util.Locale.US, "%.0f", used * 100),
                ),
            )
        }
        card.statementBalance?.let { CardLine(stringResource(R.string.accounts_last_statement), money(it)) }
        CardLine(stringResource(R.string.accounts_spent_this_cycle), money(card.spentThisCycle))
        val overdue = card.status == CreditCardStatusCalculator.Status.OVERDUE
        when (card.status) {
            CreditCardStatusCalculator.Status.NOTHING_OWED -> CardNote(stringResource(R.string.accounts_nothing_owed))
            CreditCardStatusCalculator.Status.PAID -> CardNote(stringResource(R.string.accounts_statement_paid))
            CreditCardStatusCalculator.Status.NO_DUE_DATE ->
                CardNote(stringResource(R.string.accounts_owed_set_due_day, money(card.amountDue)))
            else -> {
                val days = card.daysUntilDue ?: 0L
                CardLine(
                    stringResource(R.string.accounts_payment_due),
                    joinText(
                        listOf(
                            if (card.estimated) stringResource(R.string.accounts_all_owed, money(card.amountDue)) else money(card.amountDue),
                            when {
                                days < 0 -> stringResource(R.string.accounts_overdue_by_d, rememberSay().days(-days))
                                days == 0L -> stringResource(R.string.due_when_today)
                                days == 1L -> stringResource(R.string.due_when_tomorrow)
                                else -> stringResource(R.string.accounts_due_d, card.dueDate?.let { rememberDateText().short(it) } ?: "—", rememberSay().days(days))
                            },
                        ),
                    ),
                    color = if (overdue) MaterialTheme.colorScheme.error else MMTheme.colors.textPrimary,
                )
            }
        }
    }
}

@Composable
private fun CardNote(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MMTheme.colors.textPrimary)
}

/**
 * One line on an account card: does the app's balance agree with the one the
 * bank last printed? Silent when the bank has never reported one.
 */
@Composable
private fun BankCheckLine(rec: IntegrityChecker.Reconciliation, currency: String, hidden: Boolean) {
    val asOf = rec.asOfMillis?.let { rememberDateText().date(it) }
    when (rec.status) {
        IntegrityChecker.Status.MATCHES -> Text(
            stringResource(R.string.accounts_matches_your_bank, asOf.orEmpty()),
            style = MaterialTheme.typography.labelSmall,
            color = MMTheme.colors.textSecondary,
            modifier = Modifier.padding(top = 4.dp),
        )
        IntegrityChecker.Status.DIFFERS -> Text(
            (rec.drift?.abs()?.let { moneyLabel(it, currency, hidden) } ?: "").let { drift ->
                if (asOf != null) stringResource(R.string.accounts_differs_from_bank_as_of, drift, asOf)
                else stringResource(R.string.accounts_differs_from_bank, drift)
            },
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
                pluralStringResource(R.plurals.accounts_things_to_check, count, count),
                style = MaterialTheme.typography.titleSmall,
                color = MMTheme.colors.textPrimary,
            )
            Text(
                stringResource(R.string.accounts_tap_to_see_what_doesn_t_add_up),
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
                pluralStringResource(R.plurals.accounts_plan_paying_off, debts, debts),
                style = MaterialTheme.typography.titleSmall,
                color = MMTheme.colors.textPrimary,
            )
            Text(
                stringResource(R.string.accounts_see_when_you_d_be_debt_free_and_how_much),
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
            MetaLabel(joinText(listOf(accountTypeLabel(row.account.type, rememberSay()), moneyLabel(row.balance, row.account.currencyCode, hidden))))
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
                pluralStringResource(R.plurals.accounts_transactions_in_no_account, unassigned.entryCount, unassigned.entryCount),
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
                stringResource(R.string.accounts_they_re_counted_in_analytics_but_in_no_b),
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
    MMAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.accounts_before_i_started_tracking_2)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.accounts_transactions_you_mark_stay_in_activity_a),
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
                options.forEach { option ->
                    MMRadioRow(historyOptionLabel(option), selected = picked == option.scope, onClick = { picked = option.scope })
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

@Composable
private fun historyOptionLabel(option: HistoryOnlyPlanner.Option): String {
    val which = when (option.scope) {
        HistoryOnlyPlanner.Scope.BEFORE_TRACKING ->
            stringResource(R.string.accounts_history_before_tracking, option.beforeMillis?.let { rememberDateText().date(it) }.orEmpty())
        HistoryOnlyPlanner.Scope.OLDER_THAN_30_DAYS -> stringResource(R.string.accounts_history_older_than_30_days)
        HistoryOnlyPlanner.Scope.ALL -> stringResource(R.string.accounts_history_all_of_them)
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
    // With Hide balances on, the field starts empty: the figure in it is the one being hidden.
    var text by rememberSaveable { mutableStateOf(if (hidden) "" else AmountInput.fieldText(Currencies.rounded(row.balance, account.currencyCode))) }
    // The reason is required: it is what the account's history says about this correction.
    var reason by rememberSaveable { mutableStateOf<BalanceChangeReason?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    val target = parseMoneyInput(text)
    val current = Currencies.rounded(row.balance, account.currencyCode)
    val delta = target?.let { Currencies.rounded(it, account.currencyCode) }?.subtract(current)

    MMAlertDialog(
        onDismissRequest = onDismiss,
        form = true,
        // Glass overlay: translucent container + hairline border, with a real
        // backdrop blur on API 31+ (falls back to a more opaque surface below).
        modifier = Modifier.glassSurface(MMAlertDialogShape),
        containerColor = Color.Transparent,
        title = { Text(stringResource(R.string.accounts_adjust_balance), style = MaterialTheme.typography.titleLarge) },
        text = {
            GlassDialogBackdrop()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.accounts_currently_computes_to_from_its_opening_b, account.name, moneyLabel(row.balance, account.currencyCode, hidden)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SignedMoneyField(
                    value = text,
                    onValueChange = { text = it },
                    label = stringResource(R.string.accounts_actual_balance, account.currencyCode),
                    supporting = stringResource(R.string.accounts_use_a_negative_number_for),
                    isError = text.isNotBlank() && target == null,
                    colors = glassFieldColors(),
                )
                MetaLabel(stringResource(R.string.accounts_why_is_it_different))
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    BalanceChangeReason.orderedFor(account.type).forEach { option ->
                        MMFilterChip(label = option.label(rememberSay()), selected = reason == option, onClick = { reason = option })
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.transaction_editor_note_optional)) },
                    singleLine = true,
                    keyboardOptions = MMKeyboard.Sentence.last(),
                    colors = glassFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                when {
                    delta == null -> Unit
                    delta.signum() == 0 -> Text(
                        stringResource(R.string.accounts_already_matches_no_adjustment_needed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MMTheme.colors.textSecondary,
                    )
                    else -> {
                        val credit = delta.signum() > 0
                        val change = moneyLabel(delta.abs(), account.currencyCode, hidden)
                        Text(
                            stringResource(R.string.accounts_adjust_adds, if (hidden) change else (if (credit) "+" else "−") + change),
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

/** One "label … value" line; values line up at the card's far edge and wrap there. */
@Composable
private fun CardLine(label: String, value: String, color: Color = MMTheme.colors.textPrimary) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MMTheme.colors.textSecondary,
            modifier = Modifier.widthIn(max = 140.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            textAlign = rowEndAlign(),
            modifier = Modifier.weight(1f),
        )
    }
}

/** Light, non-advisory heuristic to prompt the user to review an early settlement. */
@Composable
private fun settlementRecommendation(a: Account): String? {
    val rate = a.profitRatePa ?: return null
    val outstanding = a.outstandingBalance ?: return null
    if (outstanding.signum() <= 0) return null
    return if (rate >= 5.0) {
        stringResource(R.string.accounts_settlement_high_rate, "1%")
    } else {
        stringResource(R.string.accounts_settlement_low_rate)
    }
}


/** Net worth over 7D / 1M / 1Y / Max as one line, with the change over the window. */
@Composable
private fun WealthCard(viewModel: WealthViewModel = viewModel(factory = AppViewModelProvider.Factory)) {
    val wealth = viewModel.state.collectAsStateWithLifecycle().value
    val hidden = viewModel.hideBalances.collectAsStateWithLifecycle().value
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
                    stringResource(R.string.accounts_over, sign + com.xemmy.mmbank.ui.designsystem.moneyLabel(kotlin.math.abs(change), wealth.currency, hidden), wealth.range.label(rememberSay())),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
            androidx.compose.runtime.CompositionLocalProvider(
                com.xemmy.mmbank.ui.designsystem.LocalHideBalances provides hidden,
            ) {
                com.xemmy.mmbank.ui.designsystem.Sparkline(
                    values = wealth.values,
                    title = stringResource(R.string.accounts_net_worth_over, wealth.range.label(rememberSay())),
                    valueLabel = { com.xemmy.mmbank.ui.designsystem.moneyLabel(it, wealth.currency, hidden) },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.xemmy.mmbank.domain.account.WealthRange.entries.forEach { r ->
                    com.xemmy.mmbank.ui.designsystem.MMFilterChip(label = r.label(rememberSay()), selected = wealth.range == r, onClick = { viewModel.setRange(r) })
                }
            }
        }
    }
}

package com.xemmy.mmbank.ui.screens.bills

import androidx.compose.ui.text.input.ImeAction
import com.xemmy.mmbank.ui.designsystem.ButtonText
import com.xemmy.mmbank.ui.designsystem.DialogKind
import com.xemmy.mmbank.ui.designsystem.MMAlertDialog
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMDialog
import com.xemmy.mmbank.ui.designsystem.MMKeyboard
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.recurrenceLabelRes
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.AmountInput
import com.xemmy.mmbank.ui.designsystem.parseMoneyInput
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.intelligence.BillDetector
import com.xemmy.mmbank.domain.intelligence.BillEdit
import com.xemmy.mmbank.domain.intelligence.BillHistory
import com.xemmy.mmbank.domain.intelligence.BillReminders
import com.xemmy.mmbank.domain.model.Bill
import com.xemmy.mmbank.domain.model.BillRecurrence
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.components.CurrencyField
import com.xemmy.mmbank.ui.designsystem.DialogList
import com.xemmy.mmbank.ui.designsystem.MoneyText
import com.xemmy.mmbank.ui.theme.MMTheme
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.xemmy.mmbank.ui.designsystem.EmptyState
import com.xemmy.mmbank.ui.designsystem.LoadingState
import com.xemmy.mmbank.ui.designsystem.MMFieldPair
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.MoneyField
import com.xemmy.mmbank.ui.screens.paid.PaidDialogHost
import com.xemmy.mmbank.ui.screens.paid.PaidFlow
import com.xemmy.mmbank.ui.screens.paylater.DatePickField
import com.xemmy.mmbank.ui.util.dueLabel
import com.xemmy.mmbank.ui.util.offMain
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.rememberNewRowSpotlight
import com.xemmy.mmbank.ui.util.rememberOpenRow
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.rememberTopPinnedListState
import com.xemmy.mmbank.ui.util.rememberUndoSnackbar
import com.xemmy.mmbank.ui.util.spotlight
import com.xemmy.mmbank.util.forEachThenFail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

data class BillsUiState(
    val bills: List<Bill> = emptyList(),
    val currency: String = "USD",
    /** Telecom / utility providers paid most months that are not tracked yet. */
    val suggestions: List<BillDetector.DetectedBill> = emptyList(),
    /** Bill payments recorded twice (bank SMS + provider receipt) before they were merged at capture. */
    val duplicateCount: Int = 0,
    /** False until the bills were read once, so an empty list is not mistaken for "no bills". */
    val loaded: Boolean = false,
)

/** What a bill was paid so far, newest first, and the earlier payments its line could still take. */
data class BillPayments(
    val counted: List<com.xemmy.mmbank.domain.model.Transaction>,
    val toAdd: List<com.xemmy.mmbank.domain.model.Transaction>,
)

class BillsViewModel(private val container: AppContainer) : ViewModel() {

    private val detected = MutableStateFlow<List<BillDetector.DetectedBill>>(emptyList())
    private val notBills = MutableStateFlow(container.shownPreferences.notBillIds)
    private val duplicates = MutableStateFlow<List<com.xemmy.mmbank.domain.intelligence.BillDuplicateFinder.Duplicate>>(emptyList())

    /** Real transactions, for each bill's payment history. */
    private val ledger = MutableStateFlow<List<com.xemmy.mmbank.domain.model.Transaction>>(emptyList())

    val uiState: StateFlow<BillsUiState> = combine(container.billRepository.observeAll(), detected, notBills, duplicates) { bills, found, hidden, dups ->
        BillsUiState(
            bills = bills,
            currency = container.preferences.defaultCurrency,
            suggestions = found.filter { d -> d.id !in hidden && bills.none { BillDetector.tracks(it, d) } },
            duplicateCount = dups.size,
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BillsUiState())

    init {
        // Paying a bill can change its payment history (and the ledger), so both are read again with the bills.
        viewModelScope.launch {
            container.billRepository.observeAll().catch { container.recordError("BillsViewModel.bills", it) }.collect { refreshDetection() }
        }
    }

    private fun refreshDetection() {
        viewModelScope.launch {
            runCatching {
                val rows = container.transactionRepository.getAllShown()
                ledger.value = rows
                offMain {
                    val twice = com.xemmy.mmbank.domain.intelligence.BillDuplicateFinder.pairs(rows)
                    detected.value = BillDetector.detect(rows, java.time.LocalDate.now(), duplicates = twice)
                    duplicates.value = twice
                }
            }.onFailure { container.recordError("BillsViewModel.detect", it) }
        }
    }

    /** The payments of [bill], followed while its history is open. */
    fun paymentsOf(bill: Bill): Flow<BillPayments> = ledger
        .map { rows -> BillPayments(BillHistory.paymentsFor(bill, rows), BillHistory.candidates(bill, rows, System.currentTimeMillis())) }
        .flowOn(Dispatchers.Default)

    /** Deletes the second copy of each doubly recorded bill payment, keeping its line number on the row that stays. */
    fun mergeDuplicates() {
        val pairs = duplicates.value
        viewModelScope.launch {
            container.userAction("BillsViewModel.mergeDuplicates") {
                pairs.forEachThenFail { d ->
                    container.transactionRepository.setBillRef(d.keep.id, d.ref)
                    container.transactionRepository.delete(d.remove.id)
                }
            }.await()
            refreshDetection()
        }
    }

    /** Tracks a detected provider as a monthly bill that its captured payments mark paid. */
    fun track(suggestion: BillDetector.DetectedBill) {
        container.userAction("BillsViewModel.track") { container.billRepository.save(BillDetector.toBill(suggestion, System.currentTimeMillis())) }
    }

    fun notABill(suggestion: BillDetector.DetectedBill) {
        val next = container.shownPreferences.notBillIds + suggestion.id
        container.shownPreferences.notBillIds = next
        notBills.value = next
    }

    /** Saves the bill form: a new bill, or the changes to [existing] (see [BillEdit.build]). */
    fun saveBill(existing: Bill?, name: String, amount: BigDecimal, currency: String, due: LocalDate, recurrence: BillRecurrence?, keepPayee: Boolean) {
        container.userAction("BillsViewModel.saveBill") {
            // The row as it is now: a payment may have moved it on while the form was open.
            val current = existing?.let { e -> container.billRepository.observeAll().first().firstOrNull { it.id == e.id } ?: return@userAction }
            BillEdit.build(
                existing = current,
                name = name,
                amount = amount,
                due = due,
                recurrence = recurrence,
                currency = currency,
                nowMillis = System.currentTimeMillis(),
                keepPayee = keepPayee,
            )?.let { container.billRepository.save(it) }
        }
    }

    /** The "Paid" button: which payment was it, and Undo. */
    val paid = PaidFlow(container)

    /** Attaches an earlier number-less payment to [bill]'s line so it counts in the bill's history. Spending totals are unchanged. */
    fun attachPayment(bill: Bill, tx: com.xemmy.mmbank.domain.model.Transaction) {
        val ref = bill.accountRef ?: return
        viewModelScope.launch {
            container.userAction("BillsViewModel.attachPayment") {
                container.transactionRepository.setBillRef(tx.id, ref)
                val latest = maxOf(bill.lastPaidMillis ?: 0L, tx.timestampMillis)
                container.billRepository.save(bill.copy(lastPaidMillis = latest))
            }.await()
            refreshDetection()
        }
    }

    fun delete(billId: Long) {
        container.userAction("BillsViewModel.delete") { container.billRepository.delete(billId) }
    }
}

/**
 * Bills: rent, EMI, utilities and one-off payments, each with a due date and an opt-in reminder
 * (Settings -> Notifications). The user's own bills come first; providers found in the ledger are
 * suggested underneath.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun BillsScreen(
    onBack: () -> Unit,
    /** Opens the transaction page prefilled from this bill; saving it also marks the bill paid. */
    onLogPayment: (Long) -> Unit = {},
    viewModel: BillsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state = viewModel.uiState.collectAsStateWithLifecycle().value
    var addOpen by rememberSaveable { mutableStateOf(false) }
    var editing by rememberOpenRow(state.bills) { it.id }
    val snackbar = rememberUndoSnackbar(viewModel.paid.events)
    var historyFor by remember { mutableStateOf<Bill?>(null) }
    // A bill brought back by Undo at the top of the list has to be seen, not scrolled past.
    val listState = rememberTopPinnedListState(state.duplicateCount > 0, state.bills.map { it.id })
    val newRow = rememberNewRowSpotlight(listState, state.bills.map { it.id }.takeIf { state.loaded })

    MMScaffold(
        title = stringResource(R.string.plan_entry_bills),
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbar) },
        addLabel = stringResource(R.string.cd_add_bill),
        onAdd = { addOpen = true },
    ) { padding ->
        if (!state.loaded) {
            LoadingState(Modifier.padding(padding))
        } else if (state.bills.isEmpty() && state.suggestions.isEmpty() && state.duplicateCount == 0) {
            EmptyState(
                title = stringResource(R.string.bills_empty_title),
                body = stringResource(R.string.bills_empty_body),
                icon = Icons.Filled.Receipt,
                modifier = Modifier.padding(padding),
                actionLabel = stringResource(R.string.cd_add_bill),
                onAction = { addOpen = true },
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = MMSpacing.fabClearance),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.duplicateCount > 0) {
                    item(key = "duplicates") {
                        MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    pluralStringResource(R.plurals.bills_recorded_twice, state.duplicateCount, state.duplicateCount.toString()),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    stringResource(R.string.bills_merge_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MMTheme.colors.textSecondary,
                                )
                                TextButton(onClick = viewModel::mergeDuplicates) { Text(stringResource(R.string.bills_merge)) }
                            }
                        }
                    }
                }
                items(state.bills, key = { it.id }) { bill ->
                    BillRow(
                        bill = bill,
                        modifier = Modifier.spotlight(bill.id in newRow.lit),
                        onOpen = { historyFor = bill },
                        onPaid = { viewModel.paid.askBill(bill.id) },
                        onEdit = { editing = bill },
                        onDelete = { viewModel.delete(bill.id) },
                    )
                }
                if (state.suggestions.isNotEmpty()) {
                    item(key = "suggested-header") {
                        Column(Modifier.padding(top = 8.dp)) {
                            Text(
                                stringResource(R.string.bills_suggested),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.semantics { heading() },
                            )
                            Text(
                                stringResource(R.string.bills_suggested_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MMTheme.colors.textSecondary,
                            )
                        }
                    }
                    items(state.suggestions, key = { "s-${it.id}" }) { suggestion ->
                        SuggestedBillRow(
                            suggestion,
                            otherLine = suggestion.accountRef == null &&
                                state.suggestions.any { it.providerKey == suggestion.providerKey && it.accountRef != null },
                            onTrack = { newRow.expect(); viewModel.track(suggestion) },
                            onNotABill = { viewModel.notABill(suggestion) },
                        )
                    }
                }
            }
        }
    }

    PaidDialogHost(viewModel.paid, onRecordBill = onLogPayment)
    historyFor?.let { shown ->
        // Re-read the bill so the dialog follows saves made while it is open.
        val live = state.bills.firstOrNull { it.id == shown.id } ?: shown
        val payments by remember(live) { viewModel.paymentsOf(live) }.collectAsStateWithLifecycle(null)
        payments?.let { found ->
            BillHistoryDialog(
                bill = live,
                payments = found.counted,
                candidates = found.toAdd,
                onAttach = { viewModel.attachPayment(live, it) },
                onDismiss = { historyFor = null },
            )
        }
    }

    if (addOpen || editing != null) {
        val bill = editing
        BillDialog(
            existing = bill,
            startCurrency = bill?.currencyCode ?: state.currency,
            onDismiss = { addOpen = false; editing = null },
            onSave = { name, amount, currency, due, recurrence, keepPayee ->
                if (bill == null) newRow.expect()
                viewModel.saveBill(bill, name, amount, currency, due, recurrence, keepPayee)
                addOpen = false
                editing = null
            },
        )
    }
}

@Composable
private fun BillRow(
    bill: Bill,
    modifier: Modifier,
    onOpen: () -> Unit,
    onPaid: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var confirming by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    if (confirming) {
        MMDialog(
            title = stringResource(R.string.bills_delete_bill),
            text = stringResource(R.string.bills_this_removes_the_bill_permanently),
            confirmLabel = stringResource(R.string.bills_delete),
            onConfirm = { confirming = false; onDelete() },
            onDismiss = { confirming = false },
            kind = DialogKind.DESTRUCTIVE,
        )
    }
    // Re-read when the date changes (midnight, or back from the background), so "due today" moves on.
    val today = com.xemmy.mmbank.ui.util.rememberCurrentDate()
    val now = remember(today) { System.currentTimeMillis() }
    val days = BillReminders.daysUntil(bill, now)
    // Its payments are recognised in Activity, so there is a history to show.
    val followsPayments = bill.providerKey != null || bill.payee != null

    MMCard(
        modifier.fillMaxWidth(),
        onClick = onOpen.takeIf { followsPayments },
        contentPadding = PaddingValues(0.dp),
    ) {
        Column(Modifier.padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Receipt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text(
                    bill.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.cd_more_for, bill.name))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.bills_edit_bill)) }, onClick = { menu = false; onEdit() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.bills_delete_bill_2)) }, onClick = { menu = false; confirming = true })
                    }
                }
            }
            MoneyText(
                amount = bill.amount.toDouble(),
                currencyCode = bill.currencyCode,
                kind = TransactionKind.TRANSFER,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fitWidth = true,
                figure = true,
            )
            Text(
                dueLabel(days, BillEdit.dueDate(bill), today, rememberSay()),
                style = MaterialTheme.typography.bodyLarge,
                color = if (days < 0) MMTheme.colors.danger else MMTheme.colors.textPrimary,
            )
            Text(
                joinText(
                    listOfNotNull(
                        stringResource(recurrenceLabelRes(bill.recurrence)),
                        stringResource(R.string.bills_usual_amount).takeIf { bill.providerKey != null },
                    ),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MMTheme.colors.textSecondary,
            )
            bill.payee?.takeIf { bill.providerKey == null && bill.recurrence != null }?.let { payee ->
                Text(
                    stringResource(R.string.bills_marks_itself, payee),
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
            }
            bill.lastPaidMillis?.let { paid ->
                Text(
                    stringResource(
                        if (followsPayments) R.string.bills_last_paid_tap else R.string.bills_last_paid,
                        rememberDateText().date(paid),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
            }
            FilledTonalButton(onClick = onPaid) { ButtonText(stringResource(R.string.pay_later_detail_paid), bill.name) }
        }
    }
}

@Composable
private fun BillHistoryDialog(
    bill: Bill,
    payments: List<com.xemmy.mmbank.domain.model.Transaction>,
    candidates: List<com.xemmy.mmbank.domain.model.Transaction>,
    onAttach: (com.xemmy.mmbank.domain.model.Transaction) -> Unit,
    onDismiss: () -> Unit,
) {
    val dates = rememberDateText()
    fun day(t: com.xemmy.mmbank.domain.model.Transaction) = dates.date(t.timestampMillis)
    MMAlertDialog(
        onDismissRequest = onDismiss,
        scrolls = false,
        title = { Text(bill.name) },
        text = {
            DialogList(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    Text(stringResource(R.string.bills_payments_counted), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                }
                if (payments.isEmpty()) {
                    item { Text(stringResource(R.string.bills_none_yet), style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.textSecondary) }
                }
                items(payments, key = { "p-${it.id}" }) { t ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(day(t), style = MaterialTheme.typography.bodyMedium)
                        MoneyText(
                            amount = t.amount.toDouble(), currencyCode = t.currencyCode, kind = TransactionKind.TRANSFER,
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface,
                            figure = true,
                        )
                    }
                }
                if (candidates.isNotEmpty()) {
                    item {
                        Text(stringResource(R.string.bills_earlier_payments_to_add), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp))
                        Text(
                            stringResource(R.string.bills_candidates_body),
                            style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.textSecondary,
                        )
                    }
                    items(candidates, key = { "c-${it.id}" }) { t ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(day(t), style = MaterialTheme.typography.bodyMedium)
                                MoneyText(
                                    amount = t.amount.toDouble(), currencyCode = t.currencyCode, kind = TransactionKind.TRANSFER,
                                    style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.textSecondary,
                                    figure = true,
                                )
                            }
                            TextButton(onClick = { onAttach(t) }) { Text(stringResource(R.string.categories_and_people_add)) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.subscription_manual_ui_close)) } },
    )
}

/** The bill form, for a new bill or [existing]. */
@Composable
private fun BillDialog(
    existing: Bill?,
    startCurrency: String,
    onDismiss: () -> Unit,
    onSave: (name: String, amount: BigDecimal, currency: String, due: LocalDate, recurrence: BillRecurrence?, keepPayee: Boolean) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(existing?.name.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(existing?.let { AmountInput.fieldText(it.amount) }.orEmpty()) }
    var currency by rememberSaveable { mutableStateOf(startCurrency) }
    var due by rememberSaveable { mutableStateOf(existing?.let { BillEdit.dueDate(it) } ?: LocalDate.now().plusWeeks(1)) }
    var recurrence by rememberSaveable { mutableStateOf(if (existing != null) existing.recurrence else BillRecurrence.MONTHLY) }
    var keepPayee by rememberSaveable { mutableStateOf(true) }
    val payee = existing?.payee?.takeIf { existing.providerKey == null && keepPayee }
    val amountValue = parseMoneyInput(amount)

    MMAlertDialog(
        onDismissRequest = onDismiss,
        form = true,
        title = { Text(stringResource(if (existing == null) R.string.bills_new_bill else R.string.bills_edit_bill)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.md)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.categories_and_people_name)) },
                    singleLine = true,
                    keyboardOptions = MMKeyboard.Name,
                    modifier = Modifier.fillMaxWidth(),
                )
                MMFieldPair(
                    first = {
                        MoneyField(
                            value = amount,
                            onValueChange = { typed -> amount = typed },
                            label = stringResource(R.string.bills_amount),
                            maxFractionDigits = 3,
                            imeAction = ImeAction.Done,
                            modifier = it,
                        )
                    },
                    second = { CurrencyField(currency, onPick = { code -> currency = code }, modifier = it) },
                    firstWeight = 0.6f,
                )
                DatePickField(stringResource(R.string.bills_due_date), due, onPick = { due = it })
                Column {
                    Text(
                        stringResource(R.string.bills_repeats),
                        style = MaterialTheme.typography.labelMedium,
                        color = MMTheme.colors.textSecondary,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                        (BillRecurrence.entries + null).forEach { option ->
                            MMFilterChip(
                                label = stringResource(recurrenceLabelRes(option)),
                                selected = recurrence == option,
                                onClick = { recurrence = option },
                            )
                        }
                    }
                }
                if (payee != null && recurrence != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                        Text(
                            stringResource(R.string.bills_marks_itself, payee),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MMTheme.colors.textSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { keepPayee = false }) { Text(stringResource(R.string.bills_marks_itself_stop)) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && amountValue != null && amountValue.signum() > 0,
                onClick = { amountValue?.let { onSave(name, it, currency, due, recurrence, keepPayee) } },
            ) { Text(stringResource(if (existing == null) R.string.categories_and_people_add else R.string.preferences_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

@Composable
private fun SuggestedBillRow(suggestion: BillDetector.DetectedBill, otherLine: Boolean, onTrack: () -> Unit, onNotABill: () -> Unit) {
    val hidden = com.xemmy.mmbank.ui.designsystem.LocalHideBalances.current
    fun shown(a: BigDecimal) = com.xemmy.mmbank.ui.designsystem.moneyLabel(a, suggestion.currencyCode, hidden)
    val line = when {
        suggestion.accountRef != null -> stringResource(R.string.bills_line, suggestion.accountRef)
        otherLine -> stringResource(R.string.bills_other_line)
        else -> null
    }
    val usual = if (suggestion.minAmount.compareTo(suggestion.maxAmount) == 0) {
        stringResource(R.string.bills_usually, shown(suggestion.typicalAmount))
    } else {
        stringResource(R.string.bills_usually_between, shown(suggestion.minAmount), shown(suggestion.maxAmount))
    }
    MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Column(Modifier.padding(16.dp).fillMaxWidth()) {
            Text(
                joinText(listOfNotNull(suggestion.displayName, line)),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                joinText(
                    listOfNotNull(
                        usual,
                        stringResource(R.string.bills_around_day, suggestion.typicalDay.toString()),
                        pluralStringResource(R.plurals.bills_payments_a_month, suggestion.paymentsPerMonth, suggestion.paymentsPerMonth)
                            .takeIf { suggestion.paymentsPerMonth > 1 },
                    ),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MMTheme.colors.textSecondary,
            )
            FlowRow(Modifier.padding(top = MMSpacing.sm), horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                FilledTonalButton(onClick = onTrack) { ButtonText(stringResource(R.string.bills_track), suggestion.displayName) }
                TextButton(onClick = onNotABill) { ButtonText(stringResource(R.string.bills_not_a_bill), suggestion.displayName) }
            }
        }
    }
}

package com.xemmy.mmbank.ui.screens.paylater

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.R
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.PayLaterInstallment
import com.xemmy.mmbank.domain.model.PayLaterPlan
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.paylater.PayLaterSchedule
import com.xemmy.mmbank.domain.paylater.PayLaterSummary
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.EmptyState
import com.xemmy.mmbank.ui.designsystem.LoadingState
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMProgressBar
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.screens.paid.PaidDialogHost
import com.xemmy.mmbank.ui.screens.paid.PaidFlow
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.UndoEvent
import com.xemmy.mmbank.ui.util.dates
import com.xemmy.mmbank.ui.util.dueLabel
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.rememberCurrentDate
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.rememberTopPinnedListState
import com.xemmy.mmbank.ui.util.rememberUndoSnackbar
import com.xemmy.mmbank.ui.util.stringResource
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PayLaterUiState(
    val plans: List<PayLaterPlan> = emptyList(),
    val installments: List<PayLaterInstallment> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val loaded: Boolean = false,
)

/** Shared by the Pay Later list, plan detail and plan editor. */
class PayLaterViewModel(private val container: AppContainer) : ViewModel() {

    private val repo get() = container.payLaterRepository

    val uiState: StateFlow<PayLaterUiState> = combine(
        repo.observePlans(),
        repo.observeInstallments(),
        container.accountRepository.observeActive(),
    ) { plans, installments, accounts -> PayLaterUiState(plans, installments, accounts, loaded = true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PayLaterUiState())

    val hideBalances: StateFlow<Boolean> = container.hideBalances

    val defaultCurrency: String get() = container.preferences.defaultCurrency

    /** A plan added in Demo mode is a demo plan: it goes away with the rest of the demo data. */
    val demoMode: Boolean get() = container.demoModeEnabled.value

    /** Callers that close their screen next must join the returned job first: closing it cancels this scope. */
    private fun run(tag: String, block: suspend () -> Unit): Job =
        viewModelScope.launch { runCatching { block() }.onFailure { container.recordError(tag, it) } }

    /** The "Paid" button: which payment was it, and Undo. */
    val paid = PaidFlow(container, viewModelScope)

    private val _events = MutableSharedFlow<UndoEvent>(extraBufferCapacity = 4)

    /** Everything the screens answer with, from "Paid" and from here. */
    val events: Flow<UndoEvent> = merge(paid.events, _events)

    fun undo(installmentId: Long) = run("PayLaterViewModel.undo") { repo.undoPayment(installmentId) }

    /** Moves payments to new days (installment id to day), and offers to put them back. */
    fun reschedule(dates: Map<Long, LocalDate>, zone: ZoneId) {
        val before = uiState.value.installments.filter { it.id in dates }.associate { it.id to it.dueDateMillis }
        viewModelScope.launch {
            runCatching { repo.reschedule(dates.mapValues { PayLaterSchedule.millisOf(it.value, zone) }) }
                .onSuccess {
                    val say = container.say
                    val message = dates.values.singleOrNull()?.let { say("pay_later_moved", "Now due %1\$s", say.dates().date(it)) }
                        ?: say("pay_later_moved_many", "Payments moved: %1\$s", dates.size.toString())
                    _events.tryEmit(UndoEvent(message) { run("PayLaterViewModel.undoReschedule") { repo.reschedule(before) } })
                }
                .onFailure {
                    container.recordError("PayLaterViewModel.reschedule", it)
                    _events.tryEmit(UndoEvent(container.say("paid_failed", "That didn't work. Please try again.")))
                }
        }
    }

    fun deletePlan(planId: Long) = run("PayLaterViewModel.deletePlan") { repo.deletePlan(planId) }

    fun createPlan(plan: PayLaterPlan, installments: List<PayLaterInstallment>) =
        run("PayLaterViewModel.createPlan") { repo.createPlan(plan, installments) }

    fun updatePlan(plan: PayLaterPlan) = run("PayLaterViewModel.updatePlan") { repo.updatePlan(plan) }

    suspend fun loadPlan(planId: Long): PayLaterPlan? = repo.getPlan(planId)

    suspend fun loadAccounts(): List<Account> = container.accountRepository.observeActive().first()

    suspend fun loadTransaction(id: Long): Transaction? = container.transactionRepository.observeTransaction(id).first()
}

/**
 * Pay Later: what is left to pay, then one card per purchase with how far along it is, its next
 * payment and "Paid". A card opens the purchase with every payment; finished purchases stay folded.
 */
@Composable
fun PayLaterScreen(
    onBack: () -> Unit,
    onAddPlan: () -> Unit,
    onOpenPlan: (Long) -> Unit,
    viewModel: PayLaterViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hidden by viewModel.hideBalances.collectAsStateWithLifecycle()
    val zone = remember { ZoneId.systemDefault() }
    val today = rememberCurrentDate(zone)
    var showFinished by rememberSaveable { mutableStateOf(false) }
    val snackbar = rememberUndoSnackbar(viewModel.events)

    val unpaid = remember(state.plans, state.installments, today) { PayLaterSummary.unpaid(state.plans, state.installments, today, zone) }
    val (finished, active) = remember(state.plans, state.installments, today) {
        PayLaterSummary.purchases(state.plans, state.installments, today, zone).partition { it.finished }
    }

    MMScaffold(
        title = stringResource(R.string.plan_entry_pay_later),
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddPlan) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.cd_add_pay_later))
            }
        },
    ) { padding ->
        when {
            !state.loaded -> LoadingState(Modifier.padding(padding))
            state.plans.isEmpty() -> EmptyState(
                title = stringResource(R.string.pay_later_empty_title),
                body = stringResource(R.string.pay_later_empty_body),
                icon = Icons.Filled.Schedule,
                modifier = Modifier.padding(padding),
                actionLabel = stringResource(R.string.cd_add_pay_later),
                onAction = onAddPlan,
            )
            else -> LazyColumn(
                // "Paid" and its Undo can move a purchase to the top; it has to be seen there.
                state = rememberTopPinnedListState(active.map { it.plan.id }),
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(
                    start = MMSpacing.gutter, end = MMSpacing.gutter, top = MMSpacing.sm, bottom = MMSpacing.fabClearance,
                ),
                verticalArrangement = Arrangement.spacedBy(MMSpacing.md),
            ) {
                item(key = "left") { LeftToPayCard(unpaid, hidden, today) }
                items(active, key = { it.plan.id }) { purchase ->
                    PurchaseCard(
                        purchase = purchase,
                        hidden = hidden,
                        today = today,
                        onOpen = { onOpenPlan(purchase.plan.id) },
                        onPaid = { id -> viewModel.paid.askInstallment(id) },
                    )
                }
                if (finished.isNotEmpty()) {
                    item(key = "finished") {
                        TextButton(onClick = { showFinished = !showFinished }) {
                            Text(stringResource(if (showFinished) R.string.pay_later_hide_finished else R.string.pay_later_show_finished))
                        }
                    }
                    if (showFinished) {
                        items(finished, key = { it.plan.id }) { purchase ->
                            PurchaseCard(purchase, hidden, today, onOpen = { onOpenPlan(purchase.plan.id) }, onPaid = {})
                        }
                    }
                }
            }
        }
    }

    PaidDialogHost(viewModel.paid, onRecordBill = {})
}

/** Everything still owed, one line per currency, and the next date money is due. */
@Composable
private fun LeftToPayCard(unpaid: List<PayLaterSummary.Row>, hidden: Boolean, today: LocalDate) {
    MMCard(Modifier.fillMaxWidth()) {
        val next = PayLaterSummary.nextDue(unpaid)
        if (next == null) {
            Text(stringResource(R.string.pay_later_nothing_due), style = MaterialTheme.typography.titleMedium, color = MMTheme.colors.textPrimary)
            Text(
                stringResource(R.string.pay_later_nothing_due_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MMTheme.colors.textSecondary,
            )
        } else {
            Text(stringResource(R.string.pay_later_left_to_pay), style = MaterialTheme.typography.labelLarge, color = MMTheme.colors.textSecondary)
            PayLaterSummary.totalsByCurrency(unpaid).forEach { (currency, total) ->
                Text(moneyLabel(total, currency, hidden), style = MaterialTheme.typography.headlineMedium, color = MMTheme.colors.textPrimary)
            }
            Text(
                joinText(
                    listOf(
                        stringResource(R.string.pay_later_next, moneyLabel(next.amount, next.currencyCode, hidden)),
                        dueLabel(next.daysUntil, next.dueDate, today, rememberSay()),
                    ),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = if (next.daysUntil < 0) MMTheme.colors.danger else MMTheme.colors.textSecondary,
            )
        }
    }
}

@Composable
private fun PurchaseCard(
    purchase: PayLaterSummary.Purchase,
    hidden: Boolean,
    today: LocalDate,
    onOpen: () -> Unit,
    onPaid: (installmentId: Long) -> Unit,
) {
    val plan = purchase.plan
    MMCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
            Text(plan.merchant, style = MaterialTheme.typography.titleMedium, color = MMTheme.colors.textPrimary)
            MMProgressBar(progress(purchase), tone = null)
            Text(progressText(purchase, hidden), style = MaterialTheme.typography.bodyMedium, color = MMTheme.colors.textSecondary)
            purchase.next?.let { next ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MMSpacing.md)) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.pay_later_next, moneyLabel(next.installment.amount, plan.currencyCode, hidden)),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MMTheme.colors.textPrimary,
                        )
                        Text(
                            dueLabel(next.daysUntil, next.dueDate, today, rememberSay()),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (next.daysUntil < 0) MMTheme.colors.danger else MMTheme.colors.textSecondary,
                        )
                    }
                    FilledTonalButton(onClick = { onPaid(next.installment.id) }) { Text(stringResource(R.string.pay_later_detail_paid)) }
                }
            }
        }
    }
}

internal fun progress(purchase: PayLaterSummary.Purchase): Float =
    if (purchase.count == 0) 0f else purchase.paidCount.toFloat() / purchase.count

/** "1 of 4 paid · AED 693.00 left", or "All paid · AED 924.00". */
@Composable
internal fun progressText(purchase: PayLaterSummary.Purchase, hidden: Boolean): String {
    val code = purchase.plan.currencyCode
    return joinText(
        if (purchase.finished) {
            listOf(stringResource(R.string.pay_later_all_paid), moneyLabel(purchase.plan.totalAmount, code, hidden))
        } else {
            listOf(
                stringResource(R.string.pay_later_progress, purchase.paidCount.toString(), purchase.count.toString()),
                stringResource(R.string.pay_later_left, moneyLabel(purchase.left, code, hidden)),
            )
        },
    )
}

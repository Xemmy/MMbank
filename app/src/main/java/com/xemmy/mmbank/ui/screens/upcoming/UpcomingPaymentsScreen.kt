package com.xemmy.mmbank.ui.screens.upcoming

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.R
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.intelligence.UpcomingPayments
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.EmptyState
import com.xemmy.mmbank.ui.designsystem.ListRow
import com.xemmy.mmbank.ui.designsystem.LoadingState
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.navigation.Routes
import com.xemmy.mmbank.ui.screens.paid.PaidDialogHost
import com.xemmy.mmbank.ui.screens.paid.PaidFlow
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.dueLabel
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.rememberTopPinnedListState
import com.xemmy.mmbank.ui.util.rememberUndoSnackbar
import com.xemmy.mmbank.ui.util.rowEndAlign
import com.xemmy.mmbank.ui.util.stringResource
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class UpcomingUiState(val items: List<UpcomingPayments.Item> = emptyList(), val loaded: Boolean = false)

/** Bills, subscriptions, card dues, Pay Later and loan instalments in one list; see [UpcomingPayments]. */
class UpcomingPaymentsViewModel(container: AppContainer) : ViewModel() {
    val hideBalances: StateFlow<Boolean> = container.hideBalances

    val uiState: StateFlow<UpcomingUiState> = container.upcomingPayments
        .map { UpcomingUiState(items = it, loaded = true) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UpcomingUiState())

    /** The "Paid" tick on bills and Pay Later payments: which payment was it, and Undo. */
    val paid = PaidFlow(container, viewModelScope)
}

@Composable
fun UpcomingPaymentsScreen(
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    viewModel: UpcomingPaymentsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hidden by viewModel.hideBalances.collectAsStateWithLifecycle()
    val groups = UpcomingPayments.grouped(state.items)
    val snackbar = rememberUndoSnackbar(viewModel.paid.events)

    MMScaffold(
        title = stringResource(R.string.upcoming_payments_upcoming_payments),
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when {
            !state.loaded -> LoadingState(Modifier.padding(padding))
            groups.isEmpty() -> EmptyState(
                title = stringResource(R.string.upcoming_empty_title),
                body = stringResource(R.string.upcoming_empty_body),
                icon = Icons.Filled.DateRange,
                modifier = Modifier.padding(padding),
                actionLabel = stringResource(R.string.upcoming_add_bill),
                onAction = { onOpen(Routes.BILLS) },
            )
            else -> LazyColumn(
                // Undo puts the payment back at the top, where it has to be seen.
                state = rememberTopPinnedListState(state.items.map { it.key }),
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(bottom = MMSpacing.xl),
            ) {
                item(key = "summary") { SummaryCard(state.items, hidden) }
                groups.forEach { (section, items) ->
                    item(key = "h_${section.name}") { SectionHeading(section, items, hidden) }
                    items(items, key = { it.key }) { item -> UpcomingRow(item, hidden, onOpen, onPaid = viewModel.paid::ask) }
                }
            }
        }
    }
    PaidDialogHost(viewModel.paid, onRecordBill = { id -> onOpen(Routes.transactionEditorForBill(id)) })
}

/** What has to be there for the coming week and month: the two questions this screen is opened for. */
@Composable
private fun SummaryCard(items: List<UpcomingPayments.Item>, hidden: Boolean) {
    MMCard(Modifier.fillMaxWidth().padding(horizontal = MMSpacing.gutter, vertical = MMSpacing.sm)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MMSpacing.lg)) {
            DueTotal(R.string.upcoming_next_week, UpcomingPayments.dueWithin(items, UpcomingPayments.WEEK_DAYS), hidden, Modifier.weight(1f))
            DueTotal(R.string.upcoming_next_month, UpcomingPayments.dueWithin(items, UpcomingPayments.MONTH_DAYS), hidden, Modifier.weight(1f))
        }
        if (items.any { it.daysUntil < 0 }) {
            Text(
                stringResource(R.string.upcoming_includes_overdue),
                style = MaterialTheme.typography.bodySmall,
                color = MMTheme.colors.textSecondary,
                modifier = Modifier.padding(top = MMSpacing.sm),
            )
        }
    }
}

@Composable
private fun DueTotal(labelRes: Int, totals: Map<String, BigDecimal>, hidden: Boolean, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(stringResource(labelRes), style = MaterialTheme.typography.labelMedium, color = MMTheme.colors.textSecondary)
        if (totals.isEmpty()) {
            Text(stringResource(R.string.upcoming_nothing), style = MaterialTheme.typography.titleLarge, color = MMTheme.colors.textPrimary)
        }
        // One line per currency: different currencies are never added up.
        totals.forEach { (currency, sum) ->
            Text(moneyLabel(sum, currency, hidden), style = MaterialTheme.typography.titleLarge, color = MMTheme.colors.textPrimary)
        }
    }
}

@Composable
private fun SectionHeading(section: UpcomingPayments.Section, items: List<UpcomingPayments.Item>, hidden: Boolean) {
    val color = if (section == UpcomingPayments.Section.OVERDUE) MMTheme.colors.danger else MMTheme.colors.textPrimary
    val totals = UpcomingPayments.dueWithin(items, Long.MAX_VALUE)
    Row(
        Modifier.fillMaxWidth().padding(start = MMSpacing.gutter, end = MMSpacing.gutter, top = MMSpacing.lg, bottom = MMSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(MMSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(section.titleRes()),
            style = MaterialTheme.typography.titleSmall,
            color = color,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        Column {
            totals.forEach { (currency, sum) ->
                Text(
                    moneyLabel(sum, currency, hidden),
                    style = MaterialTheme.typography.labelLarge,
                    color = MMTheme.colors.textSecondary,
                    textAlign = rowEndAlign(),
                    modifier = Modifier.align(Alignment.End),
                )
            }
        }
    }
}

@Composable
private fun UpcomingRow(item: UpcomingPayments.Item, hidden: Boolean, onOpen: (String) -> Unit, onPaid: (UpcomingPayments.Item) -> Unit) {
    val amount = item.amount?.let { moneyLabel(it, item.currencyCode, hidden) }
    val amountBeside = amountFitsBeside(LocalConfiguration.current.screenWidthDp, LocalDensity.current.fontScale)
    val parts = buildList {
        if (amount != null && !amountBeside) add(amount)
        add(stringResource(item.kind.labelRes()))
        if (item.installment != null && item.installmentCount != null) {
            add(stringResource(R.string.upcoming_installment_of, item.installment.toString(), item.installmentCount.toString()))
        }
        add(whenLabel(item, rememberSay()))
    }
    ListRow(
        title = item.name,
        subtitle = joinText(parts),
        leading = {
            Icon(
                item.kind.icon(),
                contentDescription = null,
                tint = if (item.daysUntil < 0) MMTheme.colors.danger else MMTheme.colors.textSecondary,
            )
        },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (amount != null && amountBeside) {
                    Text(amount, style = MaterialTheme.typography.titleSmall, color = MMTheme.colors.textPrimary)
                }
                if (item.canMarkPaid) {
                    IconButton(onClick = { onPaid(item) }) {
                        Icon(
                            Icons.Filled.RadioButtonUnchecked,
                            contentDescription = stringResource(R.string.cd_mark_paid, item.name),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        },
        onClick = { onOpen(routeFor(item)) },
    )
}

/** Whether a name still has room next to its amount and the circle; if not, the amount goes under the name. */
internal fun amountFitsBeside(widthDp: Int, fontScale: Float): Boolean = widthDp / fontScale >= MIN_BESIDE_DP

private const val MIN_BESIDE_DP = 340f

private fun UpcomingPayments.Section.titleRes(): Int = when (this) {
    UpcomingPayments.Section.OVERDUE -> R.string.upcoming_section_overdue
    UpcomingPayments.Section.THIS_WEEK -> R.string.upcoming_section_week
    UpcomingPayments.Section.LATER -> R.string.upcoming_section_later
}

private fun UpcomingPayments.Kind.labelRes(): Int = when (this) {
    UpcomingPayments.Kind.BILL -> R.string.upcoming_kind_bill
    UpcomingPayments.Kind.SUBSCRIPTION -> R.string.upcoming_kind_subscription
    UpcomingPayments.Kind.CARD -> R.string.upcoming_kind_card
    UpcomingPayments.Kind.PAY_LATER -> R.string.upcoming_kind_pay_later
    UpcomingPayments.Kind.LOAN -> R.string.upcoming_kind_loan
}

/** The same icon as the tool's card on the Plan tab, where it has one. */
private fun UpcomingPayments.Kind.icon(): ImageVector = when (this) {
    UpcomingPayments.Kind.BILL -> Icons.Filled.Receipt
    UpcomingPayments.Kind.SUBSCRIPTION -> Icons.Filled.Autorenew
    UpcomingPayments.Kind.CARD -> Icons.Filled.CreditCard
    UpcomingPayments.Kind.PAY_LATER -> Icons.Filled.Schedule
    UpcomingPayments.Kind.LOAN -> Icons.Filled.AccountBalance
}

/** Each payment opens the thing it belongs to. */
private fun routeFor(item: UpcomingPayments.Item): String = when (item.kind) {
    UpcomingPayments.Kind.BILL -> Routes.BILLS
    UpcomingPayments.Kind.SUBSCRIPTION -> Routes.subscriptionDetail(item.sourceId)
    UpcomingPayments.Kind.PAY_LATER -> Routes.payLaterDetail(item.sourceId)
    UpcomingPayments.Kind.CARD, UpcomingPayments.Kind.LOAN -> Routes.accountHistory(item.sourceId)
}

internal fun whenLabel(item: UpcomingPayments.Item, say: Say = Say.English, today: LocalDate = LocalDate.now()): String =
    dueLabel(item.daysUntil, item.dueDate, today, say)

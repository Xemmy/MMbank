package com.xemmy.mmbank.ui.screens.paylater

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.R
import com.xemmy.mmbank.domain.paylater.PayLaterPayment
import com.xemmy.mmbank.domain.paylater.PayLaterSchedule
import com.xemmy.mmbank.domain.paylater.PayLaterSummary
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.components.PickDateDialog
import com.xemmy.mmbank.ui.designsystem.DialogKind
import com.xemmy.mmbank.ui.designsystem.MMAlertDialog
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMDialog
import com.xemmy.mmbank.ui.designsystem.MMProgressBar
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.screens.paid.PaidDialogHost
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.dueLabel
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.rememberCurrentDate
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.rememberUndoSnackbar
import com.xemmy.mmbank.ui.util.stringResource
import java.time.LocalDate
import java.time.ZoneId

/** One purchase: where it stands, and every payment. The next one has "Paid"; the rest is in each payment's menu. */
@Composable
fun PayLaterDetailScreen(
    planId: Long,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    viewModel: PayLaterViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hidden by viewModel.hideBalances.collectAsStateWithLifecycle()
    val zone = remember { ZoneId.systemDefault() }
    val today = rememberCurrentDate(zone)
    val plan = state.plans.firstOrNull { it.id == planId }
    val snackbar = rememberUndoSnackbar(viewModel.events)
    var confirmDelete by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<PayLaterSummary.Row?>(null) }
    var movingLater by remember { mutableStateOf<MoveLater?>(null) }
    var unpaying by remember { mutableStateOf<PayLaterSummary.Row?>(null) }

    // A plan deleted from here (or elsewhere) just closes the page.
    LaunchedEffect(state.loaded, plan == null) { if (state.loaded && plan == null) onBack() }
    if (plan == null) {
        MMScaffold(title = stringResource(R.string.plan_entry_pay_later), onBack = onBack) { }
        return
    }
    val purchase = PayLaterSummary.purchases(listOf(plan), state.installments.filter { it.planId == planId }, today, zone).first()

    MMScaffold(
        title = plan.merchant,
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbar) },
        actions = {
            IconButton(onClick = { onEdit(plan.id) }) {
                Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.cd_edit_named, plan.merchant))
            }
            IconButton(onClick = { confirmDelete = true }) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.cd_delete_named, plan.merchant))
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = MMSpacing.gutter, end = MMSpacing.gutter, top = MMSpacing.sm, bottom = MMSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(MMSpacing.md),
        ) {
            item(key = "summary") { SummaryCard(purchase, hidden) }
            item(key = "payments") {
                MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = MMSpacing.cardPadding, vertical = MMSpacing.xs)) {
                    purchase.rows.forEachIndexed { index, row ->
                        if (index > 0) HorizontalDivider(color = MMTheme.colors.borderSubtle)
                        PaymentRow(
                            row = row,
                            isNext = row.installment.id == purchase.next?.installment?.id,
                            hidden = hidden,
                            today = today,
                            onPaid = { viewModel.paid.askInstallment(row.installment.id) },
                            onChangeDate = { moving = row },
                            onNotPaid = { unpaying = row },
                        )
                    }
                }
            }
        }
    }

    PaidDialogHost(viewModel.paid, onRecordBill = {})
    moving?.let { row ->
        PickDateDialog(
            date = row.dueDate,
            onPick = { date ->
                if (date != row.dueDate) {
                    val chosen = mapOf(row.installment.id to date)
                    val later = PayLaterSchedule.followingDates(
                        purchase.rows.map { it.installment }, row.installment.number, date, plan.cadence, zone,
                    )
                    if (later.isEmpty()) viewModel.reschedule(chosen, zone) else movingLater = MoveLater(chosen, later)
                }
            },
            onDismiss = { moving = null },
        )
    }
    movingLater?.let { move ->
        val dates = rememberDateText()
        fun answer(days: Map<Long, LocalDate>) { movingLater = null; viewModel.reschedule(days, zone) }
        MMAlertDialog(
            onDismissRequest = { movingLater = null },
            title = { Text(stringResource(R.string.pay_later_move_later_title)) },
            text = {
                val first = dates.date(move.later.values.first())
                Text(
                    if (move.later.size == 1) {
                        stringResource(R.string.pay_later_move_later_one, first)
                    } else {
                        stringResource(R.string.pay_later_move_later_body, first, dates.date(move.later.values.last()))
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = { answer(move.chosen + move.later) }) { Text(stringResource(R.string.pay_later_move_later_all)) }
            },
            dismissButton = {
                TextButton(onClick = { answer(move.chosen) }) { Text(stringResource(R.string.pay_later_move_later_only)) }
            },
        )
    }
    unpaying?.let { row ->
        MMDialog(
            title = stringResource(R.string.pay_later_not_paid_title),
            text = stringResource(R.string.pay_later_not_paid_body),
            confirmLabel = stringResource(R.string.pay_later_mark_not_paid),
            onConfirm = { unpaying = null; viewModel.undo(row.installment.id) },
            onDismiss = { unpaying = null },
        )
    }
    if (confirmDelete) {
        MMDialog(
            title = stringResource(R.string.pay_later_detail_delete_plan),
            text = stringResource(
                if (PayLaterPayment.purchaseCountsAgain(plan, purchase.rows.map { it.installment })) {
                    R.string.pay_later_delete_body_counts
                } else {
                    R.string.pay_later_delete_body
                },
            ),
            confirmLabel = stringResource(R.string.bills_delete),
            onConfirm = { confirmDelete = false; viewModel.deletePlan(plan.id) },
            onDismiss = { confirmDelete = false },
            kind = DialogKind.DESTRUCTIVE,
        )
    }
}

/** A new day picked for one payment ([chosen]), and where the unpaid ones after it would go. */
private class MoveLater(val chosen: Map<Long, LocalDate>, val later: Map<Long, LocalDate>)

@Composable
private fun SummaryCard(purchase: PayLaterSummary.Purchase, hidden: Boolean) {
    val plan = purchase.plan
    MMCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
            Text(
                moneyLabel(plan.totalAmount, plan.currencyCode, hidden),
                style = MaterialTheme.typography.headlineMedium,
                color = MMTheme.colors.textPrimary,
            )
            MMProgressBar(progress(purchase), tone = null)
            Text(
                if (purchase.finished) stringResource(R.string.pay_later_all_paid) else progressText(purchase, hidden),
                style = MaterialTheme.typography.bodyLarge,
                color = MMTheme.colors.textPrimary,
            )
            Text(
                joinText(
                    listOf(
                        plan.provider,
                        pluralStringResource(R.plurals.pay_later_payments, plan.installmentCount, plan.installmentCount.toString()),
                        stringResource(plan.cadence.labelRes()),
                    ),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MMTheme.colors.textSecondary,
            )
            plan.note?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MMTheme.colors.textSecondary)
            }
        }
    }
}

@Composable
private fun PaymentRow(
    row: PayLaterSummary.Row,
    isNext: Boolean,
    hidden: Boolean,
    today: LocalDate,
    onPaid: () -> Unit,
    onChangeDate: () -> Unit,
    onNotPaid: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val paidAt = row.installment.paidAtMillis
    val name = stringResource(R.string.pay_later_payment_n_of, row.installment.number.toString(), row.plan.installmentCount.toString())
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = MMSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                moneyLabel(row.installment.amount, row.plan.currencyCode, hidden),
                style = MaterialTheme.typography.titleMedium,
                color = if (paidAt != null) MMTheme.colors.textSecondary else MMTheme.colors.textPrimary,
            )
            Text(
                if (paidAt != null) {
                    stringResource(R.string.pay_later_paid_on, rememberDateText().date(paidAt))
                } else {
                    dueLabel(row.daysUntil, row.dueDate, today, rememberSay())
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (paidAt == null && row.daysUntil < 0) MMTheme.colors.danger else MMTheme.colors.textSecondary,
            )
        }
        when {
            // The date next to it says "Paid"; the tick is only for the eye.
            paidAt != null -> Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MMTheme.colors.textSecondary, modifier = Modifier.size(20.dp))
            isNext -> FilledTonalButton(onClick = onPaid) { Text(stringResource(R.string.pay_later_detail_paid)) }
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.cd_more_for, name)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (paidAt != null) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.pay_later_mark_not_paid)) }, onClick = { menu = false; onNotPaid() })
                } else {
                    if (!isNext) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.bills_mark_paid)) }, onClick = { menu = false; onPaid() })
                    }
                    DropdownMenuItem(text = { Text(stringResource(R.string.pay_later_change_date)) }, onClick = { menu = false; onChangeDate() })
                }
            }
        }
    }
}

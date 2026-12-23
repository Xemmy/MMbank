package com.xemmy.mmbank.ui.screens.paid

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xemmy.mmbank.R
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.paylater.PayLaterSchedule
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.screens.paylater.AccountPickField
import com.xemmy.mmbank.ui.screens.paylater.DatePickField
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.stringResource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId

/** Shows [flow]'s question while there is one. [onRecordBill] opens the transaction page prefilled from that bill. */
@Composable
fun PaidDialogHost(flow: PaidFlow, onRecordBill: (Long) -> Unit) {
    val question by flow.question.collectAsStateWithLifecycle()
    when (val asked = question) {
        null -> Unit
        is PaidQuestion.ForBill -> PaidDialog(
            name = asked.bill.name,
            detail = null,
            amount = asked.bill.amount,
            currencyCode = asked.bill.currencyCode,
            question = asked,
            onChoose = flow::choose,
            recordBody = stringResource(R.string.paid_record_bill_body),
            onRecord = { flow.dismiss(); onRecordBill(asked.bill.id) },
            onJustMark = flow::justMark,
            onDismiss = flow::dismiss,
        )
        is PaidQuestion.ForInstallment -> {
            var recording by remember(asked) { mutableStateOf(false) }
            if (recording) {
                RecordInstallmentDialog(asked, onDismiss = flow::dismiss, onConfirm = flow::record)
            } else {
                PaidDialog(
                    name = asked.row.plan.merchant,
                    detail = stringResource(
                        R.string.pay_later_payment_n_of,
                        asked.row.installment.number.toString(), asked.row.plan.installmentCount.toString(),
                    ),
                    amount = asked.row.installment.amount,
                    currencyCode = asked.row.plan.currencyCode,
                    question = asked,
                    onChoose = flow::choose,
                    recordBody = stringResource(R.string.paid_record_installment_body),
                    onRecord = { recording = true },
                    onJustMark = flow::justMark,
                    onDismiss = flow::dismiss,
                )
            }
        }
    }
}

@Composable
private fun PaidDialog(
    name: String,
    detail: String?,
    amount: BigDecimal,
    currencyCode: String,
    question: PaidQuestion,
    onChoose: (Transaction) -> Unit,
    recordBody: String,
    onRecord: () -> Unit,
    onJustMark: () -> Unit,
    onDismiss: () -> Unit,
) {
    val hidden = LocalHideBalances.current
    val dates = rememberDateText()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.paid_title, name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    joinText(listOfNotNull(detail, moneyLabel(amount, currencyCode, hidden))),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MMTheme.colors.textSecondary,
                )
                if (question.candidates.isNotEmpty()) {
                    Text(
                        stringResource(R.string.paid_was_it),
                        style = MaterialTheme.typography.titleSmall,
                        color = MMTheme.colors.textPrimary,
                        modifier = Modifier.padding(top = MMSpacing.lg).semantics { heading() },
                    )
                    question.candidates.forEach { tx ->
                        val account = question.accounts.firstOrNull { it.id == tx.accountId }?.name
                        Choice(onClick = { onChoose(tx) }) {
                            Text(
                                joinText(
                                    listOf(
                                        tx.merchant?.takeIf { it.isNotBlank() } ?: stringResource(R.string.paid_no_merchant),
                                        moneyLabel(tx.amount, tx.currencyCode, hidden),
                                    ),
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MMTheme.colors.textPrimary,
                            )
                            Text(
                                joinText(listOfNotNull(dates.date(tx.timestampMillis), account)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MMTheme.colors.textSecondary,
                            )
                        }
                    }
                    Text(
                        stringResource(R.string.paid_none_of_these),
                        style = MaterialTheme.typography.titleSmall,
                        color = MMTheme.colors.textPrimary,
                        modifier = Modifier.padding(top = MMSpacing.lg).semantics { heading() },
                    )
                }
                OptionRow(stringResource(R.string.paid_record), recordBody, onRecord)
                OptionRow(stringResource(R.string.paid_just_mark), stringResource(R.string.paid_just_mark_body), onJustMark)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

@Composable
private fun OptionRow(title: String, body: String, onClick: () -> Unit) {
    Choice(onClick) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        Text(body, style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.textSecondary)
    }
}

/** One answer: a whole tappable row under a thin line. */
@Composable
private fun Choice(onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(vertical = MMSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) { Column(Modifier.weight(1f), content = content) }
        HorizontalDivider(color = MMTheme.colors.borderSubtle)
    }
}

/** The account a Pay Later payment came from and the day; confirming records it. */
@Composable
private fun RecordInstallmentDialog(
    asked: PaidQuestion.ForInstallment,
    onDismiss: () -> Unit,
    onConfirm: (accountId: Long, paidAtMillis: Long) -> Unit,
) {
    val row = asked.row
    val hidden = LocalHideBalances.current
    val zone = remember { ZoneId.systemDefault() }
    var accountId by remember { mutableStateOf(row.plan.payFromAccountId?.takeIf { id -> asked.accounts.any { it.id == id } }) }
    var date by remember { mutableStateOf(LocalDate.now(zone)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.paid_record_title, row.plan.merchant)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(MMSpacing.md)) {
                Text(
                    joinText(
                        listOf(
                            stringResource(
                                R.string.pay_later_payment_n_of,
                                row.installment.number.toString(), row.plan.installmentCount.toString(),
                            ),
                            moneyLabel(row.installment.amount, row.plan.currencyCode, hidden),
                        ),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                AccountPickField(stringResource(R.string.paid_from), asked.accounts, accountId, allowNone = false, onPick = { accountId = it })
                DatePickField(stringResource(R.string.paid_on), date, onPick = { date = it })
            }
        },
        confirmButton = {
            TextButton(
                enabled = accountId != null,
                onClick = { accountId?.let { onConfirm(it, PayLaterSchedule.millisOf(date, zone)) } },
            ) { Text(stringResource(R.string.pay_later_record_payment)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

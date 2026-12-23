package com.xemmy.mmbank.ui.screens.paylater

import com.xemmy.mmbank.ui.designsystem.MMKeyboard
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.designsystem.MMSwitchRow
import com.xemmy.mmbank.ui.designsystem.last
import com.xemmy.mmbank.ui.designsystem.sanitizeMoneyInput
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.Digits
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.PayLaterCadence
import com.xemmy.mmbank.domain.model.PayLaterPlan
import com.xemmy.mmbank.domain.paylater.PayLaterSchedule
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.util.AmountInput
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

/**
 * Add or edit a Pay Later plan. Editing changes the plan's details only (merchant, provider,
 * accounts, note) -- its schedule is fixed once created; delete and re-add to change it.
 * With [transactionId] the form is prefilled from that captured purchase ("Split with Pay Later").
 */
@Composable
fun PayLaterEditorScreen(
    planId: Long?,
    transactionId: Long?,
    onClose: () -> Unit,
    viewModel: PayLaterViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val zone = remember { ZoneId.systemDefault() }
    val isEdit = planId != null
    var existing by remember { mutableStateOf<PayLaterPlan?>(null) }

    var merchant by rememberSaveable { mutableStateOf("") }
    var provider by rememberSaveable { mutableStateOf("Tabby") }
    var total by rememberSaveable { mutableStateOf("") }
    var currency by rememberSaveable { mutableStateOf(viewModel.defaultCurrency) }
    var count by rememberSaveable { mutableStateOf("4") }
    var cadence by rememberSaveable { mutableStateOf(PayLaterCadence.MONTHLY.name) }
    var firstDueDay by rememberSaveable { mutableStateOf(LocalDate.now(zone).plusMonths(1).toEpochDay()) }
    var firstPaid by rememberSaveable { mutableStateOf(false) }
    var payFromId by rememberSaveable { mutableStateOf<Long?>(null) }
    var payToId by rememberSaveable { mutableStateOf<Long?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    var sourceTransactionId by rememberSaveable { mutableStateOf<Long?>(null) }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var sourceIsInstallment by rememberSaveable { mutableStateOf(false) }
    var prefilled by rememberSaveable { mutableStateOf(false) }
    var cadenceOpen by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(planId, transactionId) {
        // The loaded plan is not saved across rotation, so it is always re-read; the fields are filled once.
        if (planId != null) {
            val p = viewModel.loadPlan(planId)
            existing = p
            if (!prefilled && p != null) {
                merchant = p.merchant; provider = p.provider; note = p.note.orEmpty()
                payFromId = p.payFromAccountId; payToId = p.payToAccountId
                currency = p.currencyCode; total = AmountInput.fieldText(p.totalAmount)
                count = p.installmentCount.toString(); cadence = p.cadence.name
                sourceTransactionId = p.sourceTransactionId; categoryId = p.categoryId
                sourceIsInstallment = p.sourceIsInstallment
            }
        } else if (transactionId != null && !prefilled) {
            viewModel.loadTransaction(transactionId)?.let { tx ->
                merchant = tx.merchant.orEmpty()
                total = AmountInput.fieldText(tx.amount)
                currency = tx.currencyCode
                sourceTransactionId = tx.id
                categoryId = tx.categoryId
                firstDueDay = Instant.ofEpochMilli(tx.timestampMillis).atZone(zone).toLocalDate().plusMonths(1).toEpochDay()
                // Tabby takes the first payment at checkout.
                firstPaid = true
                val account = viewModel.loadAccounts().firstOrNull { it.id == tx.accountId }
                if (account != null && (account.type == AccountType.CREDIT_CARD || account.type == AccountType.LOAN)) {
                    payToId = account.id
                }
            }
        }
        prefilled = true
    }

    val totalValue = AmountInput.parse(total)
    val countValue = AmountInput.wholeNumber(count)
    val cadenceValue = PayLaterCadence.entries.firstOrNull { it.name == cadence } ?: PayLaterCadence.MONTHLY
    val valid = merchant.isNotBlank() && (
        isEdit || (
            totalValue != null && totalValue.signum() > 0 &&
                countValue != null && countValue in PayLaterSchedule.MIN_COUNT..PayLaterSchedule.MAX_COUNT &&
                currency.isNotBlank()
            )
        )

    fun save() {
        if (!valid || saving) return
        val write = if (isEdit) {
            val current = existing ?: return
            viewModel.updatePlan(
                current.copy(
                    merchant = merchant.trim(),
                    provider = provider.trim().ifEmpty { "Tabby" },
                    payFromAccountId = payFromId,
                    payToAccountId = payToId,
                    sourceIsInstallment = sourceIsInstallment && current.sourceTransactionId != null,
                    note = note.trim().takeIf { it.isNotEmpty() },
                ),
            )
        } else {
            val amount = totalValue ?: return
            val n = countValue ?: return
            val plan = PayLaterPlan(
                merchant = merchant.trim(),
                provider = provider.trim().ifEmpty { "Tabby" },
                totalAmount = amount,
                currencyCode = currency.trim().uppercase(),
                installmentCount = n,
                cadence = cadenceValue,
                payFromAccountId = payFromId,
                payToAccountId = payToId,
                sourceTransactionId = sourceTransactionId,
                sourceIsInstallment = sourceIsInstallment && sourceTransactionId != null,
                categoryId = categoryId,
                note = note.trim().takeIf { it.isNotEmpty() },
                createdAt = System.currentTimeMillis(),
                isDemo = viewModel.demoMode,
            )
            viewModel.createPlan(
                plan,
                PayLaterSchedule.generate(amount, n, LocalDate.ofEpochDay(firstDueDay), cadenceValue, zone, firstPaid),
            )
        }
        saving = true
        scope.launch {
            // After a failure the page stays, with everything typed on it.
            if (write.await().isSuccess) onClose() else saving = false
        }
    }

    MMScaffold(
        title = stringResource(if (isEdit) R.string.pay_later_edit_title else R.string.pay_later_new_title),
        onBack = onClose,
        actions = { TextButton(enabled = valid && !saving, onClick = ::save) { Text(stringResource(R.string.preferences_save)) } },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = merchant, onValueChange = { merchant = it }, label = { Text(stringResource(R.string.pay_later_editor_merchant)) },
                singleLine = true, keyboardOptions = MMKeyboard.Name, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = provider, onValueChange = { provider = it }, label = { Text(stringResource(R.string.ai_provider)) },
                singleLine = true, keyboardOptions = MMKeyboard.Name, modifier = Modifier.fillMaxWidth(),
            )
            if (!isEdit) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = total, onValueChange = { total = sanitizeMoneyInput(it) }, label = { Text(stringResource(R.string.pay_later_editor_total)) },
                        singleLine = true, keyboardOptions = MMKeyboard.Decimal,
                        isError = total.isNotBlank() && totalValue == null,
                        modifier = Modifier.weight(0.62f),
                    )
                    OutlinedTextField(
                        value = currency, onValueChange = { currency = it.uppercase().take(3) }, label = { Text(stringResource(R.string.subscription_manual_ui_currency)) },
                        singleLine = true, keyboardOptions = MMKeyboard.Code, modifier = Modifier.weight(0.38f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = count, onValueChange = { count = Digits.only(it).take(2) },
                        label = { Text(stringResource(R.string.tabby_split_review_payments)) }, singleLine = true,
                        keyboardOptions = MMKeyboard.Whole.last(),
                        isError = countValue == null || countValue !in PayLaterSchedule.MIN_COUNT..PayLaterSchedule.MAX_COUNT,
                        modifier = Modifier.weight(0.4f),
                    )
                    Column(Modifier.weight(0.6f)) {
                        Text(stringResource(R.string.subscription_manual_ui_repeats), style = MaterialTheme.typography.labelMedium, color = MMTheme.colors.textSecondary)
                        MMOutlinedButton(onClick = { cadenceOpen = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(cadenceValue.labelRes()))
                        }
                        DropdownMenu(expanded = cadenceOpen, onDismissRequest = { cadenceOpen = false }) {
                            PayLaterCadence.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(option.labelRes())) },
                                    onClick = { cadence = option.name; cadenceOpen = false },
                                )
                            }
                        }
                    }
                }
                DatePickField(stringResource(R.string.pay_later_first_due), LocalDate.ofEpochDay(firstDueDay), onPick = { firstDueDay = it.toEpochDay() })
                MMSwitchRow(
                    stringResource(R.string.pay_later_editor_first_payment_already_paid),
                    checked = firstPaid,
                    onCheckedChange = { firstPaid = it },
                    supporting = stringResource(R.string.pay_later_first_paid_body),
                )
            }
            AccountPickField(stringResource(R.string.paid_from), state.accounts, payFromId, allowNone = true, onPick = { payFromId = it })
            AccountPickField(stringResource(R.string.pay_later_pays_off), state.accounts, payToId, allowNone = true, onPick = { payToId = it })
            Text(
                // The switch below decides it: with "each payment when paid" on, only one payment was counted at checkout.
                if (sourceTransactionId != null && !sourceIsInstallment) {
                    stringResource(R.string.pay_later_editor_hint_already_counted)
                } else {
                    stringResource(R.string.pay_later_editor_hint_each_payment)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MMTheme.colors.textSecondary,
            )
            if (sourceTransactionId != null) {
                MMSwitchRow(
                    stringResource(R.string.pay_later_editor_each_payment_when_paid),
                    checked = sourceIsInstallment,
                    onCheckedChange = { sourceIsInstallment = it },
                    supporting = stringResource(R.string.pay_later_each_payment_body),
                )
            }
            OutlinedTextField(
                value = note, onValueChange = { note = it }, label = { Text(stringResource(R.string.transaction_editor_note_optional)) },
                minLines = 2, keyboardOptions = MMKeyboard.Sentence, modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

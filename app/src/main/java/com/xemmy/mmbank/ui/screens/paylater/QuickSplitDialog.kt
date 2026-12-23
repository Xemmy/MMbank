package com.xemmy.mmbank.ui.screens.paylater

import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.Digits
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.model.PayLaterCadence
import com.xemmy.mmbank.domain.model.PayLaterPlan
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.paylater.PayLaterSchedule
import com.xemmy.mmbank.domain.paylater.PayLaterSplit
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import java.time.ZoneId
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Saves the plan the quick split dialog builds. */
class QuickSplitViewModel(private val container: AppContainer) : ViewModel() {
    /** Existing plans, for the "Paid from" default of a charge that names no card. */
    val plans: StateFlow<List<PayLaterPlan>> = container.payLaterRepository.observePlans()
        .catch { e ->
            container.recordError("QuickSplitViewModel.plans", e)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun create(split: PayLaterSplit.Split, onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching { container.payLaterRepository.createPlan(split.plan, split.installments) }
                .onFailure { container.recordError("QuickSplitViewModel.create", it) }
            onDone()
        }
    }
}

private val PRESET_COUNTS = listOf(2, 3, 4, 6, 12)

/**
 * "Split with Tabby ×X" without the full editor: pick X, say whether this charge is one payment or
 * the full price, see the result, Create. "More options" opens the full plan editor.
 */
@Composable
fun QuickSplitDialog(
    charge: Transaction,
    onDismiss: () -> Unit,
    onMoreOptions: () -> Unit,
    viewModel: QuickSplitViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val hidden = LocalHideBalances.current
    val looksLikeTabby = charge.matchedRuleName?.contains("tabby", ignoreCase = true) == true
    var provider by remember { mutableStateOf("Tabby") }
    var count by remember { mutableStateOf(4) }
    var otherText by remember { mutableStateOf("") }
    var otherSelected by remember { mutableStateOf(false) }
    var oneInstallment by remember { mutableStateOf(looksLikeTabby) }
    var cadence by remember { mutableStateOf(if (looksLikeTabby) PayLaterCadence.BIWEEKLY else PayLaterCadence.MONTHLY) }
    val zone = ZoneId.systemDefault()
    val plans by viewModel.plans.collectAsState()

    val valid = count in PayLaterSchedule.MIN_COUNT..PayLaterSchedule.MAX_COUNT
    val split = if (valid) PayLaterSplit.fromCharge(charge, count, oneInstallment, cadence, zone, provider, plans = plans) else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.quick_split_dialog_split_with, provider)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = provider, onValueChange = { provider = it }, label = { Text(stringResource(R.string.ai_provider)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.quick_split_dialog_payments_x), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PRESET_COUNTS.forEach { n ->
                        MMFilterChip(
                            label = "$n",
                            selected = !otherSelected && count == n,
                            onClick = { otherSelected = false; count = n },
                        )
                    }
                    MMFilterChip(label = stringResource(R.string.quick_split_dialog_other), selected = otherSelected, onClick = { otherSelected = true })
                }
                if (otherSelected) {
                    OutlinedTextField(
                        value = otherText,
                        onValueChange = { text ->
                            otherText = Digits.only(text).take(2)
                            count = otherText.toIntOrNull() ?: 0
                        },
                        label = { Text(stringResource(R.string.quick_split_dialog_number_of_payments)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(stringResource(R.string.quick_split_dialog_this_charge_is), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MMFilterChip(label = stringResource(R.string.quick_split_dialog_one_payment_of_x), selected = oneInstallment, onClick = { oneInstallment = true })
                    MMFilterChip(label = stringResource(R.string.quick_split_dialog_the_full_price), selected = !oneInstallment, onClick = { oneInstallment = false })
                }
                Text(stringResource(R.string.quick_split_dialog_every), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MMFilterChip(label = stringResource(R.string.quick_split_dialog_week), selected = cadence == PayLaterCadence.WEEKLY, onClick = { cadence = PayLaterCadence.WEEKLY })
                    MMFilterChip(label = stringResource(R.string.quick_split_dialog_2_weeks), selected = cadence == PayLaterCadence.BIWEEKLY, onClick = { cadence = PayLaterCadence.BIWEEKLY })
                    MMFilterChip(label = stringResource(R.string.quick_split_dialog_month), selected = cadence == PayLaterCadence.MONTHLY, onClick = { cadence = PayLaterCadence.MONTHLY })
                }
                if (split != null) {
                    val each = split.installments.getOrNull(1)?.amount ?: split.installments.first().amount
                    val next = split.installments.firstOrNull { !it.isPaid }
                    Text(
                        joinText(
                            listOfNotNull(
                                stringResource(R.string.quick_split_total, moneyLabel(split.plan.totalAmount, split.plan.currencyCode, hidden)),
                                "$count × ${moneyLabel(each, split.plan.currencyCode, hidden)}",
                                next?.let { stringResource(R.string.quick_split_next_due, rememberDateText().short(it.dueDateMillis)) },
                            ),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Text(
                        if (PayLaterSplit.laterPaymentsCountAsSpending(oneInstallment)) {
                            "Each later payment counts as spending."
                        } else {
                            "Already counted in the original purchase."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = split != null, onClick = { split?.let { viewModel.create(it, onDismiss) } }) { Text(stringResource(R.string.splits_create)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onMoreOptions) { Text(stringResource(R.string.quick_split_dialog_more_options)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) }
            }
        },
    )
}

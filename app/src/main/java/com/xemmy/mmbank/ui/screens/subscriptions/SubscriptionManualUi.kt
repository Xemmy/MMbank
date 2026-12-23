package com.xemmy.mmbank.ui.screens.subscriptions

import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.ui.designsystem.MMAlertDialog
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.MMKeyboard
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.designsystem.SearchField
import com.xemmy.mmbank.ui.designsystem.last
import com.xemmy.mmbank.ui.util.AMOUNT_MASK
import com.xemmy.mmbank.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.intelligence.ChargeFilter
import com.xemmy.mmbank.domain.intelligence.SubscriptionForm
import com.xemmy.mmbank.domain.intelligence.SubscriptionLinks
import com.xemmy.mmbank.domain.model.Subscription
import com.xemmy.mmbank.domain.model.SubscriptionCadence
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MoneyField
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.screens.paylater.DatePickField
import com.xemmy.mmbank.ui.util.cadenceLabel
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.offMain
import com.xemmy.mmbank.util.AmountInput
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.stringResource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private fun ChargeFilter.Preset.labelRes(): Int = when (this) {
    ChargeFilter.Preset.ALL -> R.string.period_all
    ChargeFilter.Preset.THIS_MONTH -> R.string.period_this_month
    ChargeFilter.Preset.LAST_3_MONTHS -> R.string.period_last_3_months
    ChargeFilter.Preset.THIS_YEAR -> R.string.period_this_year
}

/** The charge search the two pickers share: text/amount query plus a date range. */
internal class ChargeSearch {
    var query by mutableStateOf("")
    var preset by mutableStateOf(ChargeFilter.Preset.ALL)
    var custom by mutableStateOf(false)
    var from by mutableStateOf<LocalDate?>(null)
    var to by mutableStateOf<LocalDate?>(null)

    /** The first [limit] of [rows] it finds, looked for off the drawing thread; null until the first answer. */
    @Composable
    fun found(rows: List<Transaction>, limit: Int): List<Transaction>? {
        val found by produceState<List<Transaction>?>(null, rows, query, from, to) {
            val asked = ChargeFilter.Search(query, from, to)
            value = offMain { rows.asSequence().filter(asked::matches).take(limit).toList() }
        }
        return found
    }
}

@Composable
internal fun ChargeSearchBar(search: ChargeSearch) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SearchField(search.query, { search.query = it }, placeholder = stringResource(R.string.subscription_manual_ui_search_name_amount_or_sms))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ChargeFilter.Preset.entries.forEach { preset ->
                MMFilterChip(
                    label = stringResource(preset.labelRes()),
                    selected = !search.custom && search.preset == preset,
                    onClick = {
                        search.custom = false
                        search.preset = preset
                        val (f, t) = preset.range(LocalDate.now())
                        search.from = f
                        search.to = t
                    },
                )
            }
            MMFilterChip(
                label = stringResource(R.string.subscription_manual_ui_custom),
                selected = search.custom,
                onClick = {
                    search.custom = true
                    if (search.from == null) search.from = LocalDate.now().minusMonths(1)
                    if (search.to == null) search.to = LocalDate.now()
                },
            )
        }
        if (search.custom) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DatePickField(stringResource(R.string.activity_from), search.from ?: LocalDate.now(), onPick = { search.from = it }, modifier = Modifier.weight(1f))
                DatePickField(stringResource(R.string.activity_to), search.to ?: LocalDate.now(), onPick = { search.to = it }, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun chargeLabel(tx: Transaction): String =
    joinText(listOf(rememberDateText().date(tx.timestampMillis), tx.merchant ?: stringResource(R.string.no_merchant)))

/** Backs the editor's "Add to subscription" picker. */
class SubscriptionLinkViewModel(private val container: AppContainer) : ViewModel() {
    private val repository get() = container.subscriptionRepository

    val subscriptions: StateFlow<List<Subscription>> = repository.observeActive()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The subscription row a transaction is currently linked to, or null. */
    suspend fun linkedSubscriptionId(transactionId: Long): Long? =
        repository.links().firstOrNull { it.transactionId == transactionId }?.subscriptionId

    fun attach(charge: Transaction, subscriptionId: Long, onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching {
                repository.link(charge.id, subscriptionId)
                repository.rescan(container.transactionRepository.getAllReal())
            }.onFailure { container.recordError("SubscriptionLinkViewModel.attach", it) }
            onDone()
        }
    }

    fun attachAsNew(charge: Transaction, onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching {
                val manual = SubscriptionLinks.manualFrom(charge)
                val id = repository.saveManual(manual)
                repository.link(charge.id, id)
                repository.rescan(container.transactionRepository.getAllReal())
            }.onFailure { container.recordError("SubscriptionLinkViewModel.attachAsNew", it) }
            onDone()
        }
    }

    fun detach(charge: Transaction, onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching {
                repository.unlink(charge.id)
                repository.rescan(container.transactionRepository.getAllReal())
            }.onFailure { container.recordError("SubscriptionLinkViewModel.detach", it) }
            onDone()
        }
    }
}

/** "Add to subscription" on a saved purchase: pick a subscription, or start a new one from it. */
@Composable
fun SubscriptionPickerDialog(
    charge: Transaction,
    onDismiss: () -> Unit,
    viewModel: SubscriptionLinkViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val hidden = LocalHideBalances.current
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    var currentId by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(charge.id) { currentId = viewModel.linkedSubscriptionId(charge.id) }
    val current = subscriptions.firstOrNull { it.id == currentId }?.let { joinText(listOf(it.merchant, moneyLabel(it.averageAmount, it.currencyCode, hidden))) }

    MMAlertDialog(
        onDismissRequest = onDismiss,
        scrolls = false,
        title = { Text(stringResource(R.string.subscription_manual_ui_add_to_subscription)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.subscription_manual_ui_counts_toward),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                current?.let { Text(stringResource(R.string.subscription_manual_ui_linked_to, it), style = MaterialTheme.typography.labelLarge) }
                // The list takes what is left, so the buttons under it stay in reach.
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(subscriptions, key = { it.id }) { sub ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.attach(charge, sub.id, onDismiss) }
                                .padding(vertical = 10.dp),
                        ) {
                            Text(sub.merchant, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                joinText(listOf(cadenceLabel(sub.cadence), moneyLabel(sub.averageAmount, sub.currencyCode, hidden))),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                TextButton(onClick = { viewModel.attachAsNew(charge, onDismiss) }) { Text(stringResource(R.string.subscription_manual_ui_new_subscription_from_this_charge)) }
                if (currentId != null) {
                    TextButton(onClick = { viewModel.detach(charge, onDismiss) }) { Text(stringResource(R.string.subscription_manual_ui_remove_link)) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.subscription_manual_ui_close)) } },
    )
}

/** Add (initial == null) or edit a subscription: name, amount, currency, how often, and when it renews next. */
@Composable
fun SubscriptionEditorDialog(
    initial: Subscription?,
    defaultCurrency: String,
    onDismiss: () -> Unit,
    onSave: (Subscription) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    var merchant by remember { mutableStateOf(initial?.merchant.orEmpty()) }
    var amount by remember { mutableStateOf(initial?.averageAmount?.let(AmountInput::fieldText).orEmpty()) }
    var currency by remember { mutableStateOf(initial?.currencyCode ?: defaultCurrency) }
    var cadence by remember { mutableStateOf(initial?.cadence ?: SubscriptionCadence.MONTHLY) }
    var cadenceOpen by remember { mutableStateOf(false) }
    var nextDue by remember {
        mutableStateOf(
            initial?.nextDueDateMillis?.takeIf { it > 0L }
                ?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
                ?: LocalDate.now().plusMonths(1),
        )
    }
    val parsed = SubscriptionForm.validate(merchant, amount, currency)

    MMAlertDialog(
        onDismissRequest = onDismiss,
        form = true,
        title = { Text(stringResource(if (initial == null) R.string.subscription_manual_ui_add_subscription else R.string.subscription_editor_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = merchant, onValueChange = { merchant = it },
                    label = { Text(stringResource(R.string.categories_and_people_name)) }, singleLine = true, keyboardOptions = MMKeyboard.Name, modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    MoneyField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = stringResource(R.string.subscription_manual_ui_amount),
                        maxFractionDigits = 3,
                        modifier = Modifier.weight(0.6f),
                    )
                    OutlinedTextField(
                        value = currency, onValueChange = { currency = it.uppercase().take(3) },
                        label = { Text(stringResource(R.string.subscription_manual_ui_currency)) }, singleLine = true, keyboardOptions = MMKeyboard.Code.last(), modifier = Modifier.weight(0.4f),
                    )
                }
                Column {
                    Text(stringResource(R.string.subscription_manual_ui_repeats), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MMOutlinedButton(onClick = { cadenceOpen = true }, modifier = Modifier.fillMaxWidth()) { Text(cadenceLabel(cadence)) }
                    DropdownMenu(expanded = cadenceOpen, onDismissRequest = { cadenceOpen = false }) {
                        SubscriptionCadence.entries.forEach { option ->
                            DropdownMenuItem(text = { Text(cadenceLabel(option)) }, onClick = { cadence = option; cadenceOpen = false })
                        }
                    }
                }
                DatePickField(stringResource(R.string.subscription_editor_next_renewal), nextDue, onPick = { nextDue = it })
            }
        },
        confirmButton = {
            TextButton(
                enabled = parsed != null,
                onClick = {
                    val nextMillis = nextDue.atStartOfDay(zone).toInstant().toEpochMilli()
                    onSave(SubscriptionForm.build(initial, parsed!!, cadence, nextMillis))
                },
            ) { Text(stringResource(if (initial == null) R.string.categories_and_people_add else R.string.preferences_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

/** First step of "Add subscription": pick from existing transactions, or type one in. */
@Composable
fun AddSubscriptionChooser(onDismiss: () -> Unit, onFromTransaction: () -> Unit, onManual: () -> Unit) {
    MMAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.subscription_manual_ui_add_subscription)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MMOutlinedButton(onClick = onFromTransaction, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.subscription_manual_ui_from_an_existing_transaction)) }
                MMOutlinedButton(onClick = onManual, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.subscription_manual_ui_add_new)) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

/** A searchable list of purchases (name, amount, SMS text, date); tapping one starts a subscription from it. */
@Composable
fun TransactionPickDialog(transactions: List<Transaction>, onDismiss: () -> Unit, onPick: (Transaction) -> Unit) {
    val hidden = LocalHideBalances.current
    val search = remember { ChargeSearch() }
    val shown = search.found(transactions, limit = 100)
    MMAlertDialog(
        onDismissRequest = onDismiss,
        scrolls = false,
        title = { Text(stringResource(R.string.subscription_manual_ui_choose_a_transaction)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChargeSearchBar(search)
                if (shown?.isEmpty() == true) {
                    Text(
                        stringResource(R.string.subscription_picker_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LazyColumn {
                    items(shown.orEmpty(), key = { it.id }) { tx ->
                        Column(Modifier.fillMaxWidth().clickable { onPick(tx) }.padding(vertical = 8.dp)) {
                            Text(chargeLabel(tx), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                moneyLabel(tx.amount, tx.currencyCode, hidden),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            ChargeFilter.snippet(tx, figureMask = AMOUNT_MASK.takeIf { hidden })?.let {
                                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

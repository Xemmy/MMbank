package com.xemmy.mmbank.ui.screens.subscriptions

import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.util.AMOUNT_MASK
import com.xemmy.mmbank.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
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
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.screens.paylater.DatePickField
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.stringResource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal fun cadenceName(cadence: SubscriptionCadence): String = when (cadence) {
    SubscriptionCadence.WEEKLY -> "Weekly"
    SubscriptionCadence.BIWEEKLY -> "Every 2 weeks"
    SubscriptionCadence.MONTHLY -> "Monthly"
    SubscriptionCadence.QUARTERLY -> "Quarterly"
    SubscriptionCadence.SEMI_ANNUAL -> "Every 6 months"
    SubscriptionCadence.YEARLY -> "Yearly"
}

/** The charge search the two pickers share: text/amount query plus a date range. */
internal class ChargeSearch {
    var query by mutableStateOf("")
    var preset by mutableStateOf(ChargeFilter.Preset.ALL)
    var custom by mutableStateOf(false)
    var from by mutableStateOf<LocalDate?>(null)
    var to by mutableStateOf<LocalDate?>(null)

    fun matches(tx: Transaction): Boolean = ChargeFilter.matches(tx, query, from, to)
}

@Composable
internal fun ChargeSearchBar(search: ChargeSearch) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = search.query, onValueChange = { search.query = it },
            label = { Text(stringResource(R.string.subscription_manual_ui_search_name_amount_or_sms)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ChargeFilter.Preset.entries.forEach { preset ->
                MMFilterChip(
                    label = preset.label,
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
    val current = subscriptions.firstOrNull { it.id == currentId }?.let { "${it.merchant} · ${moneyLabel(it.averageAmount, it.currencyCode, hidden)}" }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.subscription_manual_ui_add_to_subscription)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Counts this charge toward the subscription's history and next renewal.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                current?.let { Text(stringResource(R.string.subscription_manual_ui_linked_to, it), style = MaterialTheme.typography.labelLarge) }
                LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    items(subscriptions, key = { it.id }) { sub ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.attach(charge, sub.id, onDismiss) }
                                .padding(vertical = 10.dp),
                        ) {
                            Text(sub.merchant, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${cadenceName(sub.cadence)} · ${moneyLabel(sub.averageAmount, sub.currencyCode, hidden)}",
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
    var amount by remember { mutableStateOf(initial?.averageAmount?.toPlainString().orEmpty()) }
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add subscription" else "Edit subscription") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = merchant, onValueChange = { merchant = it },
                    label = { Text(stringResource(R.string.categories_and_people_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = amount, onValueChange = { amount = it },
                        label = { Text(stringResource(R.string.subscription_manual_ui_amount)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = amount.isNotBlank() && SubscriptionForm.validate("x", amount, "AED") == null,
                        modifier = Modifier.weight(0.6f),
                    )
                    OutlinedTextField(
                        value = currency, onValueChange = { currency = it.uppercase().take(3) },
                        label = { Text(stringResource(R.string.subscription_manual_ui_currency)) }, singleLine = true, modifier = Modifier.weight(0.4f),
                    )
                }
                Column {
                    Text(stringResource(R.string.subscription_manual_ui_repeats), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MMOutlinedButton(onClick = { cadenceOpen = true }, modifier = Modifier.fillMaxWidth()) { Text(cadenceName(cadence)) }
                    DropdownMenu(expanded = cadenceOpen, onDismissRequest = { cadenceOpen = false }) {
                        SubscriptionCadence.entries.forEach { option ->
                            DropdownMenuItem(text = { Text(cadenceName(option)) }, onClick = { cadence = option; cadenceOpen = false })
                        }
                    }
                }
                DatePickField("Next renewal", nextDue, onPick = { nextDue = it })
            }
        },
        confirmButton = {
            TextButton(
                enabled = parsed != null,
                onClick = {
                    val nextMillis = nextDue.atStartOfDay(zone).toInstant().toEpochMilli()
                    onSave(SubscriptionForm.build(initial, parsed!!, cadence, nextMillis))
                },
            ) { Text(if (initial == null) "Add" else "Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

/** What the charges dialog shows for one subscription. */
data class ChargesState(
    val subscription: Subscription,
    val linked: List<Transaction> = emptyList(),
    val candidates: List<Transaction> = emptyList(),
    /** Unlinked charges with this subscription's brand key, currency and ~amount ("Link similar"). */
    val similar: List<Transaction> = emptyList(),
)

/**
 * A subscription's detail: summary, Edit, its linked charges (unlink), recent debits to add,
 * the merchant page, and Dismiss (detected rows) or Remove (user-owned rows).
 */
@Composable
fun SubscriptionChargesDialog(
    state: ChargesState,
    onDismiss: () -> Unit,
    onAdd: (Transaction) -> Unit,
    onRemove: (Transaction) -> Unit,
    onLinkSimilar: () -> Unit,
    onEdit: () -> Unit,
    onOpenMerchant: () -> Unit,
    onRename: () -> Unit,
    onSplitTwin: (() -> Unit)? = null,
    onEditTransaction: (Transaction) -> Unit,
    onDismissRow: (() -> Unit)?,
    onNever: (() -> Unit)?,
    onDeleteSubscription: (() -> Unit)?,
) {
    val hidden = LocalHideBalances.current
    val sub = state.subscription
    val search = remember { ChargeSearch() }
    val shownCandidates = state.candidates.filter(search::matches).take(40)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(sub.merchant) },
        text = {
            LazyColumn(Modifier.heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                item {
                    Text(
                        "${moneyLabel(sub.averageAmount, sub.currencyCode, hidden)} · ${cadenceName(sub.cadence)}" +
                            (if (sub.lines > 1) " · ${sub.lines} per cycle" else ""),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        joinText(
                            listOf(
                                stringResource(R.string.subscriptions_next_renewal, rememberDateText().date(sub.nextDueDateMillis)),
                                stringResource(if (sub.isManual) R.string.subscriptions_yours else R.string.subscriptions_detected),
                            ),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = onEdit) { Text(stringResource(R.string.subscription_manual_ui_edit)) }
                        TextButton(onClick = onOpenMerchant) { Text(stringResource(R.string.subscription_manual_ui_merchant_page)) }
                        TextButton(onClick = onRename) { Text(stringResource(R.string.subscription_manual_ui_rename)) }
                    }
                    if (onSplitTwin != null) TextButton(onClick = onSplitTwin) { Text(stringResource(R.string.subscription_manual_ui_split_into_2)) }
                }
                item { SectionLabel("Linked charges") }
                if (state.similar.isNotEmpty()) {
                    item {
                        TextButton(onClick = onLinkSimilar) { Text(stringResource(R.string.subscription_manual_ui_link_similar_charges, state.similar.size)) }
                    }
                }
                if (state.linked.isEmpty()) {
                    item {
                        Text(
                            "None yet. Charges the app already matched by name are not listed here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(state.linked, key = { "l${it.id}" }) { tx ->
                    ChargeRow(tx, action = "Unlink", onAction = { onRemove(tx) }, onEdit = { onEditTransaction(tx) })
                }
                item { SectionLabel("Add a charge") }
                item { ChargeSearchBar(search) }
                if (shownCandidates.isEmpty()) {
                    item {
                        Text(
                            "No matching ${sub.currencyCode} purchases to add.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(shownCandidates, key = { "c${it.id}" }) { tx ->
                    ChargeRow(tx, action = "Add", onAction = { onAdd(tx) }, onEdit = { onEditTransaction(tx) })
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.subscription_manual_ui_done)) } },
        dismissButton = {
            Row {
                onDismissRow?.let { TextButton(onClick = it) { Text(stringResource(R.string.subscription_manual_ui_dismiss)) } }
                onNever?.let { TextButton(onClick = it) { Text(stringResource(R.string.subscription_manual_ui_never)) } }
                onDeleteSubscription?.let { TextButton(onClick = it) { Text(stringResource(R.string.categories_and_people_remove)) } }
            }
        },
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
    )
}

@Composable
private fun ChargeRow(tx: Transaction, action: String, onAction: () -> Unit, onEdit: () -> Unit) {
    val hidden = LocalHideBalances.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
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
        TextButton(onClick = onEdit) { Text(stringResource(R.string.subscription_manual_ui_edit)) }
        TextButton(onClick = onAction) { Text(action) }
    }
}

/** First step of "Add subscription": pick from existing transactions, or type one in. */
@Composable
fun AddSubscriptionChooser(onDismiss: () -> Unit, onFromTransaction: () -> Unit, onManual: () -> Unit) {
    AlertDialog(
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
    val shown = transactions.filter(search::matches).take(100)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.subscription_manual_ui_choose_a_transaction)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChargeSearchBar(search)
                if (shown.isEmpty()) {
                    Text(
                        "No matching purchases.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(shown, key = { it.id }) { tx ->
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

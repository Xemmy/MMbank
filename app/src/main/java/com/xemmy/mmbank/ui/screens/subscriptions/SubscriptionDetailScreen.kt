package com.xemmy.mmbank.ui.screens.subscriptions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.R
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.intelligence.ChargeFilter
import com.xemmy.mmbank.domain.intelligence.SubscriptionLinks
import com.xemmy.mmbank.domain.intelligence.SubscriptionRadarEngine
import com.xemmy.mmbank.domain.intelligence.SubscriptionTotals
import com.xemmy.mmbank.domain.model.Subscription
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.EmptyState
import com.xemmy.mmbank.ui.designsystem.LoadingState
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.AMOUNT_MASK
import com.xemmy.mmbank.ui.util.cadenceLabel
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.rememberCurrentDate
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.rememberUndoSnackbar
import com.xemmy.mmbank.ui.util.stringResource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

data class SubscriptionDetailState(
    /** False until the row was read once, so a page still opening is not mistaken for a removed row. */
    val loaded: Boolean = false,
    val row: Subscription? = null,
    /** The charges behind it, newest first. */
    val charges: List<Transaction> = emptyList(),
    /** Those the user (or the app, for the user's own rows) linked; the rest only match by name and amount. */
    val linkedIds: Set<Long> = emptySet(),
    /** Unlinked charges that look like this subscription's. */
    val similar: List<Transaction> = emptyList(),
    /** Every other payment that could be added, newest first. */
    val candidates: List<Transaction> = emptyList(),
)

class SubscriptionDetailViewModel(savedState: SavedStateHandle, container: AppContainer) : ViewModel() {

    private val id: Long = savedState.get<Long>("subscriptionId") ?: -1L
    val actions = SubscriptionActions(container, viewModelScope)
    val defaultCurrency: String = container.preferences.defaultCurrency

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<SubscriptionDetailState> = combine(
        container.subscriptionRepository.observe(id),
        container.subscriptionRepository.observeLinks(),
        // Only a signal that a payment changed: subscriptions always read the real ledger, whatever Demo says.
        container.transactionRepository.observeTransactions(),
    ) { row, links, _ -> row to links }
        .mapLatest { (row, links) ->
            if (row == null) return@mapLatest SubscriptionDetailState(loaded = true)
            val ledger = container.transactionRepository.getAllReal()
            val charges = container.subscriptionRepository.chargesOf(row, ledger)
            val shown = charges.map { it.id }.toSet()
            SubscriptionDetailState(
                loaded = true,
                row = row,
                charges = charges.sortedByDescending { it.timestampMillis },
                linkedIds = SubscriptionLinks.linkedTo(row.id, links),
                similar = SubscriptionLinks.similar(ledger, links, row).filter { it.id !in shown },
                candidates = SubscriptionLinks.candidates(ledger, links, row, limit = Int.MAX_VALUE).filter { it.id !in shown },
            )
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SubscriptionDetailState())
}

/**
 * One subscription: what it costs, when it renews, every charge behind it, and the answers only the
 * user has ("It ended", "Not a subscription", which charges belong to it).
 */
@Composable
fun SubscriptionDetailScreen(
    onBack: () -> Unit,
    onOpenMerchant: (String) -> Unit,
    onOpenTransaction: (Long) -> Unit,
    viewModel: SubscriptionDetailViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val renaming by viewModel.actions.renaming.collectAsStateWithLifecycle()
    val snackbar = rememberUndoSnackbar(viewModel.actions.events)
    var editing by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var rejecting by remember { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var allCharges by rememberSaveable { mutableStateOf(false) }
    val search = remember { ChargeSearch() }

    val row = state.row
    if (row == null) {
        // Deleted from here: the page stays while the message offers Undo.
        MMScaffold(title = stringResource(R.string.plan_entry_subscriptions), onBack = onBack, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
            if (state.loaded) {
                EmptyState(title = stringResource(R.string.subscription_detail_gone), icon = Icons.Filled.Autorenew, modifier = Modifier.padding(padding))
            } else {
                LoadingState(Modifier.padding(padding))
            }
        }
        return
    }
    val actions = viewModel.actions

    MMScaffold(
        title = row.merchant,
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbar) },
        actions = {
            DetailMenu(
                row = row,
                onEdit = { editing = true },
                onRename = { actions.startRename(row.merchant) },
                onOpenMerchant = { onOpenMerchant(row.merchant) },
                onSplit = { actions.splitTwin(row) },
                onEnd = { actions.end(row) },
                onReject = { rejecting = true },
                onRemove = { removing = true },
            )
        },
    ) { padding ->
        val list = rememberLazyListState()
        // Opened below a long list of charges, the search has to come into view.
        LaunchedEffect(adding) { if (adding) list.animateScrollToItem(ADD_ITEM) }
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = MMSpacing.gutter, end = MMSpacing.gutter, top = MMSpacing.sm, bottom = MMSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(MMSpacing.md),
        ) {
            item(key = "summary") {
                SummaryCard(
                    row = row,
                    charges = state.charges,
                    onEdit = { editing = true },
                    onTrack = { actions.track(row) },
                    onReject = { rejecting = true },
                    onEnd = { actions.end(row) },
                    onResume = { actions.restore(row) },
                )
            }
            item(key = "charges") {
                ChargesCard(
                    state = state,
                    row = row,
                    showAll = allCharges,
                    onShowAll = { allCharges = true },
                    onOpen = onOpenTransaction,
                    onUnlink = actions::unlink,
                    onLinkSimilar = { actions.link(row, state.similar) },
                )
            }
            if (!row.dismissed) item(key = "add") {
                if (!adding) {
                    MMOutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.subscription_detail_add_charge))
                    }
                } else {
                    AddChargeCard(state.candidates, row, search, onAdd = { actions.link(row, listOf(it)) }, onClose = { adding = false })
                }
            }
        }
    }

    renaming?.let { asked ->
        RenameMerchantDialog(
            from = asked.merchant,
            count = asked.count,
            initialTo = asked.merchant,
            onDismiss = { actions.renaming.value = null },
            onConfirm = actions::rename,
        )
    }
    if (editing) {
        SubscriptionEditorDialog(
            initial = row,
            defaultCurrency = viewModel.defaultCurrency,
            onDismiss = { editing = false },
            onSave = { actions.saveEdit(row, it); editing = false },
        )
    }
    if (rejecting) {
        NotASubscriptionDialog(
            merchant = row.merchant,
            onDismiss = { rejecting = false },
            onHide = { rejecting = false; actions.hide(row) },
            onNever = { rejecting = false; actions.never(row) },
        )
    }
    if (removing) {
        AlertDialog(
            onDismissRequest = { removing = false },
            title = { Text(stringResource(R.string.subscription_detail_remove_title, row.merchant)) },
            text = { Text(stringResource(R.string.subscription_detail_remove_body)) },
            confirmButton = {
                TextButton(onClick = { removing = false; actions.remove(row) }) { Text(stringResource(R.string.categories_and_people_remove)) }
            },
            dismissButton = { TextButton(onClick = { removing = false }) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
        )
    }
}

@Composable
private fun DetailMenu(
    row: Subscription,
    onEdit: () -> Unit,
    onRename: () -> Unit,
    onOpenMerchant: () -> Unit,
    onSplit: () -> Unit,
    onEnd: () -> Unit,
    onReject: () -> Unit,
    onRemove: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.cd_more_for, row.merchant))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            @Composable
            fun entry(text: Int, onClick: () -> Unit) =
                DropdownMenuItem(text = { Text(stringResource(text)) }, onClick = { open = false; onClick() })
            entry(R.string.subscription_manual_ui_edit, onEdit)
            entry(R.string.rename_merchant_dialog_rename_merchant, onRename)
            entry(R.string.subscription_manual_ui_merchant_page, onOpenMerchant)
            if (row.lines > 1) entry(R.string.subscription_manual_ui_split_into_2, onSplit)
            // Already off the list: the page itself offers to bring it back.
            if (row.dismissed) return@DropdownMenu
            if (row.endedAtMillis == null) entry(R.string.subscriptions_it_ended, onEnd)
            // A detected row would only be found again, so it is hidden instead of removed.
            if (row.isManual) entry(R.string.categories_and_people_remove, onRemove) else entry(R.string.subscriptions_not_a_subscription, onReject)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SummaryCard(
    row: Subscription,
    charges: List<Transaction>,
    onEdit: () -> Unit,
    onTrack: () -> Unit,
    onReject: () -> Unit,
    onEnd: () -> Unit,
    onResume: () -> Unit,
) {
    val hidden = LocalHideBalances.current
    val zone = remember { ZoneId.systemDefault() }
    val today = rememberCurrentDate(zone)
    val dates = rememberDateText()
    val ended = row.endedAtMillis
    val possible = ended == null && !row.dismissed && row.confidence < SubscriptionRadarEngine.CONFIDENT
    val stopped = ended == null && !row.dismissed && SubscriptionTotals.probablyStopped(row, today.atStartOfDay(zone).toInstant().toEpochMilli(), zone)
    MMCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
            Text(
                moneyLabel(row.averageAmount, row.currencyCode, hidden),
                style = MaterialTheme.typography.headlineMedium,
                color = MMTheme.colors.textPrimary,
            )
            Column {
                Text(cadenceText(row), style = MaterialTheme.typography.bodyLarge, color = MMTheme.colors.textPrimary)
                if (!row.dismissed) {
                    val renewal = renewalText(row, today, zone, stopped)
                    Text(
                        if (ended != null || stopped) renewal else stringResource(R.string.subscriptions_next_renewal, renewal),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MMTheme.colors.textPrimary,
                    )
                }
            }
            Column {
                row.previousAmount?.takeIf { it.compareTo(row.averageAmount) != 0 }?.let {
                    Detail(stringResource(R.string.subscriptions_was, moneyLabel(it, row.currencyCode, hidden)))
                }
                if (ended == null && !stopped && !row.dismissed) {
                    Detail(stringResource(R.string.subscription_detail_per_year, moneyLabel(SubscriptionTotals.yearly(row), row.currencyCode, hidden)))
                }
                paidSoFar(row, charges)?.let { total ->
                    Detail(
                        stringResource(
                            R.string.subscription_detail_paid_so_far,
                            moneyLabel(total, row.currencyCode, hidden),
                            dates.date(charges.last().timestampMillis),
                        ),
                    )
                }
                if (!row.isManual) Detail(stringResource(R.string.subscription_detail_found))
            }
            when {
                row.dismissed -> Detail(stringResource(R.string.subscription_detail_gone))
                stopped -> Text(stringResource(R.string.subscription_detail_stopped), style = MaterialTheme.typography.bodyMedium, color = MMTheme.colors.warning)
                possible -> Text(stringResource(R.string.subscription_detail_possible), style = MaterialTheme.typography.bodyMedium, color = MMTheme.colors.textSecondary)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                when {
                    row.dismissed -> MMOutlinedButton(onClick = onResume) { Text(stringResource(R.string.subscriptions_restore)) }
                    ended != null -> MMOutlinedButton(onClick = onResume) { Text(stringResource(R.string.subscriptions_still_running)) }
                    possible -> {
                        FilledTonalButton(onClick = onTrack) { Text(stringResource(R.string.bills_track)) }
                        MMOutlinedButton(onClick = onReject) { Text(stringResource(R.string.subscriptions_not_a_subscription)) }
                    }
                    else -> {
                        MMOutlinedButton(onClick = onEnd) { Text(stringResource(R.string.subscriptions_it_ended)) }
                        MMOutlinedButton(onClick = onEdit) { Text(stringResource(R.string.subscription_manual_ui_edit)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Detail(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MMTheme.colors.textSecondary)
}

/** What the listed [charges] add up to, or null when there are none or one is in another currency. */
internal fun paidSoFar(row: Subscription, charges: List<Transaction>): BigDecimal? =
    charges.takeIf { list -> list.isNotEmpty() && list.all { it.currencyCode.equals(row.currencyCode, ignoreCase = true) } }
        ?.fold(BigDecimal.ZERO) { sum, tx -> sum + tx.amount }

@Composable
private fun ChargesCard(
    state: SubscriptionDetailState,
    row: Subscription,
    showAll: Boolean,
    onShowAll: () -> Unit,
    onOpen: (Long) -> Unit,
    onUnlink: (Transaction) -> Unit,
    onLinkSimilar: () -> Unit,
) {
    val shown = if (showAll) state.charges else state.charges.take(FIRST_CHARGES)
    MMCard(Modifier.fillMaxWidth()) {
        Text(
            pluralStringResource(R.plurals.subscription_detail_charges, state.charges.size, state.charges.size.toString()),
            style = MaterialTheme.typography.titleMedium,
            color = MMTheme.colors.textPrimary,
        )
        if (state.charges.isEmpty()) {
            Detail(stringResource(R.string.subscription_detail_no_charges))
        } else if (state.linkedIds.isEmpty()) {
            Detail(stringResource(R.string.subscription_detail_matched_by_name))
        }
        if (state.similar.isNotEmpty()) {
            MMOutlinedButton(onClick = onLinkSimilar) {
                Text(pluralStringResource(R.plurals.subscription_detail_link_similar, state.similar.size, state.similar.size.toString()))
            }
        }
        shown.forEachIndexed { index, tx ->
            if (index > 0) HorizontalDivider(color = MMTheme.colors.borderSubtle)
            ChargeRow(
                tx = tx,
                name = tx.merchant?.takeIf { !it.equals(row.merchant, ignoreCase = true) },
                action = if (tx.id in state.linkedIds) R.string.integrity_unlink else null,
                onAction = { onUnlink(tx) },
                onOpen = { onOpen(tx.id) },
            )
        }
        if (shown.size < state.charges.size) {
            TextButton(onClick = onShowAll) { Text(stringResource(R.string.subscription_detail_show_all, state.charges.size.toString())) }
        }
    }
}

@Composable
private fun AddChargeCard(
    candidates: List<Transaction>,
    row: Subscription,
    search: ChargeSearch,
    onAdd: (Transaction) -> Unit,
    onClose: () -> Unit,
) {
    val shown = candidates.asSequence().filter(search::matches).take(MAX_CANDIDATES).toList()
    MMCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.subscription_detail_add_charge),
                style = MaterialTheme.typography.titleMedium,
                color = MMTheme.colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onClose) { Text(stringResource(R.string.subscription_manual_ui_done)) }
        }
        ChargeSearchBar(search)
        if (shown.isEmpty()) Detail(stringResource(R.string.subscription_detail_nothing_to_add, row.currencyCode))
        shown.forEachIndexed { index, tx ->
            if (index > 0) HorizontalDivider(color = MMTheme.colors.borderSubtle)
            ChargeRow(
                tx = tx,
                name = tx.merchant ?: stringResource(R.string.no_merchant),
                action = R.string.categories_and_people_add,
                onAction = { onAdd(tx) },
                onOpen = null,
            )
        }
    }
}

/** One payment: when, how much, and (for a payment not named like the subscription) whose it was. */
@Composable
private fun ChargeRow(tx: Transaction, name: String?, action: Int?, onAction: () -> Unit, onOpen: (() -> Unit)?) {
    val hidden = LocalHideBalances.current
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier)
            .heightIn(min = 56.dp)
            .padding(vertical = MMSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm),
    ) {
        Column(Modifier.weight(1f)) {
            Text(moneyLabel(tx.amount, tx.currencyCode, hidden), style = MaterialTheme.typography.titleSmall, color = MMTheme.colors.textPrimary)
            Detail(joinText(listOfNotNull(rememberDateText().date(tx.timestampMillis), name)))
            // Two payments of one price are told apart by their message.
            if (onOpen == null) {
                ChargeFilter.snippet(tx, figureMask = AMOUNT_MASK.takeIf { hidden })?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.textSecondary, maxLines = 2)
                }
            }
        }
        if (action != null) TextButton(onClick = onAction) { Text(stringResource(action)) }
    }
}

/** "Monthly", or "Monthly × 2" for two identical lines. */
@Composable
internal fun cadenceText(row: Subscription): String {
    val name = cadenceLabel(row.cadence)
    return if (row.lines > 1) stringResource(R.string.subscriptions_cadence_lines, name, row.lines.toString()) else name
}

/** What matters about its dates: ended, last charged when it seems to have stopped, else the next renewal. */
@Composable
internal fun renewalText(row: Subscription, today: LocalDate, zone: ZoneId, stopped: Boolean): String {
    val dates = rememberDateText()
    val ended = row.endedAtMillis
    return when {
        ended != null -> stringResource(R.string.subscriptions_ended_on, dates.short(ended, today))
        stopped -> stringResource(R.string.subscriptions_last_charged, dates.short(row.lastSeenMillis, today))
        else -> renewalLabel(row.nextDueDateMillis, today, zone)
    }
}

/** "Not a subscription": this one, or anything at the merchant. */
@Composable
internal fun NotASubscriptionDialog(merchant: String, onDismiss: () -> Unit, onHide: () -> Unit, onNever: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.subscriptions_not_a_subscription)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                Text(stringResource(R.string.subscriptions_not_body, merchant))
                MMOutlinedButton(onClick = onHide, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.subscriptions_hide_one)) }
                MMOutlinedButton(onClick = onNever, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.subscriptions_never_merchant)) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

private const val FIRST_CHARGES = 6
/** Summary, charges, then "Add a charge". */
private const val ADD_ITEM = 2
private const val MAX_CANDIDATES = 30

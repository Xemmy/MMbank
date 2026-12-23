package com.xemmy.mmbank.ui.screens.subscriptions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.R
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.intelligence.SubscriptionGroups
import com.xemmy.mmbank.domain.intelligence.SubscriptionLinks
import com.xemmy.mmbank.domain.intelligence.SubscriptionRadarEngine
import com.xemmy.mmbank.domain.intelligence.SubscriptionTotals
import com.xemmy.mmbank.domain.model.Subscription
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.repository.RescanCounts
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.DialogList
import com.xemmy.mmbank.ui.designsystem.EmptyState
import com.xemmy.mmbank.ui.designsystem.LoadingState
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.ui.designsystem.MMAlertDialog
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.MMSwitchRow
import com.xemmy.mmbank.ui.designsystem.SearchField
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.dueLabel
import com.xemmy.mmbank.ui.util.join
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.offMain
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.rememberCurrentDate
import com.xemmy.mmbank.ui.util.rememberNewRowSpotlight
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.rememberTopPinnedListState
import com.xemmy.mmbank.ui.util.rememberUndoSnackbar
import com.xemmy.mmbank.ui.util.spotlight
import com.xemmy.mmbank.ui.util.stringResource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SubscriptionsUiState(
    /** False until the list was read once: an empty list then really is empty. */
    val loaded: Boolean = false,
    val subscriptions: List<Subscription> = emptyList(),
    /** Found, but not sure enough to count: the user tracks it or says it is not a subscription. */
    val possible: List<Subscription> = emptyList(),
    /** Cancelled, kept for their history. */
    val ended: List<Subscription> = emptyList(),
    /** Off the list, and not to be found again. */
    val removed: List<Subscription> = emptyList(),
) {
    val isEmpty: Boolean get() = subscriptions.isEmpty() && possible.isEmpty() && ended.isEmpty() && removed.isEmpty()
}

class SubscriptionsViewModel(private val container: AppContainer) : ViewModel() {

    val actions = SubscriptionActions(container)
    val defaultCurrency: String get() = container.preferences.defaultCurrency

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning

    val uiState: StateFlow<SubscriptionsUiState> = combine(
        container.subscriptionRepository.observeActive(),
        container.subscriptionRepository.observePossible(),
        container.subscriptionRepository.observeEnded(),
        container.subscriptionRepository.observeDismissed(),
    ) { active, possible, ended, removed -> SubscriptionsUiState(true, active, possible, ended, removed) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SubscriptionsUiState())

    /** "Never" merchants, brand key to the name the bank writes. */
    val neverNames: StateFlow<Map<String, String>> = actions.neverKeys
        .map { keys -> if (keys.isEmpty()) emptyMap() else SubscriptionLinks.readableNames(keys, container.transactionRepository.getAllReal()) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    init {
        // Opening the screen re-checks the ledger, at most once every 10 minutes per app run.
        val now = System.currentTimeMillis()
        if (now - lastAutoScanMillis > AUTO_SCAN_INTERVAL_MILLIS) {
            lastAutoScanMillis = now
            scan(announce = false)
        }
    }

    /**
     * Re-checks every merchant in the real ledger. A captured payment already re-checks its own merchant;
     * this picks up older history. [announce] false: the check on opening the screen, which speaks only
     * when a subscription came or went.
     */
    fun scan(announce: Boolean = true) {
        if (_scanning.value) return
        viewModelScope.launch {
            _scanning.value = true
            val check: suspend () -> Unit = {
                val counts = container.subscriptionRepository.rescan(container.transactionRepository.getAllReal())
                if (announce || counts.changedTheList) actions.say(scanMessage(counts, container.say))
            }
            if (announce) {
                container.userAction("SubscriptionsViewModel.scan", check).await()
            } else {
                runCatching { check() }.onFailure { container.recordError("SubscriptionsViewModel.scan", it) }
            }
            _scanning.value = false
        }
    }

    private val _verdicts = MutableStateFlow<List<SubscriptionRadarEngine.Verdict>?>(null)
    val verdicts: StateFlow<List<SubscriptionRadarEngine.Verdict>?> = _verdicts

    /** Loads the radar's verdict on every merchant with repeat charges: detected, possible, or why not. */
    fun openExplain() {
        container.userAction("SubscriptionsViewModel.openExplain") {
            _verdicts.value = offMain {
                SubscriptionRadarEngine.explain(
                    container.transactionRepository.getAllReal(),
                    never = container.preferences.neverSubscriptionKeys,
                    nowMillis = System.currentTimeMillis(),
                    say = container.say,
                )
            }
        }
    }

    fun closeExplain() {
        _verdicts.value = null
    }

    private val _pickable = MutableStateFlow<List<Transaction>?>(null)
    val pickable: StateFlow<List<Transaction>?> = _pickable

    /** Loads the purchases "Add from a transaction" lets the user choose from. */
    fun openPicker() {
        container.userAction("SubscriptionsViewModel.openPicker") {
            _pickable.value = offMain {
                val all = container.transactionRepository.getAllReal()
                SubscriptionLinks.pickable(all, container.subscriptionRepository.links(), limit = Int.MAX_VALUE)
            }
        }
    }

    fun closePicker() {
        _pickable.value = null
    }

    private companion object {
        const val AUTO_SCAN_INTERVAL_MILLIS = 10 * 60 * 1000L
        @Volatile var lastAutoScanMillis = 0L
    }
}

/**
 * Every recurring charge, soonest renewal first. A row opens the subscription's own page
 * ([SubscriptionDetailScreen]); the answers a list can take in one tap ("It ended", "Track",
 * "Not a subscription") are here too.
 */
@Composable
fun SubscriptionsScreen(
    onBack: () -> Unit,
    onOpen: (Long) -> Unit,
    viewModel: SubscriptionsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scanning by viewModel.scanning.collectAsStateWithLifecycle()
    val neverNames by viewModel.neverNames.collectAsStateWithLifecycle()
    val pickable by viewModel.pickable.collectAsStateWithLifecycle()
    val verdicts by viewModel.verdicts.collectAsStateWithLifecycle()
    val actions = viewModel.actions
    val snackbar = rememberUndoSnackbar(actions.events)
    var chooserOpen by remember { mutableStateOf(false) }
    var addOpen by rememberSaveable { mutableStateOf(false) }
    var rejecting by remember { mutableStateOf<Subscription?>(null) }
    var endedOpen by rememberSaveable { mutableStateOf(false) }
    var removedOpen by rememberSaveable { mutableStateOf(false) }
    var neverOpen by rememberSaveable { mutableStateOf(false) }

    val zone = remember { ZoneId.systemDefault() }
    val today = rememberCurrentDate(zone)
    val groups = remember(state.subscriptions, today) { SubscriptionGroups.group(state.subscriptions, today, zone) }
    // The scan on opening adds rows at the top, and Undo brings one back there.
    val listState = rememberTopPinnedListState(state.subscriptions.map { it.id })
    val newRow = rememberNewRowSpotlight(
        listState,
        remember(groups) { groups.run { stopped + overdue + thisWeek + later }.map { it.id } }.takeIf { state.loaded },
    )

    MMScaffold(
        title = stringResource(R.string.plan_entry_subscriptions),
        onBack = onBack,
        actions = {
            IconButton(onClick = viewModel::openExplain) {
                Icon(Icons.Outlined.HelpOutline, contentDescription = stringResource(R.string.cd_why_isn_t_something_detected))
            }
            if (scanning) {
                CircularProgressIndicator(modifier = Modifier.padding(end = MMSpacing.md).size(24.dp))
            } else {
                IconButton(onClick = { viewModel.scan() }) {
                    Icon(Icons.Filled.Autorenew, contentDescription = stringResource(R.string.cd_scan_for_subscriptions))
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        addLabel = stringResource(R.string.cd_add_subscription),
        onAdd = { chooserOpen = true },
    ) { padding ->
        when {
            !state.loaded -> LoadingState(Modifier.padding(padding))
            state.isEmpty && neverNames.isEmpty() -> EmptyState(
                title = stringResource(R.string.subscriptions_empty_title),
                body = stringResource(R.string.subscriptions_empty_body),
                icon = Icons.Filled.Autorenew,
                modifier = Modifier.padding(padding),
                actionLabel = stringResource(R.string.cd_add_subscription),
                onAction = { chooserOpen = true },
            )
            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(
                        start = MMSpacing.gutter, end = MMSpacing.gutter, top = MMSpacing.sm, bottom = MMSpacing.fabClearance,
                    ),
                    verticalArrangement = Arrangement.spacedBy(MMSpacing.sm),
                ) {
                    if (groups.running.isNotEmpty()) item(key = "summary") { SummaryCard(groups.running) }
                    if (groups.stopped.isNotEmpty()) {
                        item(key = "h-stopped") { GroupHeader(R.string.subscriptions_did_this_stop, R.string.subscriptions_did_this_stop_detail) }
                        items(groups.stopped, key = { it.id }) { row ->
                            SubscriptionRow(row, today, zone, Modifier.spotlight(row.id in newRow.lit), stopped = true, onClick = { onOpen(row.id) }) {
                                MMOutlinedButton(onClick = { actions.end(row) }) { Text(stringResource(R.string.subscriptions_it_ended)) }
                            }
                        }
                    }
                    listOf(
                        R.string.upcoming_section_overdue to groups.overdue,
                        R.string.upcoming_section_week to groups.thisWeek,
                        R.string.upcoming_section_later to groups.later,
                    ).forEach { (title, rows) ->
                        if (rows.isEmpty()) return@forEach
                        item(key = "h-$title") { GroupHeader(title) }
                        items(rows, key = { it.id }) { row ->
                            SubscriptionRow(row, today, zone, Modifier.spotlight(row.id in newRow.lit), onClick = { onOpen(row.id) })
                        }
                    }
                    if (state.possible.isNotEmpty()) {
                        item(key = "h-possible") { GroupHeader(R.string.subscriptions_possible, R.string.subscriptions_possible_detail) }
                        items(state.possible, key = { it.id }) { row ->
                            SubscriptionRow(row, today, zone, onClick = { onOpen(row.id) }) {
                                FilledTonalButton(onClick = { newRow.expect(); actions.track(row) }) { Text(stringResource(R.string.bills_track)) }
                                MMOutlinedButton(onClick = { rejecting = row }) { Text(stringResource(R.string.subscriptions_not_a_subscription)) }
                            }
                        }
                    }
                    if (state.ended.isNotEmpty()) {
                        item(key = "h-ended") {
                            FoldHeader(stringResource(R.string.subscriptions_ended_section, state.ended.size.toString()), endedOpen) { endedOpen = !endedOpen }
                        }
                        if (endedOpen) items(state.ended, key = { it.id }) { row ->
                            SubscriptionRow(row, today, zone, onClick = { onOpen(row.id) }) {
                                MMOutlinedButton(onClick = { newRow.expect(); actions.restore(row) }) { Text(stringResource(R.string.subscriptions_still_running)) }
                            }
                        }
                    }
                    if (state.removed.isNotEmpty()) {
                        item(key = "h-removed") {
                            FoldHeader(stringResource(R.string.subscriptions_removed_section, state.removed.size.toString()), removedOpen) { removedOpen = !removedOpen }
                        }
                        if (removedOpen) items(state.removed, key = { it.id }) { row ->
                            AnswerRow(row.merchant, cadenceAndPrice(row), stringResource(R.string.subscriptions_restore)) { newRow.expect(); actions.restore(row) }
                        }
                    }
                    if (neverNames.isNotEmpty()) {
                        item(key = "h-never") {
                            FoldHeader(stringResource(R.string.subscriptions_never_section, neverNames.size.toString()), neverOpen) { neverOpen = !neverOpen }
                        }
                        if (neverOpen) items(neverNames.entries.sortedBy { it.value.lowercase() }, key = { "n${it.key}" }) { (key, name) ->
                            AnswerRow(name, null, stringResource(R.string.subscriptions_allow_again)) { actions.allow(key) }
                        }
                    }
                }
            }
        }
    }

    verdicts?.let { WhyNotDetectedDialog(it, onDismiss = viewModel::closeExplain) }
    rejecting?.let { row ->
        NotASubscriptionDialog(
            merchant = row.merchant,
            onDismiss = { rejecting = null },
            onHide = { rejecting = null; actions.hide(row) },
            onNever = { rejecting = null; actions.never(row) },
        )
    }
    if (chooserOpen) {
        AddSubscriptionChooser(
            onDismiss = { chooserOpen = false },
            onFromTransaction = { chooserOpen = false; viewModel.openPicker() },
            onManual = { chooserOpen = false; addOpen = true },
        )
    }
    pickable?.let { list ->
        TransactionPickDialog(
            transactions = list,
            onDismiss = viewModel::closePicker,
            onPick = { viewModel.closePicker(); newRow.expect(); actions.createFrom(it) },
        )
    }
    if (addOpen) {
        SubscriptionEditorDialog(
            initial = null,
            defaultCurrency = viewModel.defaultCurrency,
            onDismiss = { addOpen = false },
            onSave = { newRow.expect(); actions.add(it); addOpen = false },
        )
    }
}

/** "8 subscriptions", then what they cost, one line per currency. */
@Composable
private fun SummaryCard(running: List<Subscription>) {
    val hidden = LocalHideBalances.current
    MMCard(Modifier.fillMaxWidth()) {
        Text(
            pluralStringResource(R.plurals.subscriptions_running, running.size, running.size.toString()),
            style = MaterialTheme.typography.titleMedium,
            color = MMTheme.colors.textPrimary,
        )
        SubscriptionTotals.byCurrency(running).forEach { total ->
            Text(
                joinText(
                    listOf(
                        stringResource(R.string.subscriptions_per_month, moneyLabel(total.perMonth, total.currency, hidden)),
                        stringResource(R.string.subscription_detail_per_year, moneyLabel(total.perYear, total.currency, hidden)),
                    ),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MMTheme.colors.textSecondary,
            )
        }
    }
}

@Composable
private fun GroupHeader(title: Int, detail: Int? = null) {
    Column(Modifier.padding(top = MMSpacing.sm)) {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleSmall,
            color = MMTheme.colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        if (detail != null) Text(stringResource(detail), style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.textSecondary)
    }
}

/** A section kept folded: its rows are out of the way and out of the totals. */
@Composable
private fun FoldHeader(title: String, open: Boolean, onToggle: () -> Unit) {
    val stateText = stringResource(if (open) R.string.cd_section_open else R.string.cd_section_closed)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics { stateDescription = stateText }
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MMTheme.colors.textPrimary, modifier = Modifier.weight(1f).semantics { heading() })
        Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null, tint = MMTheme.colors.textSecondary)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubscriptionRow(
    row: Subscription,
    today: LocalDate,
    zone: ZoneId,
    modifier: Modifier = Modifier,
    stopped: Boolean = false,
    onClick: () -> Unit,
    answers: (@Composable () -> Unit)? = null,
) {
    val hidden = LocalHideBalances.current
    MMCard(modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = MMSpacing.lg, vertical = MMSpacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MMSpacing.md)) {
                Column(Modifier.weight(1f)) {
                    Text(row.merchant, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MMTheme.colors.textPrimary)
                    Text(
                        joinText(listOf(cadenceText(row), renewalText(row, today, zone, stopped))),
                        style = MaterialTheme.typography.bodySmall,
                        color = MMTheme.colors.textSecondary,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        moneyLabel(row.averageAmount, row.currencyCode, hidden),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MMTheme.colors.textPrimary,
                    )
                    row.previousAmount?.takeIf { it.compareTo(row.averageAmount) != 0 }?.let { previous ->
                        Text(
                            stringResource(R.string.subscriptions_was, moneyLabel(previous, row.currencyCode, hidden)),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (row.averageAmount > previous) MMTheme.colors.danger else MMTheme.colors.textSecondary,
                        )
                    }
                }
            }
            if (answers != null) {
                FlowRow(Modifier.padding(top = MMSpacing.xs), horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm)) { answers() }
            }
        }
    }
}

/** A row whose only question is whether to bring it back. */
@Composable
private fun AnswerRow(title: String, detail: String?, action: String, onAction: () -> Unit) {
    MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = MMSpacing.lg, end = MMSpacing.sm, top = MMSpacing.sm, bottom = MMSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MMTheme.colors.textPrimary)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.textSecondary)
            }
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
private fun cadenceAndPrice(row: Subscription): String =
    joinText(listOf(cadenceText(row), moneyLabel(row.averageAmount, row.currencyCode, LocalHideBalances.current)))

/** When the next charge is due: "in 5 days · 17 Nov". */
@Composable
internal fun renewalLabel(nextDueMillis: Long, today: LocalDate, zone: ZoneId): String {
    val due = Instant.ofEpochMilli(nextDueMillis).atZone(zone).toLocalDate()
    return dueLabel(ChronoUnit.DAYS.between(today, due), due, today, rememberSay())
}

/** The radar's verdict per merchant: detected, possible, or the reason it was not. */
@Composable
private fun WhyNotDetectedDialog(verdicts: List<SubscriptionRadarEngine.Verdict>, onDismiss: () -> Unit) {
    val hidden = LocalHideBalances.current
    val say = rememberSay()
    var query by rememberSaveable { mutableStateOf("") }
    var showBlocked by remember { mutableStateOf(false) }
    val isBlocked = { v: SubscriptionRadarEngine.Verdict ->
        (v.outcome as? SubscriptionRadarEngine.Outcome.Rejected)?.reason == SubscriptionRadarEngine.Reason.NOT_A_SUBSCRIPTION
    }
    val blockedCount = verdicts.count(isBlocked)
    // Searching shows everything; otherwise blocked merchants stay folded away.
    val shown = verdicts.filter {
        (query.isNotBlank() || showBlocked || !isBlocked(it)) &&
            (query.isBlank() || it.merchant.contains(query.trim(), ignoreCase = true))
    }
    MMAlertDialog(
        onDismissRequest = onDismiss,
        scrolls = false,
        title = { Text(stringResource(R.string.subscriptions_why_isn_t_it_detected)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                SearchField(query, { query = it }, placeholder = stringResource(R.string.subscriptions_search_merchant))
                if (blockedCount > 0) {
                    MMSwitchRow(
                        pluralStringResource(R.plurals.subscriptions_show_blocked, blockedCount, blockedCount.toString()),
                        checked = showBlocked,
                        onCheckedChange = { showBlocked = it },
                    )
                }
                if (shown.isEmpty()) {
                    Text(
                        stringResource(if (verdicts.isEmpty()) R.string.subscriptions_no_repeats else R.string.subscriptions_no_match),
                        style = MaterialTheme.typography.bodySmall,
                        color = MMTheme.colors.textSecondary,
                    )
                }
                DialogList(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                    items(shown, key = { "${it.merchant}|${it.currencyCode}|${it.amount}" }) { v ->
                        Column {
                            Text(
                                joinText(
                                    listOf(
                                        v.merchant,
                                        stringResource(R.string.subscriptions_cadence_lines, moneyLabel(v.amount, v.currencyCode, hidden), v.charges.toString()),
                                    ),
                                ),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(verdictLabel(v.outcome, say), style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.textSecondary)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.subscription_manual_ui_close)) } },
    )
}

/** Plain-language outcome for the "Why isn't it detected?" list. */
internal fun verdictLabel(outcome: SubscriptionRadarEngine.Outcome, say: Say = Say.English): String = when (outcome) {
    SubscriptionRadarEngine.Outcome.Detected -> say("subscriptions_verdict_detected", "Detected as a subscription")
    is SubscriptionRadarEngine.Outcome.Possible ->
        say("subscriptions_verdict_possible", "Possible subscription (%1\$s sure)", "${(outcome.score * 100).toInt()}%")
    is SubscriptionRadarEngine.Outcome.Rejected -> when (outcome.reason) {
        SubscriptionRadarEngine.Reason.TOO_FEW -> say("subscriptions_verdict_too_few", "Too few charges: %1\$s", outcome.detail)
        SubscriptionRadarEngine.Reason.IRREGULAR_GAPS -> say("subscriptions_verdict_irregular", "Not on a regular rhythm: %1\$s", outcome.detail)
        SubscriptionRadarEngine.Reason.NOT_A_SUBSCRIPTION -> outcome.detail
        SubscriptionRadarEngine.Reason.STOPPED -> say("subscriptions_verdict_stopped", "Looks cancelled: %1\$s", outcome.detail)
        SubscriptionRadarEngine.Reason.PRICE_VARIES -> say("subscriptions_verdict_price", "The price varies: %1\$s", outcome.detail)
        SubscriptionRadarEngine.Reason.MIXED_WITH_OTHER_PURCHASES ->
            say("subscriptions_verdict_mixed", "Mixed with other purchases: %1\$s", outcome.detail)
    }
}

/** "Found 2 new · 1 updated · 1 removed", or "Nothing changed". */
internal fun scanMessage(counts: RescanCounts, say: Say = Say.English): String {
    val parts = buildList {
        if (counts.created > 0) add(say("subscriptions_scan_new", "Found %1\$s new", counts.created.toString()))
        if (counts.updated > 0) add(say("subscriptions_scan_updated", "%1\$s updated", counts.updated.toString()))
        if (counts.removed > 0) add(say("subscriptions_scan_removed", "%1\$s removed", counts.removed.toString()))
    }
    return if (parts.isEmpty()) say("subscriptions_scan_nothing", "Nothing changed") else say.join(parts)
}

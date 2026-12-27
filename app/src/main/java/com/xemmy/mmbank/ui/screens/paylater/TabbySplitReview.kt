package com.xemmy.mmbank.ui.screens.paylater

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.util.offMain
import com.xemmy.mmbank.domain.paylater.PayLaterProviders
import androidx.compose.runtime.LaunchedEffect
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.model.PayLaterCadence
import com.xemmy.mmbank.domain.model.PayLaterPlan
import com.xemmy.mmbank.domain.paylater.PayLaterSchedule
import com.xemmy.mmbank.domain.paylater.TabbySplitDetector
import com.xemmy.mmbank.domain.paylater.TabbySplitPlan
import com.xemmy.mmbank.ui.designsystem.MMAlertDialog
import com.xemmy.mmbank.ui.designsystem.MMCheckRow
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.MMRadioRow
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.recoverAndRetry
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.forEachThenFail
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * The "Tabby split found -> Review" prompt on Activity. Finds Tabby checkouts with no plan yet
 * ([TabbySplitDetector], today's and earlier ones) and, once the user confirms, saves the plan and
 * links / tidies the rows ([TabbySplitPlan]). Nothing happens without that confirmation.
 */
class TabbySplitReviewViewModel(private val container: AppContainer) : ViewModel() {

    private val dismissed = MutableStateFlow(container.shownPreferences.dismissedPayLaterSplitIds)

    val candidates: StateFlow<List<TabbySplitDetector.Candidate>> = combine(
        container.transactionRepository.observeTransactions(),
        container.payLaterRepository.observePlans(),
        container.payLaterRepository.observeInstallments(),
        dismissed,
    ) { transactions, plans, installments, dismissedIds ->
        TabbySplitDetector.find(transactions, plans, installments, dismissedIds)
    }
        .flowOn(Dispatchers.Default)
        .recoverAndRetry("TabbySplitReviewViewModel.candidates", container) { emptyList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val accountNames: StateFlow<Map<Long, String>> = container.accountRepository.observeActive()
        .map { accounts -> accounts.associate { it.id to it.name } }
        .recoverAndRetry("TabbySplitReviewViewModel.accountNames", container) { emptyMap() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Existing plans, for the "Paid from" default (the card the last Tabby plan was paid from). */
    val plans: StateFlow<List<PayLaterPlan>> = container.payLaterRepository.observePlans()
        .recoverAndRetry("TabbySplitReviewViewModel.plans", container) { emptyList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun create(
        candidate: TabbySplitDetector.Candidate,
        count: Int,
        mode: TabbySplitPlan.Mode,
        markMissingPaid: Boolean,
        paidFromAccountId: Long?,
    ) {
        container.userAction("TabbySplitReviewViewModel.create") {
            container.payLaterRepository.createFromSplitReview(
                TabbySplitPlan.build(candidate, count, mode, markMissingPaid, paidFromAccountId),
            )
        }
    }

    /** Every split found, each with its detected count (charges are already shared out between them). */
    fun createAll(candidates: List<TabbySplitDetector.Candidate>, mode: TabbySplitPlan.Mode) {
        container.userAction("TabbySplitReviewViewModel.createAll") {
            candidates.forEachThenFail { candidate ->
                // Re-read each time: the plan just created is the best guess for the next one's card.
                val existing = container.payLaterRepository.observePlans().first()
                container.payLaterRepository.createFromSplitReview(
                    TabbySplitPlan.build(
                        candidate, candidate.count, mode, markMissingPaid = true,
                        paidFromAccountId = TabbySplitPlan.defaultPaidFrom(candidate, existing),
                    ),
                )
            }
        }
    }

    /** The review of one purchase, even one once said to be no split; null when there is nothing to review. */
    suspend fun candidateFor(purchaseId: Long): TabbySplitDetector.Candidate? {
        val transactions = container.transactionRepository.observeTransactions().first()
        val plans = container.payLaterRepository.observePlans().first()
        val installments = container.payLaterRepository.observeInstallments().first()
        return offMain {
            TabbySplitDetector.find(transactions, plans, installments, dismissedIds = emptySet())
                .firstOrNull { it.purchase.id == purchaseId }
        }
    }

    /** "Not a split": never offer this purchase again. */
    fun dismiss(candidate: TabbySplitDetector.Candidate) {
        val next = container.shownPreferences.dismissedPayLaterSplitIds + candidate.purchase.id
        container.shownPreferences.dismissedPayLaterSplitIds = next
        dismissed.value = next
        if (TabbySplitPlan.countsIfNotASplit(candidate)) {
            container.userAction("TabbySplitReviewViewModel.dismiss") {
                container.transactionRepository.bulkSetExcludeFromStats(listOf(candidate.purchase.id), false)
            }
        }
    }
}

private val PRESET_COUNTS = listOf(2, 3, 4, 6, 12)

/**
 * "Split with Tabby" on a Tabby purchase: the review that counts each payment and finds the ones
 * already there. [nothingToReview] stands in when a plan covers the purchase already.
 */
@Composable
fun TabbyPurchaseSplit(
    purchaseId: Long,
    onDone: () -> Unit,
    onLater: () -> Unit,
    nothingToReview: @Composable () -> Unit,
    viewModel: TabbySplitReviewViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val accountNames by viewModel.accountNames.collectAsStateWithLifecycle()
    val plans by viewModel.plans.collectAsStateWithLifecycle()
    var read by remember(purchaseId) { mutableStateOf(false) }
    var candidate by remember(purchaseId) { mutableStateOf<TabbySplitDetector.Candidate?>(null) }
    LaunchedEffect(purchaseId) {
        candidate = viewModel.candidateFor(purchaseId)
        read = true
    }
    if (!read) return
    val found = candidate
    if (found == null) {
        nothingToReview()
        return
    }
    TabbySplitReviewDialog(
        candidate = found,
        accountNames = accountNames,
        plans = plans,
        onCreate = { count, mode, markMissingPaid, paidFrom ->
            viewModel.create(found, count, mode, markMissingPaid, paidFrom)
            onDone()
        },
        onNotASplit = {
            viewModel.dismiss(found)
            onDone()
        },
        onDismiss = onLater,
    )
}

/** Activity's entry point; shown only while a split is waiting for review. */
@Composable
fun TabbySplitBanner(candidates: List<TabbySplitDetector.Candidate>, onClick: () -> Unit) {
    val hidden = LocalHideBalances.current
    if (candidates.isEmpty()) return
    val single = candidates.singleOrNull()
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Spacer(Modifier.width(10.dp))
            Text(
                if (single != null) {
                    joinText(
                        listOf(
                            if (single.replacesPlanId == null) {
                                stringResource(R.string.tabby_split_found_one, single.provider)
                            } else {
                                stringResource(R.string.tabby_split_counted_twice, single.provider)
                            },
                            single.merchant,
                            moneyLabel(single.purchase.amount, single.purchase.currencyCode, hidden),
                        ),
                    )
                } else {
                    stringResource(R.string.tabby_split_found_many, candidates.size.toString())
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Text(stringResource(R.string.capture_duplicates_review_review), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onTertiaryContainer)
        }
    }
}

/** Picks between "each payment when paid" (the default) and "full price today". */
@Composable
private fun ModeChoice(
    mode: TabbySplitPlan.Mode,
    onMode: (TabbySplitPlan.Mode) -> Unit,
    perPaymentHint: String,
    fullPriceHint: String,
) {
    Text(stringResource(R.string.tabby_split_review_count_it_as), style = MaterialTheme.typography.labelLarge)
    listOf(
        Triple(TabbySplitPlan.Mode.PER_PAYMENT, stringResource(R.string.tabby_split_mode_each), perPaymentHint),
        Triple(TabbySplitPlan.Mode.FULL_PRICE, stringResource(R.string.tabby_split_mode_full), fullPriceHint),
    ).forEach { (option, title, hint) ->
        MMRadioRow(title, selected = mode == option, onClick = { onMode(option) }, supporting = hint)
    }
}

/** Every split found; tap one to review it, or create them all with one choice. */
@Composable
fun TabbySplitListDialog(
    candidates: List<TabbySplitDetector.Candidate>,
    onOpen: (TabbySplitDetector.Candidate) -> Unit,
    onCreateAll: (TabbySplitPlan.Mode) -> Unit,
    onDismiss: () -> Unit,
) {
    val hidden = LocalHideBalances.current
    val dates = rememberDateText()
    var mode by rememberSaveable { mutableStateOf(TabbySplitPlan.Mode.PER_PAYMENT) }
    MMAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tabby_split_review_tabby_splits_found)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(R.string.tabby_split_list_about),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                candidates.forEach { candidate ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(candidate) }
                            .padding(vertical = 6.dp),
                    ) {
                        Text(
                            joinText(
                                listOf(candidate.merchant, moneyLabel(candidate.purchase.amount, candidate.purchase.currencyCode, hidden)),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            joinText(
                                listOf(
                                    dates.date(candidate.purchase.timestampMillis),
                                    stringResource(R.string.tabby_split_payments_found, candidate.match.foundCount.toString(), candidate.count.toString()),
                                ),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    HorizontalDivider()
                }
                ModeChoice(
                    mode = mode,
                    onMode = { mode = it },
                    perPaymentHint = stringResource(R.string.tabby_split_list_each_hint),
                    fullPriceHint = stringResource(R.string.tabby_split_list_full_hint),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onCreateAll(mode) }) { Text(stringResource(R.string.tabby_split_review_create_all)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.subscription_manual_ui_close)) } },
    )
}

/** One split: the count, the payments found, how to count it; Create plan / Not a split / Later. */
@Composable
fun TabbySplitReviewDialog(
    candidate: TabbySplitDetector.Candidate,
    accountNames: Map<Long, String>,
    plans: List<PayLaterPlan>,
    onCreate: (count: Int, mode: TabbySplitPlan.Mode, markMissingPaid: Boolean, paidFromAccountId: Long?) -> Unit,
    onNotASplit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val hidden = LocalHideBalances.current
    val dates = rememberDateText()
    val zone = ZoneId.systemDefault()
    val now = System.currentTimeMillis()
    val purchase = candidate.purchase
    val currency = purchase.currencyCode
    var count by rememberSaveable(candidate.purchase.id) { mutableStateOf(candidate.count) }
    var mode by rememberSaveable(candidate.purchase.id) { mutableStateOf(TabbySplitPlan.Mode.PER_PAYMENT) }
    var markMissingPaid by rememberSaveable(candidate.purchase.id) { mutableStateOf(true) }
    // The card that paid. Tabby's own messages never name it, so payments with no card SMS use this.
    var paidFrom by rememberSaveable(candidate.purchase.id) { mutableStateOf(TabbySplitPlan.defaultPaidFrom(candidate, plans)) }
    var pickerOpen by remember { mutableStateOf(false) }

    val match = remember(candidate, count) { TabbySplitDetector.matchFor(candidate, count, zone) }
    val firstDay = Instant.ofEpochMilli(purchase.timestampMillis).atZone(zone).toLocalDate()
    val schedule = remember(candidate, count) {
        PayLaterSchedule.generate(purchase.amount, purchase.currencyCode, count, firstDay, PayLaterCadence.MONTHLY, zone)
    }
    val each = schedule.first().amount
    val missingPast = schedule.indices.count { i -> match.payments.getOrNull(i) == null && TabbySplitPlan.isOverdue(schedule[i], now) }
    val counts = (PRESET_COUNTS + candidate.count).distinct().sorted()

    MMAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tabby_split_review_split, candidate.provider, candidate.merchant)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(
                        R.string.tabby_split_purchase_line,
                        moneyLabel(purchase.amount, currency, hidden),
                        dates.date(purchase.timestampMillis),
                        firstDay.dayOfMonth.toString(),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (candidate.replacesPlanId != null) {
                    Text(
                        stringResource(R.string.tabby_split_replaces),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Text(stringResource(R.string.tabby_split_review_payments), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    counts.forEach { n ->
                        MMFilterChip(label = "$n", selected = count == n, onClick = { count = n })
                    }
                }
                schedule.forEachIndexed { i, inst ->
                    val payment = match.payments.getOrNull(i)
                    val status = when {
                        payment != null -> listOfNotNull(
                            stringResource(R.string.tabby_split_paid_on, dates.short(payment.timestampMillis)),
                            // Only Tabby's receipt for it: the money came from the Tabby balance.
                            if (payment.accountId == null && PayLaterProviders.isReceipt(payment.rawMessage, payment.sender)) {
                                stringResource(R.string.tabby_balance)
                            } else {
                                (payment.accountId ?: paidFrom)?.let { accountNames[it] }
                            },
                        )
                        TabbySplitPlan.isOverdue(inst, now) -> listOf(stringResource(R.string.tabby_split_no_payment_found))
                        else -> listOf(stringResource(R.string.tabby_split_upcoming))
                    }
                    Text(
                        "${i + 1}. " + joinText(
                            listOf(dates.short(inst.dueDateMillis), moneyLabel(payment?.amount ?: inst.amount, currency, hidden)) + status,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (missingPast > 0) {
                    MMCheckRow(
                        stringResource(R.string.tabby_split_review_mark_payments_not_found_as),
                        checked = markMissingPaid,
                        onCheckedChange = { markMissingPaid = it },
                    )
                }
                Text(stringResource(R.string.tabby_split_review_paid_from), style = MaterialTheme.typography.labelLarge)
                Box {
                    TextButton(onClick = { pickerOpen = true }) {
                        Text(paidFrom?.let { accountNames[it] } ?: stringResource(R.string.tabby_split_pick_card))
                    }
                    DropdownMenu(expanded = pickerOpen, onDismissRequest = { pickerOpen = false }) {
                        accountNames.forEach { (id, name) ->
                            DropdownMenuItem(text = { Text(name) }, onClick = { paidFrom = id; pickerOpen = false })
                        }
                    }
                }
                // A payment with no card of its own, and no card picked, would show up as "money in no account".
                val unfiled = match.payments.any {
                    it != null && it.accountId == null && !PayLaterProviders.isReceipt(it.rawMessage, it.sender)
                }
                if (paidFrom == null && unfiled) {
                    Text(
                        stringResource(R.string.tabby_split_pick_card_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Text(
                        stringResource(R.string.tabby_split_paid_from_about),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ModeChoice(
                    mode = mode,
                    onMode = { mode = it },
                    perPaymentHint = stringResource(
                        R.string.tabby_split_each_hint, moneyLabel(each, currency, hidden), moneyLabel(purchase.amount, currency, hidden),
                    ),
                    fullPriceHint = stringResource(
                        R.string.tabby_split_full_hint, moneyLabel(purchase.amount, currency, hidden), dates.short(purchase.timestampMillis),
                    ),
                )
                val notes = buildList {
                    val receipts = match.duplicateReceipts.size
                    if (receipts > 0) add(pluralStringResource(R.plurals.tabby_split_note_receipts, receipts, receipts.toString()))
                    val legacy = match.legacyReceiptPayments.size
                    if (legacy > 0) add(pluralStringResource(R.plurals.tabby_split_note_legacy, legacy, legacy.toString()))
                    if (mode == TabbySplitPlan.Mode.PER_PAYMENT && match.payments.drop(1).any { it != null }) {
                        add(stringResource(R.string.tabby_split_note_past_months))
                    }
                }
                notes.forEach {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(count, mode, markMissingPaid, paidFrom) }) { Text(stringResource(R.string.tabby_split_review_create_plan)) } },
        dismissButton = {
            // Two buttons, not a row of two: the pop-up wraps what doesn't fit.
            TextButton(onClick = onNotASplit) {
                Text(
                    stringResource(
                        if (candidate.replacesPlanId == null) R.string.tabby_split_review_not_a_split else R.string.tabby_split_review_keep_old,
                    ),
                )
            }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.tabby_split_review_later)) }
        },
    )
}

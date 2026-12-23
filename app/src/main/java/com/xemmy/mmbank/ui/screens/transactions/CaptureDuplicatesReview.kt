package com.xemmy.mmbank.ui.screens.transactions

import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.messageText
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.ledger.CaptureDuplicateFinder
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.recoverAndRetry
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Activity's "payments recorded twice" review (0.144.0): one payment that reached the app
 * through two delivery channels and was saved as two rows. The user confirms each merge, and
 * "Not a duplicate" is remembered ([com.xemmy.mmbank.data.prefs.AppPreferences.dismissedCaptureDuplicateKeys]).
 */
class CaptureDuplicatesViewModel(private val container: AppContainer) : ViewModel() {

    private val dismissed = MutableStateFlow(container.preferences.dismissedCaptureDuplicateKeys)

    val matches: StateFlow<List<CaptureDuplicateFinder.Match>> = combine(
        container.transactionRepository.observeTransactions(),
        dismissed,
    ) { transactions, dismissedKeys -> CaptureDuplicateFinder.find(transactions, dismissedKeys) }
        .flowOn(Dispatchers.Default)
        .recoverAndRetry("CaptureDuplicatesViewModel.matches", container) { emptyList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun merge(match: CaptureDuplicateFinder.Match) {
        viewModelScope.launch {
            runCatching { container.transactionRepository.mergeCaptureDuplicate(match.keep.id, match.remove.id) }
                .onFailure { container.recordError("CaptureDuplicatesViewModel.merge", it) }
        }
    }

    /** Only the pairs capture itself would now merge; "possible" ones are confirmed one at a time. */
    fun mergeAll(matches: List<CaptureDuplicateFinder.Match>) {
        viewModelScope.launch {
            matches.filter { it.tier == CaptureDuplicateFinder.Tier.DUPLICATE }.forEach { match ->
                runCatching { container.transactionRepository.mergeCaptureDuplicate(match.keep.id, match.remove.id) }
                    .onFailure { container.recordError("CaptureDuplicatesViewModel.mergeAll", it) }
            }
        }
    }

    fun dismiss(match: CaptureDuplicateFinder.Match) {
        val next = container.preferences.dismissedCaptureDuplicateKeys + match.key
        container.preferences.dismissedCaptureDuplicateKeys = next
        dismissed.value = next
    }
}

/** Shown in Activity only while at least one payment is recorded twice. */
@Composable
fun CaptureDuplicatesBanner(count: Int, onClick: () -> Unit) {
    if (count <= 0) return
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Spacer(Modifier.width(10.dp))
            Text(
                pluralStringResource(R.plurals.payments_recorded_twice, count, count),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.capture_duplicates_review_review), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}

@Composable
fun CaptureDuplicatesDialog(
    matches: List<CaptureDuplicateFinder.Match>,
    bankName: (String?) -> String?,
    onMerge: (CaptureDuplicateFinder.Match) -> Unit,
    onMergeAll: (List<CaptureDuplicateFinder.Match>) -> Unit,
    onNotADuplicate: (CaptureDuplicateFinder.Match) -> Unit,
    onDismiss: () -> Unit,
) {
    val sure = matches.count { it.tier == CaptureDuplicateFinder.Tier.DUPLICATE }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.capture_duplicates_review_recorded_twice)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(R.string.activity_one_payment_reached_the_app_through_two),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                matches.forEach { match ->
                    MatchRow(match, bankName, onMerge = { onMerge(match) }, onNot = { onNotADuplicate(match) })
                    HorizontalDivider()
                }
            }
        },
        confirmButton = {
            if (sure > 1) TextButton(onClick = { onMergeAll(matches) }) { Text(stringResource(R.string.capture_duplicates_review_merge_sure_ones, sure)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.subscription_manual_ui_close)) } },
    )
}

@Composable
private fun MatchRow(
    match: CaptureDuplicateFinder.Match,
    bankName: (String?) -> String?,
    onMerge: () -> Unit,
    onNot: () -> Unit,
) {
    val hidden = LocalHideBalances.current
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(
            joinText(
                listOfNotNull(
                    moneyLabel(match.keep.amount, match.keep.currencyCode, hidden),
                    stringResource(R.string.activity_possible).takeIf { match.tier == CaptureDuplicateFinder.Tier.POSSIBLE },
                ),
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        CopyLine(stringResource(R.string.activity_keeps), match.keep, bankName)
        CopyLine(stringResource(R.string.activity_removes), match.remove, bankName)
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onNot) { Text(stringResource(R.string.capture_duplicates_review_not_a_duplicate)) }
            TextButton(onClick = onMerge) { Text(stringResource(R.string.bills_merge)) }
        }
    }
}

@Composable
private fun CopyLine(label: String, t: Transaction, bankName: (String?) -> String?) {
    Text(
        "$label: " + joinText(
            listOf(
                if (t.source == TransactionSource.MANUAL) {
                    stringResource(R.string.capture_duplicates_typed_by_you)
                } else {
                    bankName(t.sender) ?: stringResource(R.string.unknown_name)
                },
                rememberDateText().shortDateTime(t.timestampMillis),
            ),
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    t.rawMessage?.takeIf { it.isNotBlank() }?.let { raw ->
        Text(
            messageText(raw.replace('\n', ' '), LocalHideBalances.current),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

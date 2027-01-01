package com.xemmy.mmbank.ui.screens.statement

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.SavedStateHandle
import com.xemmy.mmbank.R
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.ledger.StatementCsvParser
import com.xemmy.mmbank.domain.ledger.StatementReconciler
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.screens.accounts.signedMoney
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.kept
import com.xemmy.mmbank.ui.util.offMain
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class StatementUiState(
    val accounts: List<Account> = emptyList(),
    val accountId: Long? = null,
    val text: String = "",
    val result: StatementReconciler.Result? = null,
    val skipped: List<String> = emptyList(),
    val parsedLines: Int = 0,
    val message: String? = null,
)

class StatementReconcileViewModel(savedState: SavedStateHandle, private val container: AppContainer) : ViewModel() {

    private data class Inputs(val accountId: Long?, val text: String, val outcome: Outcome?)
    private data class Outcome(
        val result: StatementReconciler.Result?,
        val skipped: List<String>,
        val parsed: Int,
        val message: String?,
    )

    private val accountId = savedState.kept<Long?>("account", null)
    private val text = savedState.kept("text", "")
    private val outcome = MutableStateFlow<Outcome?>(null)

    val uiState: StateFlow<StatementUiState> = combine(
        container.accountRepository.observeActive(),
        accountId,
        text,
        outcome,
    ) { accounts, selected, pasted, out ->
        StatementUiState(
            accounts = accounts,
            accountId = selected ?: accounts.firstOrNull()?.id,
            text = pasted,
            result = out?.result,
            skipped = out?.skipped.orEmpty(),
            parsedLines = out?.parsed ?: 0,
            message = out?.message,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatementUiState())

    fun selectAccount(id: Long) {
        accountId.value = id
        outcome.value = null
    }

    fun setText(value: String) {
        text.value = value
        outcome.value = null
    }

    fun compare() {
        val selected = uiState.value.accountId ?: run {
            outcome.value = Outcome(null, emptyList(), 0, container.say("statement_add_account", "Add an account first."))
            return
        }
        viewModelScope.launch {
            runCatching {
                val pasted = text.value
                val parsed = offMain { StatementCsvParser.parse(pasted) }
                if (parsed.lines.isEmpty()) {
                    outcome.value = Outcome(
                        null, parsed.skipped, 0,
                        container.say("statement_no_lines", "No statement lines could be read. Paste the CSV rows, including the date and amount columns."),
                    )
                    return@runCatching
                }
                val ledger = container.transactionRepository.observeTransactions().first()
                val result = offMain {
                    StatementReconciler.reconcile(parsed.lines, ledger.filter { it.accountId == selected }, zone = ZoneId.systemDefault())
                }
                outcome.value = Outcome(result, parsed.skipped, parsed.lines.size, null)
            }.onFailure {
                container.recordError("StatementReconcileViewModel.compare", it)
                outcome.value = Outcome(null, emptyList(), 0, container.say("statement_failed", "Couldn't compare these rows. Check what you pasted and try again."))
            }
        }
    }
}

@Composable
fun StatementReconcileScreen(
    onBack: () -> Unit,
    viewModel: StatementReconcileViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currency = state.accounts.firstOrNull { it.id == state.accountId }?.currencyCode.orEmpty()

    val hidden = LocalHideBalances.current
    val say = rememberSay()
    val focus = LocalFocusManager.current
    val list = rememberLazyListState()
    // The answer opens under the button, which on a small phone is the end of the screen.
    val answered = state.result != null || state.message != null
    LaunchedEffect(answered) {
        if (answered) list.animateScrollToItem(GO_ITEM)
    }

    MMScaffold(title = stringResource(R.string.integrity_compare_with_a_bank_statement), onBack = onBack) { padding ->
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = MMSpacing.gutter, end = MMSpacing.gutter, top = MMSpacing.sm, bottom = MMSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(MMSpacing.sm),
        ) {
            item(key = "intro") {
                Text(
                    stringResource(R.string.statement_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item(key = "accounts") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.accounts.forEach { account ->
                        MMFilterChip(
                            label = account.name,
                            selected = account.id == state.accountId,
                            onClick = { viewModel.selectAccount(account.id) },
                        )
                    }
                }
            }
            item(key = "input") {
                OutlinedTextField(
                    value = state.text,
                    onValueChange = viewModel::setText,
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 5,
                    maxLines = 10,
                    label = { Text(stringResource(R.string.statement_reconcile_statement_csv)) },
                    placeholder = { Text("Date,Description,Amount\n2026-11-01,NOON,-120.50") },
                )
            }
            item(key = "go") {
                Button(onClick = { focus.clearFocus(); viewModel.compare() }, enabled = state.text.isNotBlank() && state.accountId != null) {
                    Text(stringResource(R.string.statement_reconcile_compare))
                }
            }
            state.message?.let { msg ->
                item(key = "message") { Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
            state.result?.let { result ->
                item(key = "summary") {
                    Text(
                        statementSummary(result.matched.size, result.missing.size, result.extra.size, say),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                if (state.skipped.isNotEmpty()) {
                    item(key = "skipped") {
                        Text(
                            pluralStringResource(R.plurals.statement_lines_skipped, state.skipped.size, state.skipped.size.toString()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (result.missing.isNotEmpty()) {
                    item(key = "missing_h") { SectionHeader(stringResource(R.string.statement_missing_title)) }
                    result.missing.forEachIndexed { i, line ->
                        item(key = "missing_$i") {
                            LineRow(
                                joinText(listOf(rememberDateText().date(line.date), line.description.ifBlank { stringResource(R.string.no_description) })),
                                signedMoney(line.amount, hidden) { moneyLabel(it, currency, hidden) },
                            )
                        }
                    }
                }
                if (result.extra.isNotEmpty()) {
                    item(key = "extra_h") { SectionHeader(stringResource(R.string.statement_extra_title)) }
                    result.extra.forEachIndexed { i, tx ->
                        item(key = "extra_$i") {
                            LineRow(
                                joinText(
                                    listOf(
                                        rememberDateText().date(tx.timestampMillis),
                                        tx.merchant?.takeIf { it.isNotBlank() } ?: stringResource(R.string.no_merchant),
                                    ),
                                ),
                                signedMoney(StatementReconciler.signedAmount(tx), hidden) { moneyLabel(it, tx.currencyCode, hidden) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Where the Compare button is in the list: after the introduction, the accounts and the box. */
private const val GO_ITEM = 3

/** What the comparison found, in one line. */
internal fun statementSummary(matched: Int, missing: Int, extra: Int, say: Say = Say.English): String =
    if (missing == 0 && extra == 0) {
        say("statement_all_match", "Everything matches. Statement lines in MMbank: %1\$s", matched.toString())
    } else {
        say(
            "statement_summary", "Matched: %1\$s · Only on the statement: %2\$s · Only in MMbank: %3\$s",
            matched.toString(), missing.toString(), extra.toString(),
        )
    }

@Composable
private fun SectionHeader(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun LineRow(left: String, right: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(left, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Text(right, style = MaterialTheme.typography.bodyMedium)
    }
}

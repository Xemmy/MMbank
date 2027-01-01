package com.xemmy.mmbank.ui.screens.search

import androidx.compose.foundation.layout.Box
import androidx.lifecycle.SavedStateHandle
import com.xemmy.mmbank.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.ParsingRule
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.SearchField
import com.xemmy.mmbank.ui.screens.transactions.TransactionDetailHost
import com.xemmy.mmbank.ui.util.kept
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers

data class SearchUiState(
    /** What [results] answer: the field can already be a letter ahead. */
    val query: String = "",
    val results: List<SearchResult> = emptyList(),
    /** Offered before anything is typed. */
    val recent: List<SearchResult> = emptyList(),
    val often: List<SearchDestination> = emptyList(),
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel(savedState: SavedStateHandle, container: AppContainer) : ViewModel() {

    val query = savedState.kept("query", "")

    private data class Data(
        val transactions: List<Transaction>,
        val accounts: List<Account>,
        val rules: List<ParsingRule>,
        val hidden: Boolean,
        val recent: List<SearchResult>,
    )

    private val data = combine(
        container.transactionRepository.observeTransactions(),
        container.accountRepository.observeActive(),
        container.parsingRuleRepository.observeAll(),
        container.hideBalances,
    ) { transactions, accounts, rules, hidden ->
        Data(transactions, accounts, rules, hidden, GlobalSearch.recent(transactions, hideAmounts = hidden, say = container.say))
    }

    val uiState: StateFlow<SearchUiState> = combine(query.debounce(150), data) { q, d ->
        SearchUiState(
            query = q,
            results = GlobalSearch.search(
                q, d.transactions, d.accounts, d.rules, SearchDestinations.all(container.say),
                hideAmounts = d.hidden, say = container.say,
            ),
            recent = d.recent,
            often = SearchDestinations.often(container.say),
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())
}

@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpen: (SearchTarget) -> Unit,
    onOpenEditor: (Long) -> Unit = {},
    onOpenMerchant: (String) -> Unit = {},
    onSplitWithPayLater: (Long) -> Unit = {},
    viewModel: SearchViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    // A payment result opens the shared detail sheet right here (fix its category without leaving search).
    var openTransactionId by rememberSaveable { mutableStateOf<Long?>(null) }
    openTransactionId?.let { id ->
        TransactionDetailHost(
            transactionId = id,
            onClose = { openTransactionId = null },
            onOpenEditor = onOpenEditor,
            onOpenMerchant = onOpenMerchant,
            onSplitWithPayLater = onSplitWithPayLater,
        )
    }

    // What "Where did it go?" did on a result's sheet, with Undo.
    val payments: com.xemmy.mmbank.ui.screens.transactions.TransactionsViewModel = viewModel(factory = AppViewModelProvider.Factory)
    val moveSnackbar = com.xemmy.mmbank.ui.util.rememberUndoSnackbar(payments.moveEvents)
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
            }
            SearchField(
                value = query,
                onValueChange = { viewModel.query.value = it },
                modifier = Modifier.weight(1f).focusRequester(focus),
                placeholder = stringResource(R.string.search_hint),
            )
        }

        val open: (SearchTarget) -> Unit = { target ->
            if (target is SearchTarget.Payment) openTransactionId = target.transactionId else onOpen(target)
        }
        val say = rememberSay()
        val typed = query.trim()
        if (typed.length < GlobalSearch.MIN_QUERY_CHARS) {
            SearchStart(state, open)
        } else if (state.results.isEmpty()) {
            // Nothing is said until this query was searched, or the message flashes at every letter.
            if (state.query.trim() == typed) {
                Text(
                    stringResource(R.string.search_nothing, typed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 24.dp),
                )
            }
        } else {
            val listState = rememberLazyListState()
            LaunchedEffect(state.query) { listState.scrollToItem(0) }
            LazyColumn(state = listState, modifier = Modifier.padding(top = 8.dp)) {
                state.results.groupBy { it.kind }.forEach { (kind, rows) ->
                    item(key = kind.name) { SearchHeading(kind.label(say)) }
                    itemsIndexed(rows, key = { index, _ -> "${kind.name}$index" }) { _, row ->
                        SearchRow(row.title, row.subtitle, onClick = { open(row.target) })
                    }
                }
            }
        }
    }
    androidx.compose.material3.SnackbarHost(moveSnackbar, Modifier.align(Alignment.BottomCenter))
    }
}

/** Before anything is typed: what the search can find, the newest payments, and places worth knowing. */
@Composable
private fun SearchStart(state: SearchUiState, onOpen: (SearchTarget) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
        item(key = "about") {
            Text(
                stringResource(R.string.search_start_about),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            )
        }
        if (state.recent.isNotEmpty()) {
            item(key = "recent") { SearchHeading(stringResource(R.string.search_recent)) }
            itemsIndexed(state.recent, key = { index, _ -> "recent$index" }) { _, row ->
                SearchRow(row.title, row.subtitle, onClick = { onOpen(row.target) })
            }
        }
        if (state.often.isNotEmpty()) {
            item(key = "often") { SearchHeading(stringResource(R.string.search_often)) }
            itemsIndexed(state.often, key = { _, place -> place.route }) { _, place ->
                SearchRow(place.title, "", onClick = { onOpen(SearchTarget.Route(place.route)) })
            }
        }
    }
}

@Composable
private fun SearchHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
private fun SearchRow(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (subtitle.isNotBlank()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

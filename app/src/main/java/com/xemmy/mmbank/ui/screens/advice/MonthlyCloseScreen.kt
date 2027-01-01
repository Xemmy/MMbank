package com.xemmy.mmbank.ui.screens.advice

import androidx.lifecycle.SavedStateHandle
import com.xemmy.mmbank.ui.util.kept
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.adviceWording
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.advice.AdviceAction
import com.xemmy.mmbank.domain.advice.DataHealthText
import com.xemmy.mmbank.domain.advice.MonthlyClose
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.MMTextAction
import com.xemmy.mmbank.ui.designsystem.MMTone
import com.xemmy.mmbank.ui.motion.LocalCelebration
import com.xemmy.mmbank.ui.navigation.Routes
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.recoverAndRetry
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn

data class MonthlyCloseUiState(
    val loaded: Boolean = false,
    val month: YearMonth = YearMonth.now().minusMonths(1),
    val steps: List<MonthlyClose.Step> = emptyList(),
    val closed: Boolean = false,
)

/** The month-close checklist for last month; recomputed whenever the ledger, bills, subscriptions or mutes change. */
@OptIn(ExperimentalCoroutinesApi::class)
class MonthlyCloseViewModel(savedState: SavedStateHandle, private val container: AppContainer) : ViewModel() {

    /** The month this visit is about; fixed when the screen opens so it can't move under the user. */
    private val month: YearMonth = YearMonth.from(LocalDate.now()).minusMonths(1)

    /** The month whose report was opened from the checklist during this visit: it counts as read. */
    private val reportSeen = savedState.kept<YearMonth?>("report_seen", null)

    private val closedEvents = Channel<Unit>(Channel.BUFFERED)

    /** Fires once when the user closes the month here (for the celebration). */
    val closedNow: Flow<Unit> = closedEvents.receiveAsFlow()

    private val inputsChanged = combine(
        container.transactionRepository.observeLedgerEntries(),
        container.billRepository.observeAll(),
        container.subscriptionRepository.observeActive(),
        container.integrityMuted,
    ) { _, _, _, _ -> Unit }

    val uiState: StateFlow<MonthlyCloseUiState> = combine(inputsChanged, reportSeen, container.closedMonths) { _, seen, closed ->
        (seen == month) to closed
    }
        .mapLatest { (seen, closed) ->
            val inputs = container.buildMonthlyCloseInputs(month, seen)
            MonthlyCloseUiState(
                loaded = true,
                month = month,
                steps = MonthlyClose.steps(inputs),
                closed = MonthlyClose.key(month) in closed,
            )
        }
        .flowOn(Dispatchers.Default)
        .recoverAndRetry("MonthlyCloseViewModel", container) { MonthlyCloseUiState(loaded = true, month = month) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MonthlyCloseUiState(month = month))

    fun onReportOpened() {
        reportSeen.value = month
    }

    fun close() {
        val state = uiState.value
        if (state.closed || !MonthlyClose.canClose(state.steps)) return
        container.closeMonth(month)
        closedEvents.trySend(Unit)
    }
}

/** Four steps to a month you can trust: review, check balances, confirm recurring payments, read the report. */
@Composable
fun MonthlyCloseScreen(
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    viewModel: MonthlyCloseViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = MMTheme.colors
    val celebration = LocalCelebration.current
    LaunchedEffect(viewModel) { viewModel.closedNow.collect { celebration.celebrate() } }
    val wording = androidx.compose.ui.platform.LocalContext.current.adviceWording { "" }
    val monthName = rememberDateText().month(state.month)
    MMScaffold(title = stringResource(R.string.monthly_close_title, monthName), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(MMSpacing.gutter),
            verticalArrangement = Arrangement.spacedBy(MMSpacing.cardGap),
        ) {
            if (!state.loaded) {
                item(key = "loading") {
                    Text(stringResource(R.string.monthly_close_checking_the_month), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                }
                return@LazyColumn
            }
            item(key = "intro") {
                Text(
                    if (state.closed) stringResource(R.string.monthly_close_is_closed, monthName)
                    else stringResource(R.string.monthly_close_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            }
            items(state.steps, key = { it.kind.name }) { step ->
                val line = DataHealthText.step(step, rememberSay())
                MMCard(tone = if (step.done) null else MMTone.WARNING) {
                    Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.xs)) {
                        Text(
                            (if (step.done) "✓ " else "• ") + line.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (step.done) colors.textPrimary else colors.warning,
                        )
                        Text(line.body, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    }
                    // The report of the month being closed, not of the one that has just begun.
                    val route = if (step.action == AdviceAction.MONTHLY_REPORT) Routes.monthlyReport(state.month) else AdviceRoutes.routeFor(step.action)
                    if (route != null && (!step.done || step.kind == MonthlyClose.StepKind.REPORT)) {
                        MMTextAction(wording.actionLabel(step.action), onClick = {
                            if (step.action == AdviceAction.MONTHLY_REPORT) viewModel.onReportOpened()
                            onOpen(route)
                        })
                    }
                }
            }
            item(key = "close") {
                Button(
                    onClick = viewModel::close,
                    enabled = !state.closed && MonthlyClose.canClose(state.steps),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(if (state.closed) R.string.monthly_close_closed else R.string.advice_act_close)) }
            }
        }
    }
}

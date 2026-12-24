package com.xemmy.mmbank.ui.screens.advice

import com.xemmy.mmbank.ui.screens.settings.title
import com.xemmy.mmbank.ui.screens.settings.SettingsEntry
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.adviceWording
import androidx.compose.ui.platform.LocalContext
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.advice.AdviceAction
import com.xemmy.mmbank.domain.advice.Confidence
import com.xemmy.mmbank.domain.advice.DataHealth
import com.xemmy.mmbank.domain.advice.DataHealthText
import com.xemmy.mmbank.domain.advice.HealthItem
import com.xemmy.mmbank.domain.advice.LearningAccuracy
import com.xemmy.mmbank.domain.advice.MonthlyClose
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.MMTextAction
import com.xemmy.mmbank.ui.designsystem.MMTone
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.eachDay
import com.xemmy.mmbank.ui.util.recoverAndRetry
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

data class DataHealthUiState(
    val loaded: Boolean = false,
    val report: DataHealth.Report? = null,
    /** Last month while it is not closed yet. */
    val monthToClose: YearMonth? = null,
)

/** The Data-health page: rebuilt whenever the ledger, accounts, bills, mutes or closed months change. */
@OptIn(ExperimentalCoroutinesApi::class)
class DataHealthViewModel(private val container: AppContainer) : ViewModel() {

    val uiState: StateFlow<DataHealthUiState> = combine(
        container.transactionRepository.observeLedgerEntries(),
        container.accountRepository.observeActive(),
        container.billRepository.observeAll(),
        container.integrityMuted,
        container.closedMonths.eachDay(container.today),
    ) { _, _, _, _, closed -> closed }
        .mapLatest { closed ->
            DataHealthUiState(
                loaded = true,
                report = container.buildDataHealth(),
                monthToClose = MonthlyClose.monthToClose(LocalDate.now(), closed),
            )
        }
        .flowOn(Dispatchers.Default)
        .recoverAndRetry("DataHealthViewModel", container) { DataHealthUiState(loaded = true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DataHealthUiState())
}

/** Every check that decides whether the numbers can be trusted, in one place, each with its fix. */
@Composable
fun DataHealthScreen(
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    viewModel: DataHealthViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = MMTheme.colors
    MMScaffold(title = SettingsEntry.DATA_HEALTH.title(rememberSay()), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(MMSpacing.gutter),
            verticalArrangement = Arrangement.spacedBy(MMSpacing.cardGap),
        ) {
            val report = state.report
            if (!state.loaded || report == null) {
                item(key = "loading") {
                    Text(stringResource(R.string.data_health_checking_your_data), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                }
                return@LazyColumn
            }
            item(key = "summary") {
                val tone = when (report.level) {
                    Confidence.HIGH -> MMTone.INFO
                    Confidence.MEDIUM -> MMTone.WARNING
                    Confidence.LOW -> MMTone.DANGER
                }
                MMCard(tone = tone) {
                    Text(DataHealthText.level(report.level, rememberSay()), style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                    Text(
                        if (report.problems == 0) {
                            stringResource(R.string.data_health_all_pass)
                        } else {
                            stringResource(R.string.data_health_need_a_look, report.problems.toString(), report.items.size.toString())
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                    )
                }
            }
            state.monthToClose?.let { month ->
                item(key = "close") {
                    MMCard(onClick = { AdviceRoutes.routeFor(AdviceAction.MONTHLY_CLOSE)?.let(onOpen) }) {
                        Text(stringResource(R.string.monthly_close_title, rememberDateText().month(month)), style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                        Text(
                            stringResource(R.string.data_health_close_about),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                        )
                    }
                }
            }
            items(report.items, key = { it.kind.name }) { item -> HealthRow(item, onOpen) }
            report.learning?.let { learning -> item(key = "learning") { LearningCard(learning) } }
        }
    }
}

@Composable
private fun HealthRow(item: HealthItem, onOpen: (String) -> Unit) {
    val colors = MMTheme.colors
    val line = DataHealthText.item(item, rememberSay())
    MMCard(tone = if (item.ok) null else MMTone.WARNING) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MMSpacing.xs)) {
                Text(
                    (if (item.ok) "✓ " else "• ") + line.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (item.ok) colors.textPrimary else colors.warning,
                )
                Text(line.body, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
        }
        val route = AdviceRoutes.routeFor(item.action)
        if (!item.ok && route != null) {
            MMTextAction(LocalContext.current.adviceWording { "" }.actionLabel(item.action), onClick = { onOpen(route) })
        }
    }
}

@Composable
internal fun LearningCard(learning: LearningAccuracy) {
    val colors = MMTheme.colors
    val pct = Math.round(learning.filedShare * 100.0)
    MMCard {
        Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
            Text(stringResource(R.string.data_health_how_well_mmbank_files_your), style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Text(
                stringResource(R.string.data_health_filed_share, "$pct%", learning.total.toString()),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
            // One line per way a payment got its category; ways that never happened are left out.
            val ways = listOf(
                R.string.data_health_filed_learned to learning.learned,
                R.string.data_health_filed_shop_list to learning.fromShopList,
                R.string.data_health_filed_other to learning.byApp - learning.learned - learning.fromShopList,
                R.string.data_health_filed_plans to learning.byPlan,
                R.string.data_health_filed_you to learning.byUser,
                R.string.data_health_unfiled to learning.unfiled,
            )
            ways.filter { (_, count) -> count > 0 }.forEach { (label, count) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MMSpacing.md)) {
                    Text(stringResource(label), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary, modifier = Modifier.weight(1f))
                    Text(count.toString(), style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                }
            }
        }
    }
}

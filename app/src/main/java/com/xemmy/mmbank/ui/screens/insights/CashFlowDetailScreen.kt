package com.xemmy.mmbank.ui.screens.insights

import com.xemmy.mmbank.domain.filter.ActivityDrillDown
import android.net.Uri
import com.xemmy.mmbank.ui.theme.MMSpacing
import androidx.compose.foundation.layout.padding
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.BarChart
import com.xemmy.mmbank.ui.designsystem.ListRow
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.Sparkline
import com.xemmy.mmbank.ui.designsystem.MoneySentenceText
import com.xemmy.mmbank.ui.designsystem.money
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.periodLabel
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource

/** Money in, money out and the net for the period, as bars or a running line. */
@Composable
fun CashFlowDetailScreen(
    onBack: () -> Unit,
    onOpenActivity: (String) -> Unit,
    viewModel: PeriodDetailViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val breakdown by viewModel.breakdown.collectAsStateWithLifecycle()
    val period by viewModel.period.collectAsStateWithLifecycle()
    val today by viewModel.today.collectAsStateWithLifecycle()
    val hidden by viewModel.hideBalances.collectAsStateWithLifecycle()
    var chart by rememberSaveable { mutableStateOf(DetailChart.BARS) }
    val currency = viewModel.baseCurrency

    MMScaffold(title = stringResource(R.string.insights_cash_flow), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { DetailPeriodBar(viewModel) }
            val b = breakdown
            if (b == null) {
                item { Text(stringResource(R.string.cash_flow_detail_loading), color = MMTheme.colors.textSecondary) }
                return@LazyColumn
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.insights_net_in, periodLabel(period, today, rememberSay())), style = MaterialTheme.typography.labelLarge, color = MMTheme.colors.textSecondary)
                    MoneySentenceText(
                        listOf(money(b.net, currency)),
                        hidden = hidden,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MMTheme.colors.textPrimary,
                    )
                }
            }
            item { ChartToggle(listOf(DetailChart.BARS, DetailChart.LINE), chart) { chart = it } }
            item {
                val unit = if (b.buckets.firstOrNull()?.window?.let { it.start == it.end } == true) stringResource(R.string.insights_unit_day) else stringResource(R.string.insights_unit_month)
                MMCard(Modifier.fillMaxWidth()) {
                    CompositionLocalProvider(LocalHideBalances provides hidden) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            when (chart) {
                                DetailChart.LINE -> Sparkline(
                                    values = b.buckets.runningNet(),
                                    title = stringResource(R.string.insights_net_cash_flow_so_far_in_the_period),
                                    valueLabel = { moneyLabel(it, currency, hidden) },
                                )
                                else -> {
                                    Text(stringResource(R.string.cash_flow_detail_money_in), style = MaterialTheme.typography.labelLarge, color = MMTheme.colors.textSecondary)
                                    BarChart(
                                        entries = b.buckets.toBars(rememberDateText(), today) { it.income },
                                        title = stringResource(R.string.insights_money_in_per, unit),
                                        valueLabel = { moneyLabel(it, currency, hidden) },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Text(stringResource(R.string.cash_flow_detail_money_out), style = MaterialTheme.typography.labelLarge, color = MMTheme.colors.textSecondary)
                                    BarChart(
                                        entries = b.buckets.toBars(rememberDateText(), today) { it.spend },
                                        title = stringResource(R.string.insights_money_out_per, unit),
                                        valueLabel = { moneyLabel(it, currency, hidden) },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = MMSpacing.xs)) {
                    ListRow(title = stringResource(R.string.cash_flow_detail_money_in), trailing = { MoneySentenceText(listOf(money(b.incomeTotal, currency)), hidden = hidden, color = MMTheme.colors.moneyIn) })
                    ListRow(title = stringResource(R.string.cash_flow_detail_money_out), trailing = { MoneySentenceText(listOf(money(b.spendTotal, currency)), hidden = hidden, color = MMTheme.colors.moneyOut) })
                }
            }
            if (b.income.isNotEmpty()) {
                item { Text(stringResource(R.string.cash_flow_detail_received_from), style = MaterialTheme.typography.titleSmall) }
                b.income.forEach { share ->
                    item(key = "in_" + share.category.id + share.category.name) {
                        CategoryRow(share, currency, hidden) {
                            onOpenActivity(
                                Uri.encode(ActivityDrillDown(categoryIds = share.categoryIds, from = b.window?.start, to = b.window?.end).encode()),
                            )
                        }
                    }
                }
            }
        }
    }
}

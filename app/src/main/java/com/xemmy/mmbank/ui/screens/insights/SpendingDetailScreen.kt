package com.xemmy.mmbank.ui.screens.insights

import com.xemmy.mmbank.R
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.domain.filter.ActivityDrillDown
import com.xemmy.mmbank.domain.report.CategoryShare
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.BarChart
import com.xemmy.mmbank.ui.designsystem.DonutChart
import com.xemmy.mmbank.ui.designsystem.DonutSlice
import com.xemmy.mmbank.ui.designsystem.ListRow
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.Sparkline
import com.xemmy.mmbank.ui.designsystem.MoneySentenceText
import com.xemmy.mmbank.ui.designsystem.money
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.designsystem.shareLabel
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.theme.colorFromHexOrNull
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.periodLabel
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource
import kotlin.math.roundToInt

/** Where the period's spending went: a donut / bars / line and every category, tappable. */
@Composable
fun SpendingDetailScreen(
    onBack: () -> Unit,
    onOpenActivity: (String) -> Unit,
    viewModel: PeriodDetailViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val breakdown by viewModel.breakdown.collectAsStateWithLifecycle()
    val period by viewModel.period.collectAsStateWithLifecycle()
    val hidden by viewModel.hideBalances.collectAsStateWithLifecycle()
    var chart by remember { mutableStateOf(DetailChart.DONUT) }
    val currency = viewModel.baseCurrency

    MMScaffold(title = stringResource(R.string.insights_spending), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                DetailPeriodBar(viewModel)
            }
            val b = breakdown
            if (b == null) {
                item { Text(stringResource(R.string.cash_flow_detail_loading), color = MMTheme.colors.textSecondary) }
                return@LazyColumn
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.insights_spent_in, periodLabel(period, viewModel.today, rememberSay())), style = MaterialTheme.typography.labelLarge, color = MMTheme.colors.textSecondary)
                    MoneySentenceText(listOf(money(b.spendTotal, currency)), hidden = hidden, style = MaterialTheme.typography.headlineMedium, color = MMTheme.colors.textPrimary)
                }
            }
            if (b.spending.isEmpty()) {
                item { Text(stringResource(R.string.spending_detail_nothing_spent_in_this_period), color = MMTheme.colors.textSecondary) }
            } else {
                item { ChartToggle(DetailChart.entries, chart) { chart = it } }
                item {
                    MMCard(Modifier.fillMaxWidth()) {
                        CompositionLocalProvider(LocalHideBalances provides hidden) {
                            when (chart) {
                                DetailChart.DONUT -> DonutChart(
                                    slices = b.spending.map { DonutSlice(it.category.name, it.amount, color = colorFromHexOrNull(it.category.colorHex)) },
                                    title = stringResource(R.string.insights_spending_by_category),
                                    centerLabel = moneyLabel(b.spendTotal, currency, hidden),
                                    valueLabel = { moneyLabel(it, currency, hidden) },
                                    modifier = Modifier.fillMaxWidth(),
                                    centerCaption = stringResource(R.string.chart_centre_spent),
                                )
                                DetailChart.BARS -> BarChart(
                                    entries = b.buckets.toBars(rememberDateText(), viewModel.today) { it.spend },
                                    title = stringResource(
                                        R.string.insights_money_out_per,
                                        stringResource(if (b.buckets.firstOrNull()?.window?.let { it.start == it.end } == true) R.string.insights_unit_day else R.string.insights_unit_month),
                                    ),
                                    valueLabel = { moneyLabel(it, currency, hidden) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                DetailChart.LINE -> Sparkline(
                                    values = b.buckets.map { it.spend }.runningTotal(),
                                    title = stringResource(R.string.insights_spending_so_far_in_the_period),
                                    valueLabel = { moneyLabel(it, currency, hidden) },
                                )
                            }
                        }
                    }
                }
                items(b.spending, key = { it.category.id.toString() + it.category.name }) { share ->
                    CategoryRow(share, currency, hidden) {
                        val range = b.window
                        onOpenActivity(
                            Uri.encode(
                                ActivityDrillDown(categoryIds = share.categoryIds, from = range?.start, to = range?.end).encode(),
                            ),
                        )
                    }
                }
            }
            if (b.labels.isNotEmpty()) {
                item { Text(stringResource(R.string.transaction_editor_labels), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp)) }
                item {
                    Text(
                        stringResource(R.string.insights_a_transaction_counts_under_every_label_i),
                        style = MaterialTheme.typography.labelSmall,
                        color = MMTheme.colors.textSecondary,
                    )
                }
                items(b.labels, key = { "label_" + it.label.id }) { share ->
                    MMCard(Modifier.fillMaxWidth()) {
                        ListRow(
                            title = "#" + share.label.name,
                            subtitle = pluralStringResource(R.plurals.transactions_count, share.count.toInt(), share.count.toInt()),
                            trailing = { MoneySentenceText(listOf(money(share.amount, currency)), hidden = hidden, style = MaterialTheme.typography.bodyMedium, color = MMTheme.colors.textPrimary) },
                        )
                    }
                }
            }
            if (b.notCounted.total > 0) {
                item {
                    Text(
                        stringResource(R.string.insights_not_counted_transfers_card_payments_and, b.notCounted.total),
                        style = MaterialTheme.typography.bodySmall,
                        color = MMTheme.colors.textSecondary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun CategoryRow(share: CategoryShare, currency: String, hidden: Boolean, onClick: () -> Unit) {
    MMCard(Modifier.fillMaxWidth(), onClick = onClick) {
        ListRow(
            title = share.category.name,
            subtitle = joinText(
                listOf(
                    pluralStringResource(R.plurals.transactions_count, share.count.toInt(), share.count.toInt()),
                    shareLabel(share.share.roundToInt(), share.amount),
                ),
            ),
            leading = { Text(share.category.icon) },
            trailing = { MoneySentenceText(listOf(money(share.amount, currency)), hidden = hidden, style = MaterialTheme.typography.bodyMedium, color = MMTheme.colors.textPrimary) },
        )
    }
}

private fun List<Double>.runningTotal(): List<Double> {
    var sum = 0.0
    return map { sum += it; sum }
}

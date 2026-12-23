package com.xemmy.mmbank.ui.screens.analytics

import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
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
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.screens.dashboard.RecentTransactionRow
import com.xemmy.mmbank.ui.screens.dashboard.toDonutSlice
import com.xemmy.mmbank.ui.designsystem.DonutChart
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.PacingGauge
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.stringResource
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Interactive spending analytics: a Daily/Weekly/Monthly/Custom date filter
 * driving a spending calendar, a category donut and today's pacing
 * gauge. Tapping a day in the calendar filters the transaction list below
 * to that exact date.
 */
@Composable
fun AnalyticsScreen(
    onBack: () -> Unit,
    viewModel: AnalyticsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    MMScaffold(title = stringResource(R.string.analytics_analytics), onBack = onBack) { padding ->
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {

        item(key = "range_selector") {
            AnalyticsDateRangeRow(selected = state.dateRange, onSelect = viewModel::setDateRange)
        }

        if (state.pacing.hasBudget) {
            item(key = "pacing_gauge") { PacingGaugeCard(state) }
        }

        // The figures below would read "no spending" until the first read of the ledger is in.
        if (!state.loaded) return@LazyColumn

        // One day needs no calendar.
        if (state.dailySpend.size != 1) item(key = "heatmap") {
            MMCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.analytics_daily_spend), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(10.dp))
                    if (state.dailySpend.isEmpty()) {
                        Text(
                            stringResource(R.string.analytics_no_days),
                            style = MaterialTheme.typography.bodySmall,
                            color = MMTheme.colors.textSecondary,
                        )
                    } else {
                        CompositionLocalProvider(LocalHideBalances provides state.hideBalances) { SpendingHeatmap(
                            dailySpend = state.dailySpend,
                            selectedDate = state.selectedDate,
                            today = state.today,
                            weekStart = WeekFields.of(Locale.getDefault()).firstDayOfWeek,
                            valueLabel = { moneyLabel(it, state.baseCurrency, state.hideBalances) },
                            onDayTapped = viewModel::selectDate,
                            modifier = Modifier.fillMaxWidth(),
                        ) }
                    }
                }
            }
        }

        if (state.categorySlices.isNotEmpty()) {
            item(key = "category_donut") { CategoryDonutCard(state) }
        }

        item(key = "list_header") {
            Text(
                state.selectedDate?.let { stringResource(R.string.analytics_payments_on, rememberDateText().date(it)) }
                    ?: stringResource(R.string.analytics_all_payments),
                style = MaterialTheme.typography.titleSmall,
            )
        }

        if (state.transactions.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.analytics_no_spending),
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
            }
        } else {
            items(state.transactions, key = { it.id }) { tx ->
                Column {
                    RecentTransactionRow(tx = tx, hidden = state.hideBalances)
                    HorizontalDivider()
                }
            }
        }
    }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnalyticsDateRangeRow(selected: AnalyticsDateRange, onSelect: (AnalyticsDateRange) -> Unit) {
    var customOpen by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        MMFilterChip(
            label = stringResource(R.string.analytics_range_daily),
            selected = selected == AnalyticsDateRange.Daily,
            onClick = { onSelect(AnalyticsDateRange.Daily) },
        )
        MMFilterChip(
            label = stringResource(R.string.analytics_range_weekly),
            selected = selected == AnalyticsDateRange.Weekly,
            onClick = { onSelect(AnalyticsDateRange.Weekly) },
        )
        MMFilterChip(
            label = stringResource(R.string.analytics_range_monthly),
            selected = selected == AnalyticsDateRange.Monthly,
            onClick = { onSelect(AnalyticsDateRange.Monthly) },
        )
        val isCustom = selected is AnalyticsDateRange.Custom
        MMFilterChip(
            label = stringResource(R.string.analytics_range_custom),
            selected = isCustom,
            onClick = { customOpen = true },
        )
    }

    if (customOpen) {
        AnalyticsCustomRangeDialog(
            initial = selected as? AnalyticsDateRange.Custom,
            onDismiss = { customOpen = false },
            onSelect = { start, end ->
                onSelect(AnalyticsDateRange.Custom(start, end))
                customOpen = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnalyticsCustomRangeDialog(
    initial: AnalyticsDateRange.Custom?,
    onDismiss: () -> Unit,
    onSelect: (LocalDate, LocalDate) -> Unit,
) {
    fun LocalDate.toUtcMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    fun Long.toUtcDate() = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

    val pickerState = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initial?.start?.toUtcMillis(),
        initialSelectedEndDateMillis = initial?.end?.toUtcMillis(),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = pickerState.selectedStartDateMillis != null && pickerState.selectedEndDateMillis != null,
                onClick = {
                    val start = pickerState.selectedStartDateMillis
                    val end = pickerState.selectedEndDateMillis
                    if (start != null && end != null) onSelect(start.toUtcDate(), end.toUtcDate())
                },
            ) { Text(stringResource(R.string.transactions_apply)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    ) {
        DateRangePicker(state = pickerState, modifier = Modifier.weight(1f), showModeToggle = false)
    }
}

/** Share of the local day that has passed at [secondOfDay] (0..86399), clamped to 0..1. */
internal fun dayElapsedFraction(secondOfDay: Int): Float =
    (secondOfDay / SECONDS_PER_DAY.toFloat()).coerceIn(0f, 1f)

private const val SECONDS_PER_DAY = 86_400

@Composable
private fun PacingGaugeCard(state: AnalyticsUiState) {
    val pacing = state.pacing
    val elapsed = dayElapsedFraction(LocalTime.now().toSecondOfDay())
    MMCard(Modifier.fillMaxWidth()) {
        CompositionLocalProvider(LocalHideBalances provides state.hideBalances) {
            PacingGauge(
                spent = pacing.spentToday,
                budget = pacing.allowance,
                budgetSet = pacing.hasBudget,
                elapsedFraction = elapsed,
                title = stringResource(R.string.analytics_todays_pace),
                valueLabel = { moneyLabel(it, pacing.currencyCode, state.hideBalances) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CategoryDonutCard(state: AnalyticsUiState) {
    val slices = state.categorySlices
    val total = slices.sumOf { it.amount }
    MMCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.analytics_spend_by_category), style = MaterialTheme.typography.titleSmall)
            val otherName = stringResource(R.string.quick_split_dialog_other)
            CompositionLocalProvider(LocalHideBalances provides state.hideBalances) {
                DonutChart(
                    slices = slices.map { it.toDonutSlice(otherName) },
                    title = stringResource(R.string.analytics_spend_by_category),
                    centerLabel = moneyLabel(total, state.baseCurrency, state.hideBalances),
                    valueLabel = { moneyLabel(it, state.baseCurrency, state.hideBalances) },
                    modifier = Modifier.fillMaxWidth(),
                    centerCaption = stringResource(R.string.chart_centre_total),
                )
            }
        }
    }
}

package com.xemmy.mmbank.ui.screens.insights

import com.xemmy.mmbank.R
import androidx.annotation.StringRes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xemmy.mmbank.domain.filter.DateWindow
import com.xemmy.mmbank.domain.filter.PeriodUnit
import com.xemmy.mmbank.domain.filter.PeriodWindow
import com.xemmy.mmbank.domain.report.BucketFlow
import com.xemmy.mmbank.ui.components.PickDateRangeDialog
import com.xemmy.mmbank.ui.designsystem.BarEntry
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.util.DateText
import com.xemmy.mmbank.ui.util.stringResource
import java.time.LocalDate
import java.time.YearMonth

/** How a detail page draws its numbers. */
enum class DetailChart(@StringRes val label: Int) {
    DONUT(R.string.insights_chart_donut),
    BARS(R.string.insights_chart_bars),
    LINE(R.string.insights_chart_line),
}

@Composable
internal fun ChartToggle(options: List<DetailChart>, selected: DetailChart, onSelect: (DetailChart) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { MMFilterChip(label = stringResource(it.label), selected = it == selected, onClick = { onSelect(it) }) }
    }
}

/** The period bar plus the custom-range dialog, wired to a [PeriodDetailViewModel]. */
@Composable
internal fun DetailPeriodBar(viewModel: PeriodDetailViewModel) {
    val period by viewModel.period.collectAsStateWithLifecycle()
    val today by viewModel.today.collectAsStateWithLifecycle()
    var customOpen by remember { mutableStateOf(false) }
    com.xemmy.mmbank.ui.designsystem.PeriodBar(
        window = period,
        today = today,
        onUnit = viewModel::setUnit,
        onWindow = viewModel::setPeriod,
        onPickCustom = { customOpen = true },
    )
    if (customOpen) {
        val shown = period.range()
        PickDateRangeDialog(
            start = shown?.start,
            end = shown?.end,
            onDismiss = { customOpen = false },
            onPick = { start, end ->
                viewModel.setPeriod(PeriodWindow.custom(start, end, viewModel.weekStartDay))
                customOpen = false
            },
        )
    }
}

/** Short axis label for a bucket: the day number for a one-day bucket, else the month. */
internal fun bucketLabel(window: DateWindow, dates: DateText = DateText.English): String =
    if (window.start == window.end) window.start.dayOfMonth.toString() else dates.monthNameShort(window.start.month)

/** The same bucket in full, for the line under the chart: "12 Dec" or "Dec 2026". */
internal fun bucketName(
    window: DateWindow,
    dates: DateText = DateText.English,
    today: LocalDate = LocalDate.now(),
): String =
    if (window.start == window.end) dates.short(window.start, today) else dates.monthShort(YearMonth.from(window.start))

/** One bar per bucket, drawing [value] (never below zero). */
internal fun List<BucketFlow>.toBars(
    dates: DateText = DateText.English,
    today: LocalDate = LocalDate.now(),
    value: (BucketFlow) -> Double,
): List<BarEntry> =
    map { BarEntry(bucketLabel(it.window, dates), value(it).coerceAtLeast(0.0), bucketName(it.window, dates, today)) }

internal fun List<BucketFlow>.runningNet(): List<Double> {
    var sum = 0.0
    return map { sum += it.net; sum }
}

internal val PeriodUnit.isBounded: Boolean get() = this != PeriodUnit.ALL

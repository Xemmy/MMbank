package com.xemmy.mmbank.ui.screens.analytics

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.R
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.ui.designsystem.heatAlpha
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.theme.contrastRatio
import com.xemmy.mmbank.ui.theme.mixSrgb
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.stringResource
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/** One day's real, analytics-eligible debit spend: the calendar's unit of data. */
data class DailySpend(val date: LocalDate, val amount: Double)

/** One screenful of the calendar: a whole [month] (null when a short range spans two), week by week. */
internal data class CalendarPage(val month: YearMonth?, val weeks: List<List<DailySpend?>>)

/** A range this short is drawn in one piece even when it crosses into another month. */
private const val ONE_PAGE_DAYS = 35

private const val DAYS_IN_WEEK = 7

/** Wide screens keep the calendar at a readable size instead of stretching each day. */
private val CALENDAR_MAX_WIDTH = 420.dp

/**
 * [days] (consecutive, oldest first) laid out as calendar weeks starting on [weekStart]; places
 * outside the range are null. A long range gives one page per month, oldest first.
 */
internal fun calendarPages(days: List<DailySpend>, weekStart: DayOfWeek): List<CalendarPage> {
    if (days.isEmpty()) return emptyList()
    val months = days.groupBy { YearMonth.from(it.date) }.toSortedMap()
    if (months.size > 1 && days.size <= ONE_PAGE_DAYS) return listOf(CalendarPage(null, weeksOf(days, weekStart)))
    return months.map { (month, inMonth) -> CalendarPage(month, weeksOf(inMonth, weekStart)) }
}

private fun weeksOf(days: List<DailySpend>, weekStart: DayOfWeek): List<List<DailySpend?>> {
    val lead = Math.floorMod(days.first().date.dayOfWeek.value - weekStart.value, DAYS_IN_WEEK)
    return (List<DailySpend?>(lead) { null } + days)
        .chunked(DAYS_IN_WEEK)
        .map { week -> week + List(DAYS_IN_WEEK - week.size) { null } }
}

/** Non-zero intensity buckets from [spendPercentileBucket] (1..4); bucket 0 is the empty tile. */
private const val SPEND_BUCKETS = 4

/**
 * Buckets [amount] into a 0-4 heatmap intensity by its percentile rank among
 * every non-zero amount in [allAmounts] (more buckets would just be noise at personal-finance data
 * volumes). A day with no
 * spend, or a range with no spend at all, is always bucket 0. Pure and
 * top-level so it's JVM-testable; [SpendingHeatmap] only reads the result to
 * pick a tile color.
 */
internal fun spendPercentileBucket(amount: Double, allAmounts: List<Double>): Int {
    if (amount <= 0.0) return 0
    val positive = allAmounts.filter { it > 0.0 }.sorted()
    if (positive.isEmpty()) return 0
    if (positive.size == 1) return 4
    // 0-indexed rank of the highest element <= amount, normalized to [0, 1] by
    // the min/max of positive -- using positive.size (rather than size - 1) as
    // the denominator would push the minimum of a small set past the first
    // quartile cutoff (e.g. 1/3 > 0.25) even though it's the lowest value.
    val rank = (positive.count { it <= amount } - 1).toDouble() / (positive.size - 1)
    return when {
        rank <= 0.25 -> 1
        rank <= 0.50 -> 2
        rank <= 0.75 -> 3
        else -> 4
    }
}

/**
 * Spending calendar: every day with its number, shaded by how that day's spending ranks within
 * [dailySpend]. Tapping a day invokes [onDayTapped] with that exact date, so the caller can filter
 * the payment list below. Days after [today] are shown but can't be picked. While balances are
 * hidden every day is drawn alike.
 */
@Composable
fun SpendingHeatmap(
    dailySpend: List<DailySpend>,
    selectedDate: LocalDate?,
    today: LocalDate,
    weekStart: DayOfWeek,
    valueLabel: (Double) -> String,
    onDayTapped: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val amounts = remember(dailySpend) { dailySpend.map { it.amount } }
    val pages = remember(dailySpend, weekStart) { calendarPages(dailySpend, weekStart) }
    if (pages.isEmpty()) return
    val dates = rememberDateText()
    val colors = MMTheme.colors
    val firstDay = dailySpend.first().date.toEpochDay()
    var pageIndex by rememberSaveable(firstDay, pages.size) { mutableIntStateOf(pages.lastIndex) }
    val page = pages[pageIndex.coerceIn(pages.indices)]

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (pages.size > 1 && page.month != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { pageIndex-- }, enabled = pageIndex > 0) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.cd_previous_month))
                }
                Text(
                    dates.month(page.month),
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { pageIndex++ }, enabled = pageIndex < pages.lastIndex) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.cd_next_month))
                }
            }
        }
        Column(Modifier.widthIn(max = CALENDAR_MAX_WIDTH).fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
                for (offset in 0L until DAYS_IN_WEEK) {
                    Text(
                        dates.weekdayNarrow(weekStart.plus(offset)),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f).padding(bottom = 4.dp),
                    )
                }
            }
            page.weeks.forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { day ->
                        if (day == null) {
                            Box(Modifier.weight(1f))
                        } else {
                            DayCell(
                                day = day,
                                bucket = spendPercentileBucket(day.amount, amounts),
                                isSelected = day.date == selectedDate,
                                isToday = day.date == today,
                                inFuture = day.date > today,
                                label = dates.weekdayDate(day.date),
                                value = valueLabel(day.amount),
                                onTap = { onDayTapped(day.date) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
        if (!LocalHideBalances.current) CalendarKey(Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun DayCell(
    day: DailySpend,
    bucket: Int,
    isSelected: Boolean,
    isToday: Boolean,
    inFuture: Boolean,
    label: String,
    value: String,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MMTheme.colors
    val shape = MaterialTheme.shapes.small
    val shaded = bucket > 0 && !LocalHideBalances.current
    val fill = if (shaded) mixSrgb(colors.surface, colors.accent, heatAlpha(bucket, SPEND_BUCKETS)) else colors.surface
    val ink = when {
        inFuture -> colors.textTertiary
        shaded -> listOf(colors.textPrimary, colors.onAccent).maxBy { contrastRatio(it, fill) }
        else -> colors.textPrimary
    }
    val spoken = if (inFuture) label else joinText(listOf(label, value))
    Box(
        modifier
            .aspectRatio(1f)
            .padding(2.dp)
            .clip(shape)
            .then(if (shaded) Modifier.background(fill) else Modifier)
            .then(if (isSelected) Modifier.border(2.dp, colors.textPrimary, shape) else Modifier)
            .clickable(enabled = !inFuture, onClick = onTap)
            .semantics {
                contentDescription = spoken
                selected = isSelected
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            day.date.dayOfMonth.toString(),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal,
            color = ink,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.clearAndSetSemantics { },
        )
    }
}

/** "Less … More", so the shading explains itself. */
@Composable
private fun CalendarKey(modifier: Modifier = Modifier) {
    val colors = MMTheme.colors
    Row(
        modifier.clearAndSetSemantics { },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.analytics_less), style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
        for (bucket in 1..SPEND_BUCKETS) {
            Box(
                Modifier
                    .size(12.dp)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(mixSrgb(colors.surface, colors.accent, heatAlpha(bucket, SPEND_BUCKETS))),
            )
        }
        Text(stringResource(R.string.analytics_more), style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
    }
}

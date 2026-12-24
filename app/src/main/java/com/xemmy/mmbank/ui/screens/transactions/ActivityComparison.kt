package com.xemmy.mmbank.ui.screens.transactions

import com.xemmy.mmbank.domain.filter.DateRangeFilter
import com.xemmy.mmbank.domain.filter.DateWindow
import com.xemmy.mmbank.domain.ledger.PeriodComparison
import com.xemmy.mmbank.ui.util.Say
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** How the days the Activity summary is compared with relate to the days it shows. */
internal enum class ComparedWith { DAYS_BEFORE, SAME_DAYS_BEFORE, SAME_DAYS_LAST_MONTH, MONTH_BEFORE, SAME_DAYS_LAST_YEAR, YEAR_BEFORE }

/** The [window] the summary's Spent is compared with; [days] is that window's length. */
internal data class ComparisonPeriod(val window: DateWindow, val with: ComparedWith) {
    val days: Int get() = (ChronoUnit.DAYS.between(window.start, window.end) + 1).toInt()
}

/**
 * What the spending of the shown [window] is fairly compared with: this month so far with the
 * same days of last month, a finished month with the one before, year-to-date with the same days
 * last year, anything else with the days just before it. The windows are the ones Insights uses
 * ([PeriodComparison.previousWindow]). Null when the time filter has no bounds.
 */
internal fun comparisonPeriod(range: DateRangeFilter, window: DateWindow?, today: LocalDate): ComparisonPeriod? {
    if (window == null) return null
    // Year-to-date ends today, so it isn't a whole year yet and would be compared with the
    // months just before it instead of with last year.
    if (range == DateRangeFilter.YearToDate) {
        return ComparisonPeriod(DateWindow(window.start.minusYears(1), window.end.minusYears(1)), ComparedWith.SAME_DAYS_LAST_YEAR)
    }
    val running = PeriodComparison.inProgress(window, today)
    val with = when {
        PeriodComparison.isWholeMonth(window) -> if (running) ComparedWith.SAME_DAYS_LAST_MONTH else ComparedWith.MONTH_BEFORE
        PeriodComparison.isWholeYear(window) -> if (running) ComparedWith.SAME_DAYS_LAST_YEAR else ComparedWith.YEAR_BEFORE
        running -> ComparedWith.SAME_DAYS_BEFORE
        else -> ComparedWith.DAYS_BEFORE
    }
    return ComparisonPeriod(PeriodComparison.previousWindow(window, today), with)
}

/**
 * "↑12% vs the 7 days before" beside the summary's time filter; null when there's nothing to
 * compare with (unbounded filter, or no spending before).
 */
internal fun heroComparisonCaption(current: Double, previous: Double?, period: ComparisonPeriod?, say: Say = Say.English): String? {
    if (previous == null || period == null || previous <= 0.0) return null
    val name = when (period.with) {
        ComparedWith.DAYS_BEFORE ->
            if (period.days == 1) {
                say("activity_hero_the_day_before", "the day before")
            } else {
                say("activity_hero_the_days_before", "the %1\$s days before", period.days)
            }
        ComparedWith.SAME_DAYS_BEFORE -> say("activity_hero_same_days_before", "the same days of the period before")
        ComparedWith.SAME_DAYS_LAST_MONTH -> say("activity_hero_same_days_last_month", "the same days last month")
        ComparedWith.MONTH_BEFORE -> say("activity_hero_the_month_before", "the month before")
        ComparedWith.SAME_DAYS_LAST_YEAR -> say("activity_hero_same_days_last_year", "the same days last year")
        ComparedWith.YEAR_BEFORE -> say("activity_hero_the_year_before", "the year before")
    }
    val change = (current - previous) / previous * 100.0
    val rounded = Math.round(kotlin.math.abs(change))
    return when {
        rounded == 0L -> say("activity_hero_same_as", "≈ same as %1\$s", name)
        change > 0 -> say("activity_hero_up_vs", "↑%1\$s%% vs %2\$s", rounded, name)
        else -> say("activity_hero_down_vs", "↓%1\$s%% vs %2\$s", rounded, name)
    }
}

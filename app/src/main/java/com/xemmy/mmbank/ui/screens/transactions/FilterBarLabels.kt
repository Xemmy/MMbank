package com.xemmy.mmbank.ui.screens.transactions

import com.xemmy.mmbank.domain.filter.DateRangeFilter
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.dates
import java.time.LocalDate

/**
 * Pure label text for the single-row filter bar's Time and Type chips, kept
 * free of Compose so it's JVM-testable.
 */
internal fun dateRangeChipLabel(
    range: DateRangeFilter,
    statementCycleDay: Int?,
    say: Say = Say.English,
    today: LocalDate = LocalDate.now(),
): String = when (range) {
    DateRangeFilter.All -> say("activity_range_all_time", "All time")
    DateRangeFilter.Today -> say("activity_range_today", "Today")
    DateRangeFilter.Past7Days -> say("activity_range_past_7_days", "Past 7 days")
    DateRangeFilter.Past30Days -> say("activity_range_past_30_days", "Past 30 days")
    DateRangeFilter.ThisMonth -> say("period_this_month", "This month")
    DateRangeFilter.LastMonth -> say("period_last_month", "Last month")
    DateRangeFilter.YearToDate -> say("activity_range_year_to_date", "Year-to-date")
    DateRangeFilter.StatementCycle ->
        if (statementCycleDay != null) {
            say("activity_range_statement_day", "Statement (day %1\$s)", statementCycleDay)
        } else {
            say("activity_range_statement", "Statement")
        }
    is DateRangeFilter.Custom -> say.dates().range(range.start, range.end, today)
}

/** The Time menu, top to bottom; a custom range follows it. */
internal val TIME_PRESETS: List<DateRangeFilter> = listOf(
    DateRangeFilter.All,
    DateRangeFilter.ThisMonth,
    DateRangeFilter.LastMonth,
    DateRangeFilter.Today,
    DateRangeFilter.Past7Days,
    DateRangeFilter.Past30Days,
    DateRangeFilter.YearToDate,
    DateRangeFilter.StatementCycle,
)

internal fun directionChipLabel(direction: TransactionDirection?, say: Say = Say.English): String = when (direction) {
    null -> say("activity_all_types", "All types")
    TransactionDirection.DEBIT -> say("activity_direction_spent", "Spent")
    TransactionDirection.CREDIT -> say("activity_direction_received", "Received")
}

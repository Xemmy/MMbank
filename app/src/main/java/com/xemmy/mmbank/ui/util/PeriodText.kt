package com.xemmy.mmbank.ui.util

import com.xemmy.mmbank.domain.filter.PeriodUnit
import com.xemmy.mmbank.domain.filter.PeriodWindow
import java.time.LocalDate
import java.time.YearMonth

/** A [window] by name: "This week", "Last month", "Mar 2026", "2025", "All time", or its dates. */
fun periodLabel(window: PeriodWindow, today: LocalDate, say: Say = Say.English): String {
    val dates = say.dates()
    fun span() = window.range()!!.let { dates.range(it.start, it.end, today) }
    val previous = window.next().isCurrent(today)
    return when (window.unit) {
        PeriodUnit.ALL -> say("period_all_time", "All time")
        PeriodUnit.CUSTOM -> span()
        PeriodUnit.WEEK -> when {
            window.isCurrent(today) -> say("period_this_week", "This week")
            previous -> say("period_last_week", "Last week")
            else -> span()
        }
        PeriodUnit.MONTH -> when {
            window.isCurrent(today) -> say("period_this_month", "This month")
            previous -> say("period_last_month", "Last month")
            else -> dates.monthShort(YearMonth.from(window.anchor))
        }
        PeriodUnit.YEAR -> when {
            window.isCurrent(today) -> say("period_this_year", "This year")
            previous -> say("period_last_year", "Last year")
            else -> window.anchor.year.toString()
        }
    }
}

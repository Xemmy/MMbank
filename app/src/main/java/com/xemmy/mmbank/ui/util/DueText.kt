package com.xemmy.mmbank.ui.util

import java.time.LocalDate

/** "today", "tomorrow", "in 5 days", "3 days overdue", with the date: "in 5 days · 17 Nov". */
fun dueLabel(daysUntil: Long, date: LocalDate, today: LocalDate, say: Say = Say.English): String {
    val rel = when {
        daysUntil == 0L -> say("upcoming_today", "today")
        daysUntil == 1L -> say("upcoming_tomorrow", "tomorrow")
        daysUntil > 1L -> say("upcoming_in_days", "in %1\$s days", daysUntil.toString())
        daysUntil == -1L -> say("upcoming_one_day_overdue", "1 day overdue")
        else -> say("upcoming_days_overdue", "%1\$s days overdue", (-daysUntil).toString())
    }
    return say.join(listOf(rel, say.dates().short(date, today)))
}

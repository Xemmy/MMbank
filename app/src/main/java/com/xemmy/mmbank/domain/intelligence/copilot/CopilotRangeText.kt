package com.xemmy.mmbank.domain.intelligence.copilot

import com.xemmy.mmbank.ui.util.DateText
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.dates
import com.xemmy.mmbank.ui.util.days
import com.xemmy.mmbank.ui.util.months
import com.xemmy.mmbank.ui.util.weeks
import java.time.Month
import java.time.YearMonth

/**
 * A period in the app language. [CopilotQueryParser] and [CopilotAnswerEngine.previousWindow] name
 * periods in English ("this month", "in October 2025", "in the 30 days before"); this reads such a
 * name back and words it with [Say]. A name it doesn't know is returned as it is. Pure.
 */
object CopilotRangeText {

    private val LAST_N = Regex("in the last (\\d+) (days|weeks|months)")
    private val DAYS_BEFORE = Regex("in the (\\d+) days before")
    private val FROM_TO = Regex("from (.+) to (.+)")

    fun of(label: String, say: Say = Say.English): String {
        fixed(label, say)?.let { return it }
        LAST_N.matchEntire(label)?.let { m ->
            val n = m.groupValues[1].toIntOrNull() ?: return label
            val span = when (m.groupValues[2]) {
                "days" -> say.days(n)
                "weeks" -> say.weeks(n)
                else -> say.months(n)
            }
            return say("copilot_range_last", "in the last %1\$s", span)
        }
        DAYS_BEFORE.matchEntire(label)?.let { m ->
            val n = m.groupValues[1].toIntOrNull() ?: return label
            return say("copilot_range_days_before", "in the %1\$s before", say.days(n))
        }
        val dates = say.dates()
        FROM_TO.matchEntire(label)?.let { m ->
            val from = period(m.groupValues[1], dates)
            val to = period(m.groupValues[2], dates)
            if (from != null && to != null) return say("copilot_range_from_to", "from %1\$s to %2\$s", from, to)
        }
        fun after(prefix: String): String? = label.takeIf { it.startsWith(prefix) }?.let { period(it.removePrefix(prefix), dates) }
        after("since ")?.let { return say("copilot_range_since", "since %1\$s", it) }
        after("in the same days of ")?.let { return say("copilot_range_same_days", "in the same days of %1\$s", it) }
        after("in the same part of ")?.let { return say("copilot_range_same_part", "in the same part of %1\$s", it) }
        after("in ")?.let { return say("copilot_range_in", "in %1\$s", it) }
        return label
    }

    private fun fixed(label: String, say: Say): String? = when (label) {
        "today" -> say("copilot_range_today", "today")
        "yesterday" -> say("copilot_range_yesterday", "yesterday")
        "this week" -> say("copilot_range_this_week", "this week")
        "last week" -> say("copilot_range_last_week", "last week")
        "this month" -> say("copilot_range_this_month", "this month")
        "this year" -> say("copilot_range_this_year", "this year")
        "in the last week" -> say("copilot_range_past_week", "in the last week")
        "in the last month" -> say("copilot_range_past_month", "in the last month")
        "in the last year" -> say("copilot_range_past_year", "in the last year")
        "in total" -> say("copilot_range_total", "in total")
        "the week before" -> say("copilot_range_week_before", "the week before")
        "in the same days of the week before" -> say("copilot_range_same_days_week", "in the same days of the week before")
        "the day before" -> say("copilot_range_day_before", "the day before")
        else -> null
    }

    /** "October", "October 2025" or "2025" with the month in the app language; null when it is none of them. */
    private fun period(text: String, dates: DateText): String? {
        val words = text.split(" ")
        if (words.size == 1 && text.length == 4 && text.toIntOrNull() != null) return text
        val month = Month.entries.firstOrNull { it.name.equals(words[0], ignoreCase = true) } ?: return null
        if (words.size == 1) return dates.monthName(month)
        val year = words[1].toIntOrNull()?.takeIf { words.size == 2 } ?: return null
        return dates.month(YearMonth.of(year, month))
    }
}

package com.xemmy.mmbank.domain.intelligence.copilot

import com.xemmy.mmbank.domain.filter.ActivityDrillDown
import com.xemmy.mmbank.domain.filter.ActivityFilters
import com.xemmy.mmbank.domain.filter.DateWindow
import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.parser.MerchantNormalizer
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.dates
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** A Copilot reply computed on the phone, with an optional "See transactions" target. */
data class CopilotAnswer(val text: String, val drillDown: ActivityDrillDown? = null)

/**
 * Answers a [CopilotQuery] from the ledger, with the same definitions every
 * other screen uses: spending and income come from [LedgerMath] (so
 * transfers, card payments and excluded rows never count, and refunds net
 * off purchases), and amounts are converted to the display currency through
 * the caller's [toBase] hook.
 *
 * A row [toBase] can't convert is not silently counted as zero: the answer
 * says how many rows, in which currency, were left out.
 */
object CopilotAnswerEngine {

    fun answer(
        query: CopilotQuery,
        transactions: List<Transaction>,
        categories: List<Category>,
        toBase: (Transaction) -> Double?,
        currencyCode: String,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
        formatMoney: (Double) -> String = { defaultMoney(currencyCode, it) },
        say: Say = Say.English,
    ): CopilotAnswer {
        query.unknownName?.let {
            return CopilotAnswer(say("copilot_a_unknown_name", "I found no category or merchant called \"%1\$s\" in your transactions, so there is nothing to add up.", it))
        }
        val ctx = Ctx(query, transactions, categories, toBase, today, zone, formatMoney, say)
        val answer = when (query.intent) {
            CopilotIntent.SPEND -> ctx.spend()
            CopilotIntent.INCOME -> ctx.income()
            CopilotIntent.TOP_CATEGORIES -> ctx.topCategories()
            CopilotIntent.TOP_MERCHANTS -> ctx.topMerchants()
            CopilotIntent.BIGGEST_EXPENSE -> ctx.biggestExpense()
            CopilotIntent.COMPARE -> ctx.compare()
            CopilotIntent.SAVINGS_RATE -> ctx.savingsRate()
            CopilotIntent.TRANSACTION_COUNT -> ctx.count()
            CopilotIntent.AVERAGE_PER_DAY -> ctx.averagePerDay()
        }
        val note = ctx.unconvertedNote()
        val text = if (note == null) answer.text else answer.text + " " + note
        // Activity searches plain text: "du" would list every "Dubai" row, not the ones counted here.
        val wholeWord = (query.subject as? CopilotSubject.MerchantSubject)?.wholeWordOnly == true
        return CopilotAnswer(text, if (wholeWord) null else answer.drillDown)
    }

    /**
     * The window just before [window], and how to name it in a comparison.
     * A month-to-date window compares with the same days of the previous
     * month (a partial month against a full one would always read as "less");
     * a full month with the full previous month; likewise weeks and years.
     */
    fun previousWindow(
        window: DateWindow,
        today: LocalDate,
        rangeLabel: String? = null,
    ): Pair<DateWindow, String> {
        val start = window.start
        val end = window.end
        val sameMonth = start.year == end.year && start.month == end.month
        // A one-day window ("today" on the 1st or on a Monday) is a day, not a
        // month or week to date -- unless the question said "this month/year".
        val weekToDate = rangeLabel == "this week"
        val asDay = start == end && !weekToDate && rangeLabel != "this month" && rangeLabel != "this year"
        val yearToDate = rangeLabel == "this year"
        if (!asDay && !yearToDate && !weekToDate && start.dayOfMonth == 1 && sameMonth) {
            val prevStart = start.minusMonths(1)
            val full = end == end.withDayOfMonth(end.lengthOfMonth())
            val prevEnd = if (full) prevStart.withDayOfMonth(prevStart.lengthOfMonth()) else end.minusMonths(1)
            val name = monthName(prevStart, today)
            return DateWindow(prevStart, prevEnd) to if (full) "in $name" else "in the same days of $name"
        }
        if (!asDay && !weekToDate && start.dayOfYear == 1 && start.year == end.year) {
            val prevStart = start.minusYears(1)
            val full = end.dayOfYear == end.lengthOfYear()
            val prevEnd = if (full) LocalDate.of(prevStart.year, 12, 31) else end.minusYears(1)
            return DateWindow(prevStart, prevEnd) to
                if (full) "in ${prevStart.year}" else "in the same part of ${prevStart.year}"
        }
        val days = ChronoUnit.DAYS.between(start, end) + 1
        if (!asDay && start.dayOfWeek == DayOfWeek.MONDAY && days <= 7) {
            return DateWindow(start.minusDays(7), end.minusDays(7)) to
                if (days == 7L) "the week before" else "in the same days of the week before"
        }
        return DateWindow(start.minusDays(days), start.minusDays(1)) to
            if (days == 1L) "the day before" else "in the $days days before"
    }

    // --------------------------------------------------------------- context

    private class Ctx(
        val query: CopilotQuery,
        val all: List<Transaction>,
        val categories: List<Category>,
        val toBase: (Transaction) -> Double?,
        val today: LocalDate,
        val zone: ZoneId,
        val money: (Double) -> String,
        val say: Say,
    ) {
        private val missing = sortedMapOf<String, Int>()
        private val counted: MutableSet<Transaction> =
            java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

        /** Converts [tx], remembering (once per row) any that can't be. */
        fun value(tx: Transaction): Double? {
            val v = toBase(tx)
            if (v == null && counted.add(tx)) {
                missing.merge(tx.currencyCode.uppercase(), 1, Int::plus)
            }
            return v
        }

        fun scope(window: DateWindow = query.window): List<Transaction> =
            all.filter { window.contains(it.timestampMillis, zone) && matchesSubject(it) }

        private fun matchesSubject(tx: Transaction): Boolean = when (val s = query.subject) {
            null -> true
            is CopilotSubject.CategorySubject ->
                tx.categoryId in s.categoryIds ||
                    (tx.categoryId == null && s.label.equals(UNCATEGORIZED, ignoreCase = true))
            is CopilotSubject.MerchantSubject -> {
                val m = tx.merchant?.trim().orEmpty()
                if (s.wholeWordOnly) {
                    s.phrase in CopilotQueryParser.normalize(m).split(" ")
                } else {
                    m.isNotEmpty() && (m.lowercase().contains(s.phrase) || MerchantNormalizer.key(m) == s.key)
                }
            }
        }

        val range: String = CopilotRangeText.of(query.rangeLabel, say)

        /** "on Dining this month" / "at Careem this month" / "this month" -- slotted after the verb. */
        val scopeText: String
            get() = when (val s = query.subject) {
                null -> range
                is CopilotSubject.CategorySubject -> say("copilot_a_scope_on", "on %1\$s %2\$s", s.label, range)
                is CopilotSubject.MerchantSubject -> say("copilot_a_scope_at", "at %1\$s %2\$s", s.label, range)
            }

        val uncategorized: String get() = say("transaction_detail_uncategorized", "Uncategorized")

        fun list(parts: List<String>): String = parts.reduce { a, b -> say("list_comma", "%1\$s, %2\$s", a, b) }

        fun drill(window: DateWindow = query.window, extraQuery: String? = null): ActivityDrillDown {
            val s = query.subject
            // matchesSubject counts rows with no category under "Uncategorized"; the drill must too.
            val categoryIds = (s as? CopilotSubject.CategorySubject)?.let { cs ->
                if (cs.label.equals(UNCATEGORIZED, ignoreCase = true)) cs.categoryIds + ActivityFilters.NO_CATEGORY_ID else cs.categoryIds
            }.orEmpty()
            return ActivityDrillDown(
                categoryIds = categoryIds,
                from = window.start,
                to = window.end,
                query = extraQuery ?: (s as? CopilotSubject.MerchantSubject)?.phrase.orEmpty(),
            )
        }

        fun spendOf(rows: List<Transaction>): Double = LedgerMath.netSpend(rows) { value(it) }

        // ------------------------------------------------------------ intents

        fun spend(): CopilotAnswer {
            val rows = scope()
            val purchases = rows.count { LedgerMath.isSpend(it) }
            val total = spendOf(rows)
            val text = if (purchases == 0 && total == 0.0) {
                when (query.subject) {
                    null -> say("copilot_a_no_spend_at_all", "You haven't spent anything %1\$s.", range)
                    is CopilotSubject.CategorySubject -> say("copilot_a_nothing_spent", "Nothing spent %1\$s.", scopeText)
                    is CopilotSubject.MerchantSubject -> say("copilot_a_no_purchases", "No purchases %1\$s.", scopeText)
                }
            } else if (purchases == 1) {
                say("copilot_a_spent_one", "You spent %1\$s %2\$s (1 purchase).", money(total), scopeText)
            } else {
                say("copilot_a_spent_many", "You spent %1\$s %2\$s (%3\$s purchases).", money(total), scopeText, purchases.toString())
            }
            return CopilotAnswer(text, drill())
        }

        fun income(): CopilotAnswer {
            val rows = scope().filter { LedgerMath.isIncome(it) }
            val total = LedgerMath.income(rows) { value(it) }
            val from = (query.subject as? CopilotSubject.MerchantSubject)?.let { say("copilot_a_scope_from", "from %1\$s %2\$s", it.label, range) } ?: range
            val text = if (rows.isEmpty()) {
                say("copilot_a_no_income", "No money received %1\$s.", from)
            } else if (rows.size == 1) {
                say("copilot_a_received_one", "You received %1\$s %2\$s (1 payment in).", money(total), from)
            } else {
                say("copilot_a_received_many", "You received %1\$s %2\$s (%3\$s payments in).", money(total), from, rows.size.toString())
            }
            return CopilotAnswer(text, drill())
        }

        fun topCategories(): CopilotAnswer {
            val rows = scope().filter { LedgerMath.affectsSpend(it) }
            val byId = categories.associateBy { it.id }
            val totals = rows.groupBy { it.categoryId?.takeIf(byId::containsKey) }
                .mapValues { (_, txs) -> spendOf(txs) }
                .filterValues { it > 0.0 }
                .toList()
                .sortedByDescending { it.second }
            if (totals.isEmpty()) return CopilotAnswer(say("copilot_a_no_spending_yet", "No spending %1\$s yet.", range))
            val grand = totals.sumOf { it.second }
            val lines = totals.take(TOP_N).map { (id, amount) ->
                say("copilot_a_item", "%1\$s %2\$s (%3\$s)", id?.let { byId.getValue(it).name } ?: uncategorized, money(amount), percent(amount / grand * 100))
            }
            val topId = totals.first().first
            // A null top is the "Uncategorized" line: rows with no category (or one that no longer exists).
            // An empty set would drop the category filter and show every row.
            val topIds = topId?.let { setOf(it) }
                ?: (setOf(ActivityFilters.NO_CATEGORY_ID) + rows.mapNotNull { it.categoryId }.filter { it !in byId })
            val drill = ActivityDrillDown(
                categoryIds = topIds,
                from = query.window.start,
                to = query.window.end,
                query = (query.subject as? CopilotSubject.MerchantSubject)?.phrase.orEmpty(),
            )
            return CopilotAnswer(say("copilot_a_top_categories", "Your top categories %1\$s: %2\$s.", scopeText, list(lines)), drill)
        }

        fun topMerchants(): CopilotAnswer {
            val rows = scope().filter { LedgerMath.affectsSpend(it) && !it.merchant.isNullOrBlank() }
            val groups = rows.groupBy { it.merchant!!.trim().lowercase() }
            val totals = groups.mapValues { (_, txs) -> spendOf(txs) }
                .filterValues { it > 0.0 }
                .toList()
                .sortedByDescending { it.second }
            if (totals.isEmpty()) return CopilotAnswer(say("copilot_a_no_merchants", "No purchases with a merchant %1\$s yet.", range))
            val lines = totals.take(TOP_N).map { (key, amount) ->
                val txs = groups.getValue(key)
                val name = txs.groupingBy { it.merchant!!.trim() }.eachCount().maxBy { it.value }.key
                say("copilot_a_item", "%1\$s %2\$s (%3\$s)", name, money(amount), "${txs.count { LedgerMath.isSpend(it) }}×")
            }
            val top = totals.first().first
            val where = if (query.subject is CopilotSubject.CategorySubject) scopeText else range
            return CopilotAnswer(say("copilot_a_top_merchants", "Where your money went %1\$s: %2\$s.", where, list(lines)), drill(extraQuery = top))
        }

        fun biggestExpense(): CopilotAnswer {
            val best = scope().filter { LedgerMath.isSpend(it) }
                .mapNotNull { tx -> value(tx)?.let { tx to it } }
                .maxByOrNull { it.second }
                ?: return CopilotAnswer(say("copilot_a_no_purchases", "No purchases %1\$s.", scopeText))
            val (tx, amount) = best
            val day = Instant.ofEpochMilli(tx.timestampMillis).atZone(zone).toLocalDate()
            val shop = tx.merchant?.trim()?.takeIf { it.isNotEmpty() }
            val on = say.dates().short(day, today)
            val text = if (shop != null) {
                say("copilot_a_biggest_at", "Your biggest expense %1\$s was %2\$s at %3\$s on %4\$s.", scopeText, money(amount), shop, on)
            } else {
                say("copilot_a_biggest", "Your biggest expense %1\$s was %2\$s on %3\$s.", scopeText, money(amount), on)
            }
            return CopilotAnswer(
                text,
                ActivityDrillDown(from = day, to = day, query = tx.merchant?.trim().orEmpty()),
            )
        }

        fun compare(): CopilotAnswer {
            val (prevWindow, prevName) = previousWindow(query.window, today, query.rangeLabel)
            val prevLabel = CopilotRangeText.of(prevName, say)
            val current = spendOf(scope())
            val previous = spendOf(scope(prevWindow))
            val text = when {
                current <= 0.0 && previous <= 0.0 -> say("copilot_a_compare_none", "No spending %1\$s or %2\$s.", scopeText, prevLabel)
                previous <= 0.0 -> say("copilot_a_compare_new", "You spent %1\$s %2\$s, and nothing %3\$s.", money(current), scopeText, prevLabel)
                else -> {
                    val change = (current - previous) / previous * 100
                    when {
                        kotlin.math.abs(change) < 1.0 ->
                            say("copilot_a_compare_same", "You spent %1\$s %2\$s, about the same as the %3\$s %4\$s.", money(current), scopeText, money(previous), prevLabel)
                        change > 0 ->
                            say("copilot_a_compare_more", "You spent %1\$s %2\$s, %3\$s more than the %4\$s %5\$s.", money(current), scopeText, percent(change), money(previous), prevLabel)
                        else ->
                            say("copilot_a_compare_less", "You spent %1\$s %2\$s, %3\$s less than the %4\$s %5\$s.", money(current), scopeText, percent(-change), money(previous), prevLabel)
                    }
                }
            }
            return CopilotAnswer(text, drill())
        }

        fun savingsRate(): CopilotAnswer {
            val rows = scope()
            val income = LedgerMath.income(rows) { value(it) }
            val spent = spendOf(rows)
            val lead = range.replaceFirstChar { it.titlecase(Locale.ENGLISH) }
            val text = when {
                income <= 0.0 -> say("copilot_a_rate_no_income", "No money received %1\$s, so there's no savings rate yet; you spent %2\$s.", range, money(spent))
                spent <= income -> {
                    val kept = income - spent
                    say("copilot_a_rate_kept", "%1\$s, you received %2\$s and spent %3\$s: you kept %4\$s (%5\$s).", lead, money(income), money(spent), percent(kept / income * 100), money(kept))
                }
                else -> say("copilot_a_rate_over", "%1\$s, you spent %2\$s, %3\$s more than the %4\$s you received.", lead, money(spent), money(spent - income), money(income))
            }
            return CopilotAnswer(text, drill())
        }

        fun count(): CopilotAnswer {
            val n = scope().count { LedgerMath.isSpend(it) }
            val text = when (n) {
                0 -> say("copilot_a_no_purchases", "No purchases %1\$s.", scopeText)
                1 -> say("copilot_a_count_one", "You made 1 purchase %1\$s.", scopeText)
                else -> say("copilot_a_count_many", "You made %1\$s purchases %2\$s.", n.toString(), scopeText)
            }
            return CopilotAnswer(text, drill())
        }

        fun averagePerDay(): CopilotAnswer {
            val end = minOf(query.window.end, today)
            // "All time" starts in 1970; dividing by those days gives a
            // meaningless average. Count from the first day the ledger has.
            val firstDay = all.minOfOrNull { it.timestampMillis }
                ?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
            val start = if (firstDay != null && firstDay.isAfter(query.window.start)) firstDay else query.window.start
            val days = if (end.isBefore(start)) 0L else ChronoUnit.DAYS.between(start, end) + 1
            val total = spendOf(scope())
            if (days <= 0L || total <= 0.0) return CopilotAnswer(say("copilot_a_nothing_spent_yet", "Nothing spent %1\$s yet.", scopeText), drill())
            val avg = total / days
            return CopilotAnswer(
                if (days == 1L) {
                    say("copilot_a_average_one", "You spent %1\$s a day on average %2\$s (%3\$s over 1 day).", money(avg), scopeText, money(total))
                } else {
                    say("copilot_a_average_many", "You spent %1\$s a day on average %2\$s (%3\$s over %4\$s days).", money(avg), scopeText, money(total), days.toString())
                },
                drill(),
            )
        }

        fun unconvertedNote(): String? {
            if (missing.isEmpty()) return null
            val parts = missing.entries.map { (code, n) ->
                if (n == 1) say("copilot_a_missing_one", "1 %1\$s transaction", code) else say("copilot_a_missing_many", "%1\$s %2\$s transactions", n.toString(), code)
            }.reduce { a, b -> say("list_and", "%1\$s and %2\$s", a, b) }
            return say("copilot_a_not_counted", "Not counted: %1\$s (no exchange rate yet).", parts)
        }
    }

    // --------------------------------------------------------------- helpers

    private const val TOP_N = 3
    private const val UNCATEGORIZED = "Uncategorized"

    fun defaultMoney(currencyCode: String, amount: Double): String =
        "${currencyCode.uppercase()} " + String.format(Locale.US, "%,.2f", amount)

    private fun percent(value: Double): String = String.format(Locale.US, "%.0f%%", value)

    private fun monthName(day: LocalDate, today: LocalDate): String {
        val name = day.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        return if (day.year == today.year) name else "$name ${day.year}"
    }
}

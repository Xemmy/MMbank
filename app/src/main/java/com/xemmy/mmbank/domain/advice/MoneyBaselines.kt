package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.Transaction
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** One complete calendar month of the user's money, in the base currency. */
data class MonthFlow(
    val month: YearMonth,
    val income: Double,
    val spend: Double,
    val need: Double,
    val want: Double,
    /** Spend in a category with no needs/wants kind, or none at all. */
    val unclassified: Double,
) {
    val net: Double get() = income - spend
}

/**
 * What a normal month looks like, from the last few *complete* months (the month in progress
 * would pull every figure down). Medians, not averages, so one bonus or one big purchase
 * does not move them. Pure and JVM-testable.
 */
data class MoneyBaselines(
    /** Oldest first; empty without a complete month of history. */
    val months: List<MonthFlow>,
    /** How many complete months the figures rest on (at most the window asked for). */
    val monthsOfHistory: Int,
    val medianIncome: Double,
    val medianSpend: Double,
    val medianNeed: Double,
    val medianWant: Double,
    val medianUnclassified: Double,
    /** Rows that count toward spending or income but had no exchange rate, so were left out. */
    val unconvertedRows: Int,
) {
    /** Income minus spend in a typical month; negative when spending usually beats income. */
    val medianSurplus: Double get() = medianIncome - medianSpend

    /** Share of income kept, or null without income. */
    val savingsRate: Double? get() = if (medianIncome > 0.0) medianSurplus / medianIncome else null

    companion object {
        const val DEFAULT_WINDOW_MONTHS = 6

        val EMPTY = MoneyBaselines(emptyList(), 0, 0.0, 0.0, 0.0, 0.0, 0.0, 0)

        /**
         * The window is the last [window] complete months before [today]'s month, but no earlier
         * than the month of the first row that counts. [explicit] holds the kinds the user set (by default
         * read off [categories]).
         */
        fun compute(
            transactions: List<Transaction>,
            categories: List<Category>,
            toBase: (Transaction) -> Double?,
            today: LocalDate,
            zone: ZoneId = ZoneId.systemDefault(),
            window: Int = DEFAULT_WINDOW_MONTHS,
            explicit: Map<Long, SpendKind> = categories.mapNotNull { c -> c.spendKind?.let { c.id to it } }.toMap(),
        ): MoneyBaselines {
            val byId = categories.associateBy { it.id }
            val counting = transactions.filter { LedgerMath.spendSign(it) != 0 || LedgerMath.isIncome(it) }
            if (counting.isEmpty()) return EMPTY

            fun monthOf(tx: Transaction): YearMonth =
                YearMonth.from(Instant.ofEpochMilli(tx.timestampMillis).atZone(zone))

            val lastComplete = YearMonth.from(today).minusMonths(1)
            val first = counting.minOf { monthOf(it) }
            if (first.isAfter(lastComplete)) return EMPTY
            val available = (lastComplete.year * 12 + lastComplete.monthValue) - (first.year * 12 + first.monthValue) + 1
            val count = minOf(window, available)
            val start = lastComplete.minusMonths((count - 1).toLong())

            var unconverted = 0
            val perMonth = HashMap<YearMonth, DoubleArray>() // income, spend, need, want, unclassified
            counting.forEach { tx ->
                val month = monthOf(tx)
                if (month.isBefore(start) || month.isAfter(lastComplete)) return@forEach
                val value = toBase(tx)
                if (value == null) {
                    unconverted++
                    return@forEach
                }
                val acc = perMonth.getOrPut(month) { DoubleArray(5) }
                if (LedgerMath.isIncome(tx)) {
                    acc[0] += value
                } else {
                    val signed = LedgerMath.spendSign(tx) * value
                    acc[1] += signed
                    val kind = tx.categoryId?.let { id -> SpendKindResolver.resolve(byId[id], byId, explicit) }
                    when (kind) {
                        SpendKind.NEED -> acc[2] += signed
                        SpendKind.WANT -> acc[3] += signed
                        null -> acc[4] += signed
                    }
                }
            }

            val months = (0 until count).map { i ->
                val m = start.plusMonths(i.toLong())
                val a = perMonth[m] ?: DoubleArray(5)
                MonthFlow(m, a[0], a[1], a[2], a[3], a[4])
            }
            return MoneyBaselines(
                months = months,
                monthsOfHistory = count,
                medianIncome = median(months.map { it.income }),
                medianSpend = median(months.map { it.spend }),
                medianNeed = median(months.map { it.need }),
                medianWant = median(months.map { it.want }),
                medianUnclassified = median(months.map { it.unclassified }),
                unconvertedRows = unconverted,
            )
        }

        /** Middle value; the mean of the two middle values for an even count; 0 when empty. */
        fun median(values: List<Double>): Double {
            if (values.isEmpty()) return 0.0
            val sorted = values.sorted()
            val mid = sorted.size / 2
            return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
        }
    }
}

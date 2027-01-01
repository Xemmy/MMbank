package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.domain.model.Transaction
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * How this month's spending compares with a typical month at the same point: spent so far,
 * what the same days cost in the months before, and a typical whole month. Comparing the same
 * days (not a straight-line guess) keeps early rent or fees from looking like overspending.
 */
data class MonthPace(
    val dayOfMonth: Int,
    val spentSoFar: Double,
    /** Median spend through the same day of month over the earlier complete months. */
    val typicalSoFar: Double,
    /** Median spend of a whole month over the same months. */
    val typicalMonth: Double,
    val monthsCompared: Int,
) {
    /** If the rest of the month is typical: today's spend plus what a typical month still adds. */
    val projectedMonth: Double get() = spentSoFar + Math.max(0.0, typicalMonth - typicalSoFar)

    companion object {
        const val WINDOW_MONTHS = 6
        const val MIN_MONTHS = 3

        /** Null when there is too little history (fewer than [MIN_MONTHS] earlier months with spending). */
        fun compute(
            transactions: List<Transaction>,
            toBase: (Transaction) -> Double?,
            today: LocalDate,
            zone: ZoneId,
        ): MonthPace? {
            val current = YearMonth.from(today)
            val oldest = current.minusMonths(WINDOW_MONTHS.toLong())
            val day = today.dayOfMonth
            val spentSoFar = DoubleArray(1)
            val throughDay = HashMap<YearMonth, Double>()
            val wholeMonth = HashMap<YearMonth, Double>()
            transactions.forEach { tx ->
                val sign = LedgerMath.spendSign(tx)
                if (sign == 0) return@forEach
                val date = Instant.ofEpochMilli(tx.timestampMillis).atZone(zone).toLocalDate()
                val month = YearMonth.from(date)
                if (month.isBefore(oldest) || month.isAfter(current)) return@forEach
                val value = toBase(tx) ?: return@forEach
                val signed = sign * value
                if (month == current) {
                    if (date.dayOfMonth <= day) spentSoFar[0] += signed
                    return@forEach
                }
                wholeMonth.merge(month, signed, Double::plus)
                if (date.dayOfMonth <= day) throughDay.merge(month, signed, Double::plus)
            }
            val months = wholeMonth.keys.sorted()
            if (months.size < MIN_MONTHS) return null
            return MonthPace(
                dayOfMonth = day,
                spentSoFar = spentSoFar[0],
                typicalSoFar = MoneyBaselines.median(months.map { throughDay[it] ?: 0.0 }),
                typicalMonth = MoneyBaselines.median(months.map { wholeMonth.getValue(it) }),
                monthsCompared = months.size,
            )
        }
    }
}

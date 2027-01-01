package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.domain.model.Transaction
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * A weekday that costs clearly more than the others (Money coach H5): "Fridays cost you about AED 180 more".
 * It compares the median day of each weekday over the last 13 weeks with the median of every other day.
 * Days with no spending count as zero. Medians mean one big purchase doesn't make a pattern. Pure.
 */
object WeekdayPattern {

    const val WINDOW_DAYS = 91
    const val MIN_WEEKS = 8
    const val RATIO = 1.5

    /** In the base currency: a few dirhams' difference is not worth a card. */
    const val MIN_EXTRA = 50.0

    data class Result(
        val day: DayOfWeek,
        /** The median spend on that weekday. */
        val dayMedian: Double,
        /** The median spend on every other day. */
        val otherMedian: Double,
        /** Whole weeks the medians rest on. */
        val weeks: Int,
    ) {
        val extra: Double get() = dayMedian - otherMedian
    }

    /**
     * The window is the [WINDOW_DAYS] days before [today], or fewer, starting from the first spending row.
     * Today is left out because it isn't over. Null with less than [MIN_WEEKS] weeks, or when no weekday
     * is at least [RATIO] times the others and [MIN_EXTRA] above them.
     */
    fun of(
        transactions: List<Transaction>,
        toBase: (Transaction) -> Double?,
        today: LocalDate,
        zone: ZoneId,
    ): Result? {
        val spending = transactions.filter { LedgerMath.affectsSpend(it) }
        fun dayOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
        val first = spending.minOfOrNull { it.timestampMillis }?.let { dayOf(it) } ?: return null
        val windowStart = today.minusDays(WINDOW_DAYS.toLong())
        val start = if (first.isAfter(windowStart)) first else windowStart
        val days = ChronoUnit.DAYS.between(start, today).toInt()
        if (days < MIN_WEEKS * 7) return null

        val perDay = HashMap<LocalDate, Double>()
        spending.forEach { tx ->
            val day = dayOf(tx.timestampMillis)
            if (day.isBefore(start) || !day.isBefore(today)) return@forEach
            val value = toBase(tx) ?: return@forEach
            perDay[day] = (perDay[day] ?: 0.0) + LedgerMath.spendSign(tx) * value
        }
        val byWeekday: Map<DayOfWeek, List<Double>> = (0 until days)
            .map { start.plusDays(it.toLong()) }
            .groupBy({ it.dayOfWeek }, { perDay[it] ?: 0.0 })
        // Monday first, so a tie always picks the same day.
        val top = DayOfWeek.entries
            .mapNotNull { d -> byWeekday[d]?.let { d to MoneyBaselines.median(it) } }
            .maxByOrNull { it.second } ?: return null
        val otherMedian = MoneyBaselines.median(byWeekday.filterKeys { it != top.first }.values.flatten())
        if (top.second < RATIO * otherMedian || top.second - otherMedian < MIN_EXTRA) return null
        return Result(top.first, top.second, otherMedian, days / 7)
    }
}

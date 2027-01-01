package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.ledger.CaptureAlertGate
import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.domain.model.Transaction
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * The opt-in "big spending day" alert (Money coach H5). It compares today's spending with the
 * user's own daily average over the last year, and fires when today is more than twice that.
 * Pure. The app runs it after a live capture and posts it at most once a day.
 */
object SpendAlert {

    const val RATIO = 2.0

    /** Too little history makes the average meaningless: wait until there are this many days before today. */
    const val MIN_HISTORY_DAYS = 60
    const val WINDOW_DAYS = 365

    data class Day(
        val today: LocalDate,
        /** Net spending today (refunds count against it), in the base currency. */
        val spentToday: Double,
        /** Net spending per day over the days before today (at most [WINDOW_DAYS]); 0 without history. */
        val dailyAverage: Double,
        /** Days the average rests on: from the first spending row (or the window start) up to yesterday. */
        val historyDays: Int,
    )

    /** This row may trigger the check: the switch is on, and it is a purchase that was just captured from a bank message. */
    fun checks(tx: Transaction, nowMillis: Long, enabled: Boolean): Boolean =
        enabled && LedgerMath.isSpend(tx) && CaptureAlertGate.isLiveAndFresh(tx, nowMillis)

    /** Today's spending and the daily average before it. Rows with no exchange rate are left out, not read as zero. */
    fun measure(
        transactions: List<Transaction>,
        toBase: (Transaction) -> Double?,
        today: LocalDate,
        zone: ZoneId,
    ): Day {
        val spending = transactions.filter { LedgerMath.affectsSpend(it) }
        fun dayOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
        val windowStart = today.minusDays(WINDOW_DAYS.toLong())
        val first = spending.minOfOrNull { it.timestampMillis }?.let { dayOf(it) }
        val start = when {
            first == null || first.isAfter(today) -> today
            first.isAfter(windowStart) -> first
            else -> windowStart
        }
        val historyDays = ChronoUnit.DAYS.between(start, today).toInt()
        var before = 0.0
        var spentToday = 0.0
        spending.forEach { tx ->
            val day = dayOf(tx.timestampMillis)
            if (day.isBefore(start) || day.isAfter(today)) return@forEach
            val value = toBase(tx) ?: return@forEach
            val signed = LedgerMath.spendSign(tx) * value
            if (day == today) spentToday += signed else before += signed
        }
        return Day(today, spentToday, if (historyDays > 0) before / historyDays else 0.0, historyDays)
    }

    /** Enough history, a real average, today above [RATIO] times it, and nothing sent yet today. */
    fun shouldAlert(day: Day, alreadySentToday: Boolean): Boolean =
        !alreadySentToday &&
            day.historyDays >= MIN_HISTORY_DAYS &&
            day.dailyAverage > 0.0 &&
            day.spentToday > RATIO * day.dailyAverage

    /** The notification's title and body, with the money formatting supplied by the caller. */
    fun message(day: Day, money: (Double) -> String): Pair<String, String> =
        "Big spending day" to
            "You've spent ${money(day.spentToday)} today, more than twice your usual ${money(day.dailyAverage)} a day."
}

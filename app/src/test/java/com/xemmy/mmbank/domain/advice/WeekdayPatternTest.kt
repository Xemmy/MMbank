package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeekdayPatternTest {

    /** A Friday. The 13-week window is Fri 18 Sep .. Thu 17 Dec: each weekday exactly 13 times. */
    private val today = LocalDate.of(2026, 12, 18)
    private val toBase: (Transaction) -> Double? = { if (it.currencyCode == "AED") it.amount.toDouble() else null }

    private fun spend(date: LocalDate, amount: Double, currency: String = "AED", kind: TransactionKind = TransactionKind.SPEND) =
        Transaction(
            amount = BigDecimal.valueOf(amount),
            currencyCode = currency,
            direction = if (kind == TransactionKind.REFUND) TransactionDirection.CREDIT else TransactionDirection.DEBIT,
            source = TransactionSource.MANUAL,
            timestampMillis = date.atTime(12, 0).atZone(UTC).toInstant().toEpochMilli(),
            kind = kind,
        )

    /** One row a day from [from] to yesterday, [friday] on Fridays and [other] on the rest (0 = no row). */
    private fun daily(from: LocalDate, other: Double, friday: Double, currency: String = "AED"): List<Transaction> =
        generateSequence(from) { it.plusDays(1) }
            .takeWhile { it.isBefore(today) }
            .mapNotNull { d ->
                val amount = if (d.dayOfWeek == DayOfWeek.FRIDAY) friday else other
                if (amount > 0.0) spend(d, amount, currency) else null
            }
            .toList()

    private fun of(txs: List<Transaction>) = WeekdayPattern.of(txs, toBase, today, UTC)

    @Test
    fun `fridays that cost three times the other days are found`() {
        val r = of(daily(LocalDate.of(2026, 9, 1), other = 100.0, friday = 300.0))!!
        assertEquals(DayOfWeek.FRIDAY, r.day)
        assertEquals(300.0, r.dayMedian, 0.001)
        assertEquals(100.0, r.otherMedian, 0.001)
        assertEquals(200.0, r.extra, 0.001)
        assertEquals(13, r.weeks)
    }

    @Test
    fun `today is left out because it is not over`() {
        val history = daily(LocalDate.of(2026, 9, 1), other = 100.0, friday = 100.0)
        assertNull(of(history + spend(today, 5_000.0)))
    }

    @Test
    fun `one big purchase on a friday is not a pattern`() {
        val history = daily(LocalDate.of(2026, 9, 1), other = 100.0, friday = 100.0)
        assertNull(of(history + spend(LocalDate.of(2026, 11, 20), 5_000.0)))
    }

    @Test
    fun `days with no spending count as zero`() {
        val r = of(daily(LocalDate.of(2026, 9, 1), other = 0.0, friday = 300.0))!!
        assertEquals(DayOfWeek.FRIDAY, r.day)
        assertEquals(0.0, r.otherMedian, 0.001)
        assertEquals(300.0, r.extra, 0.001)
    }

    @Test
    fun `eight weeks of history is enough, a day less is not`() {
        // Fri 23 Oct .. Thu 17 Dec is exactly 56 days.
        val r = of(daily(LocalDate.of(2026, 10, 23), other = 100.0, friday = 300.0))!!
        assertEquals(8, r.weeks)
        assertNull(of(daily(LocalDate.of(2026, 10, 24), other = 100.0, friday = 300.0)))
    }

    @Test
    fun `a small difference is not worth a card`() {
        // 60 is three times 20, but only 40 more.
        assertNull(of(daily(LocalDate.of(2026, 9, 1), other = 20.0, friday = 60.0)))
        // 140 is 40 more than 100, but not 1.5 times it.
        assertNull(of(daily(LocalDate.of(2026, 9, 1), other = 100.0, friday = 140.0)))
    }

    @Test
    fun `refunds count against the day`() {
        val history = daily(LocalDate.of(2026, 9, 1), other = 100.0, friday = 300.0)
        // Every Friday nets to 100, like the other days.
        val refunds = generateSequence(LocalDate.of(2026, 9, 1)) { it.plusDays(1) }
            .takeWhile { it.isBefore(today) }
            .filter { it.dayOfWeek == DayOfWeek.FRIDAY }
            .map { spend(it, 200.0, kind = TransactionKind.REFUND) }
            .toList()
        assertNull(of(history + refunds))
    }

    @Test
    fun `rows with no exchange rate are left out`() {
        val aed = daily(LocalDate.of(2026, 9, 1), other = 100.0, friday = 0.0)
        val usdFridays = daily(LocalDate.of(2026, 9, 1), other = 0.0, friday = 300.0, currency = "USD")
        assertNull(of(aed + usdFridays))
    }

    @Test
    fun `no spending, no pattern`() {
        assertNull(of(emptyList()))
    }
}

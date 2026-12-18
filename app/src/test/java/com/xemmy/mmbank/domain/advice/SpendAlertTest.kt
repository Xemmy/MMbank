package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpendAlertTest {

    private val today = LocalDate.of(2026, 12, 18)
    private val now = today.atTime(18, 0).atZone(UTC).toInstant().toEpochMilli()
    private val toBase: (Transaction) -> Double? = { if (it.currencyCode == "AED") it.amount.toDouble() else null }

    private fun tx(
        date: LocalDate,
        amount: String,
        kind: TransactionKind = TransactionKind.SPEND,
        currency: String = "AED",
        source: TransactionSource = TransactionSource.MANUAL,
    ) = Transaction(
        amount = BigDecimal(amount),
        currencyCode = currency,
        direction = if (kind == TransactionKind.REFUND || kind == TransactionKind.INCOME) TransactionDirection.CREDIT else TransactionDirection.DEBIT,
        source = source,
        timestampMillis = date.atTime(12, 0).atZone(UTC).toInstant().toEpochMilli(),
        kind = kind,
    )

    /** AED 100 on each of the [days] days before today. */
    private fun history(days: Int): List<Transaction> = (1..days).map { tx(today.minusDays(it.toLong()), "100") }

    private fun measure(txs: List<Transaction>) = SpendAlert.measure(txs, toBase, today, UTC)

    @Test
    fun `today against the daily average of the days before`() {
        val day = measure(history(100) + tx(today, "250"))
        assertEquals(250.0, day.spentToday, 0.001)
        assertEquals(100.0, day.dailyAverage, 0.001)
        assertEquals(100, day.historyDays)
        assertTrue(SpendAlert.shouldAlert(day, alreadySentToday = false))
    }

    @Test
    fun `under twice the average, or already sent today, stays quiet`() {
        assertFalse(SpendAlert.shouldAlert(measure(history(100) + tx(today, "150")), alreadySentToday = false))
        assertFalse(SpendAlert.shouldAlert(measure(history(100) + tx(today, "200")), alreadySentToday = false))
        assertFalse(SpendAlert.shouldAlert(measure(history(100) + tx(today, "250")), alreadySentToday = true))
    }

    @Test
    fun `too little history stays quiet`() {
        val day = measure(history(30) + tx(today, "1000"))
        assertEquals(30, day.historyDays)
        assertFalse(SpendAlert.shouldAlert(day, alreadySentToday = false))
        assertFalse(SpendAlert.shouldAlert(measure(listOf(tx(today, "1000"))), alreadySentToday = false))
    }

    @Test
    fun `the average looks back one year at most`() {
        val day = measure(history(500) + tx(today, "250"))
        assertEquals(365, day.historyDays)
        assertEquals(100.0, day.dailyAverage, 0.001)
    }

    @Test
    fun `refunds count against today, income and unconverted rows do not count`() {
        val day = measure(
            history(100) + tx(today, "250") + tx(today, "100", kind = TransactionKind.REFUND) +
                tx(today, "5000", kind = TransactionKind.INCOME) + tx(today, "900", currency = "USD"),
        )
        assertEquals(150.0, day.spentToday, 0.001)
        assertFalse(SpendAlert.shouldAlert(day, alreadySentToday = false))
    }

    @Test
    fun `only a purchase just captured from a bank message triggers the check`() {
        val live = tx(today, "50", source = TransactionSource.SMS)
        assertTrue(SpendAlert.checks(live, now, enabled = true))
        assertFalse(SpendAlert.checks(live, now, enabled = false))
        assertFalse(SpendAlert.checks(tx(today, "50"), now, enabled = true)) // typed in by hand
        assertFalse(SpendAlert.checks(tx(today.minusDays(3), "50", source = TransactionSource.SMS), now, enabled = true)) // old message
        assertFalse(SpendAlert.checks(tx(today, "50", kind = TransactionKind.REFUND, source = TransactionSource.SMS), now, enabled = true))
    }

    @Test
    fun `the message names today and the usual day`() {
        val day = SpendAlert.Day(today, spentToday = 1250.0, dailyAverage = 180.0, historyDays = 200)
        val (title, body) = SpendAlert.message(day) { "AED " + String.format(Locale.US, "%,.0f", it) }
        assertEquals("Big spending day", title)
        assertEquals("You've spent AED 1,250 today, more than twice your usual AED 180 a day.", body)
    }
}

package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.intelligence.UpcomingPayments
import com.xemmy.mmbank.domain.intelligence.UpcomingPayments.Kind
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class CommittedOutflowsTest {

    private val today = LocalDate.of(2026, 12, 8)

    private fun item(kind: Kind, amount: String?, days: Long, currency: String = "AED") = UpcomingPayments.Item(
        kind, kind.name, amount?.let { BigDecimal(it) }, currency, today.plusDays(days), days,
    )

    private val toBase: (BigDecimal, String) -> Double? = { amount, currency ->
        when (currency) {
            "AED" -> amount.toDouble()
            "USD" -> amount.toDouble() * 3.67
            else -> null
        }
    }

    @Test
    fun `everything due inside the window counts, overdue included, later does not`() {
        val items = listOf(
            item(Kind.BILL, "300", 3),
            item(Kind.CARD, "1200", -2),
            item(Kind.LOAN, "2500", 10),
            item(Kind.PAY_LATER, "100", 20),
        )
        val t = CommittedOutflows.dueWithin(items, 10, toBase)
        assertEquals(4_000.0, t.amount, 0.001)
        assertEquals(0, t.unconverted)
        assertEquals(1_500.0, CommittedOutflows.dueWithin(items, 9, toBase).amount, 0.001)
        assertEquals(4_100.0, CommittedOutflows.dueWithin(items, 30, toBase).amount, 0.001)
    }

    @Test
    fun `other currencies convert, and a currency without a rate is counted, not summed`() {
        val items = listOf(
            item(Kind.SUBSCRIPTION, "10", 2, currency = "USD"),
            item(Kind.BILL, "50", 2, currency = "XYZ"),
            item(Kind.BILL, "100", 2),
        )
        val t = CommittedOutflows.dueWithin(items, 5, toBase)
        assertEquals(136.7, t.amount, 0.001)
        assertEquals(1, t.unconverted)
    }

    @Test
    fun `an item with no known amount adds nothing`() {
        val t = CommittedOutflows.dueWithin(listOf(item(Kind.CARD, null, 1)), 5, toBase)
        assertEquals(0.0, t.amount, 0.0)
        assertEquals(0, t.unconverted)
    }
}

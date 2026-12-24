package com.xemmy.mmbank.ui.screens.subscriptions

import com.xemmy.mmbank.domain.advice.MonthlyClose
import com.xemmy.mmbank.domain.intelligence.SubscriptionRadarEngine
import com.xemmy.mmbank.domain.model.Subscription
import com.xemmy.mmbank.domain.model.SubscriptionCadence
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.repository.RescanCounts
import java.math.BigDecimal
import java.time.YearMonth
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the Subscriptions list and a subscription's own page say. */
class SubscriptionTextTest {

    private val row = Subscription(
        merchant = "Netflix", averageAmount = BigDecimal("39.99"), currencyCode = "AED", cadence = SubscriptionCadence.MONTHLY,
        nextDueDateMillis = 0, lastSeenMillis = 0, occurrenceCount = 2,
    )

    private fun charge(amount: String, currency: String = "AED") = Transaction(
        amount = BigDecimal(amount), currencyCode = currency, direction = TransactionDirection.DEBIT, merchant = "Netflix",
        source = TransactionSource.SMS, timestampMillis = 0,
    )

    @Test
    fun `paid so far adds the charges, and says nothing across currencies`() {
        assertEquals(BigDecimal("75.98"), paidSoFar(row, listOf(charge("39.99"), charge("35.99", "aed"))))
        assertNull(paidSoFar(row, emptyList()))
        assertNull(paidSoFar(row, listOf(charge("39.99"), charge("10", "USD"))))
    }

    @Test
    fun `a scan says what it changed`() {
        assertEquals("Nothing changed", scanMessage(RescanCounts(0, 0, 0)))
        assertEquals("Found 2 new · 1 removed", scanMessage(RescanCounts(created = 2, updated = 0, removed = 1)))
    }

    @Test
    fun `the reason a merchant is not listed is in plain words`() {
        assertEquals("Detected as a subscription", verdictLabel(SubscriptionRadarEngine.Outcome.Detected))
        assertEquals(
            "Too few charges: 1 charge",
            verdictLabel(SubscriptionRadarEngine.Outcome.Rejected(SubscriptionRadarEngine.Reason.TOO_FEW, "1 charge")),
        )
    }

    @Test
    fun `an ended subscription does not keep the month open`() {
        val nov = YearMonth.of(2026, 11)
        assertEquals(1, MonthlyClose.subscriptionsOpen(listOf(row), nov, ZoneOffset.UTC))
        assertEquals(0, MonthlyClose.subscriptionsOpen(listOf(row.copy(endedAtMillis = 1L)), nov, ZoneOffset.UTC))
    }
}

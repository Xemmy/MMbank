package com.xemmy.mmbank.domain.notify

import com.xemmy.mmbank.domain.intelligence.UpcomingPayments
import com.xemmy.mmbank.domain.intelligence.UpcomingPayments.Kind
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import com.xemmy.mmbank.util.AlertMoney
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentReminderTextTest {

    private val today = LocalDate.of(2026, 12, 24)
    private val shown = AlertMoney(hidden = false)

    private fun item(kind: Kind, name: String, inDays: Long, amount: String? = "4000") =
        UpcomingPayments.Item(kind, name, amount?.let(::BigDecimal), "AED", today.plusDays(inDays), inDays, sourceId = 1)

    private fun title(kind: Kind, name: String, inDays: Long) = PaymentReminderText.title(item(kind, name, inDays))

    @Test
    fun `a bill says when it is due`() {
        assertEquals("Rent due in 3 days", title(Kind.BILL, "Rent", 3))
        assertEquals("Rent due tomorrow", title(Kind.BILL, "Rent", 1))
        assertEquals("Rent due today", title(Kind.BILL, "Rent", 0))
        assertEquals("Rent was due 1 day ago", title(Kind.BILL, "Rent", -1))
        assertEquals("Rent was due 5 days ago", title(Kind.BILL, "Rent", -5))
    }

    @Test
    fun `a card or loan is named with its payment`() {
        assertEquals("Visa payment due in 2 days", title(Kind.CARD, "Visa", 2))
        assertEquals("Visa payment was due 2 days ago", title(Kind.CARD, "Visa", -2))
        assertEquals("Car loan payment due today", title(Kind.LOAN, "Car loan", 0))
    }

    @Test
    fun `a Pay Later payment says which one of how many`() {
        val noon = item(Kind.PAY_LATER, "Noon", 1).copy(installment = 3, installmentCount = 4, installmentId = 30)
        assertEquals("Noon payment 3 of 4 due tomorrow", PaymentReminderText.title(noon))
        assertEquals("Noon payment due tomorrow", title(Kind.PAY_LATER, "Noon", 1))
    }

    @Test
    fun `a subscription renews`() {
        assertEquals("Netflix renews in 2 days", title(Kind.SUBSCRIPTION, "Netflix", 2))
        assertEquals("Netflix renews tomorrow", title(Kind.SUBSCRIPTION, "Netflix", 1))
        assertEquals("Netflix renews today", title(Kind.SUBSCRIPTION, "Netflix", 0))
    }

    @Test
    fun `the line under it has the date and the amount, once each`() {
        assertEquals("25 Dec · 4,000.00 AED", PaymentReminderText.text(item(Kind.BILL, "Rent", 1), today, shown))
        assertEquals("25 Dec", PaymentReminderText.text(item(Kind.BILL, "Phone", 1, amount = null), today, shown))
        val netflix = item(Kind.SUBSCRIPTION, "Netflix", 2, amount = "56").copy(previousAmount = BigDecimal("39"))
        assertEquals("26 Dec · 56.00 AED · was 39.00 AED", PaymentReminderText.text(netflix, today, shown))
    }

    @Test fun noFigureIsNamedWhileBalancesAreHidden() {
        val netflix = item(Kind.SUBSCRIPTION, "Netflix", 2, amount = "56").copy(previousAmount = BigDecimal("39"))
        val text = PaymentReminderText.text(netflix, today, AlertMoney(hidden = true))
        assertTrue(text, text.startsWith("26 Dec") && !text.contains("56") && !text.contains("39"))
    }
}

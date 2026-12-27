package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.account.CardPaymentReminders
import com.xemmy.mmbank.domain.account.CreditCardStatusCalculator
import com.xemmy.mmbank.domain.intelligence.UpcomingPayments.Kind
import com.xemmy.mmbank.domain.intelligence.UpcomingPayments.Section
import com.xemmy.mmbank.domain.model.Bill
import com.xemmy.mmbank.domain.model.PayLaterInstallment
import com.xemmy.mmbank.domain.model.PayLaterPlan
import com.xemmy.mmbank.domain.model.Subscription
import com.xemmy.mmbank.domain.paylater.PayLaterSummary
import com.xemmy.mmbank.domain.model.SubscriptionCadence
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpcomingPaymentsTest {

    private val utc = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 11, 12)

    private fun millis(d: LocalDate) = d.atTime(12, 0).atZone(utc).toInstant().toEpochMilli()

    private fun bill(name: String, inDays: Long, amount: String = "100", currency: String = "AED") = Bill(
        name = name, amount = BigDecimal(amount), currencyCode = currency,
        nextDueDateMillis = millis(today.plusDays(inDays)), createdAt = 0,
    )

    private fun sub(name: String, inDays: Long, amount: String = "30") = Subscription(
        merchant = name, averageAmount = BigDecimal(amount), currencyCode = "AED", cadence = SubscriptionCadence.MONTHLY,
        nextDueDateMillis = millis(today.plusDays(inDays)), lastSeenMillis = 0, occurrenceCount = 3,
    )

    private fun card(name: String, inDays: Long?, due: String = "500") = CardPaymentReminders.CardReminder(
        accountId = 1, accountName = name, currencyCode = "AED",
        status = CreditCardStatusCalculator.CardStatus(
            outstanding = BigDecimal(due), creditLimit = null, available = null, utilisation = null, cycleStart = null,
            statementBalance = BigDecimal(due), paidSinceStatement = BigDecimal.ZERO, amountDue = BigDecimal(due),
            dueDate = inDays?.let { today.plusDays(it) }, daysUntilDue = inDays, spentThisCycle = BigDecimal.ZERO,
            status = CreditCardStatusCalculator.Status.DUE, estimated = false,
        ),
    )

    private fun build(
        bills: List<Bill> = emptyList(), subs: List<Subscription> = emptyList(), cards: List<CardPaymentReminders.CardReminder> = emptyList(),
        horizon: Long = UpcomingPayments.DEFAULT_HORIZON_DAYS,
    ) = UpcomingPayments.build(bills, subs, cards, today, utc, horizon)

    @Test
    fun `bills, subscriptions and card dues merge into one list in date order`() {
        val items = build(listOf(bill("Rent", 9)), listOf(sub("Netflix", 3)), listOf(card("Visa", 20)))
        assertEquals(listOf("Netflix", "Rent", "Visa"), items.map { it.name })
        assertEquals(listOf(Kind.SUBSCRIPTION, Kind.BILL, Kind.CARD), items.map { it.kind })
        assertEquals(listOf(3L, 9L, 20L), items.map { it.daysUntil })
    }

    @Test
    fun `an overdue bill comes first and is marked overdue`() {
        val items = build(listOf(bill("Rent", 5), bill("Phone", -4)))
        assertEquals("Phone", items.first().name)
        assertEquals(Section.OVERDUE, UpcomingPayments.sectionOf(items.first()))
    }

    @Test
    fun `a subscription that stopped long ago is left out, a just-late one is kept`() {
        val items = build(subs = listOf(sub("Old", -30), sub("Late", -2)))
        assertEquals(listOf("Late"), items.map { it.name })
    }

    @Test
    fun `a subscription whose price changed carries the old price, unless it stands for two lines`() {
        val dearer = sub("Netflix", 3, amount = "56").copy(previousAmount = BigDecimal("39"))
        assertEquals(BigDecimal("39"), build(subs = listOf(dearer)).single().previousAmount)
        assertNull(build(subs = listOf(dearer.copy(lines = 2))).single().previousAmount)
        assertNull(build(subs = listOf(sub("Netflix", 3, amount = "56").copy(previousAmount = BigDecimal("56.00")))).single().previousAmount)
        assertNull(build(subs = listOf(sub("Netflix", 3))).single().previousAmount)
    }

    @Test
    fun `dismissed subscriptions never appear`() {
        assertTrue(build(subs = listOf(sub("X", 4).copy(dismissed = true))).isEmpty())
    }

    @Test
    fun `a card with nothing owed or no due date is left out, the amount due is used`() {
        val items = build(cards = listOf(card("A", 5, "0"), card("B", null), card("C", 6, "250")))
        assertEquals(listOf("C"), items.map { it.name })
        assertEquals(0, items.single().amount!!.compareTo(BigDecimal("250")))
    }

    @Test
    fun `anything beyond the horizon is not shown`() {
        val items = build(listOf(bill("Soon", 10), bill("Far", 90)), horizon = 60)
        assertEquals(listOf("Soon"), items.map { it.name })
    }

    @Test
    fun `sections split overdue, this week and later, skipping empty ones`() {
        val items = build(listOf(bill("Late", -1), bill("Today", 0), bill("Week", 7), bill("Next", 8)))
        val groups = UpcomingPayments.grouped(items)
        assertEquals(listOf(Section.OVERDUE, Section.THIS_WEEK, Section.LATER), groups.map { it.first })
        assertEquals(listOf("Today", "Week"), groups[1].second.map { it.name })
        assertEquals(listOf(Section.LATER), UpcomingPayments.grouped(build(listOf(bill("Next", 30)))).map { it.first })
    }

    @Test
    fun `due within sums per currency and never across them`() {
        val items = build(listOf(bill("A", 2, "100"), bill("B", 5, "50"), bill("C", 3, "20", "USD"), bill("D", 40, "999")))
        val total = UpcomingPayments.dueWithin(items, 7)
        assertEquals(0, total.getValue("AED").compareTo(BigDecimal("150")))
        assertEquals(0, total.getValue("USD").compareTo(BigDecimal("20")))
        assertEquals(setOf("AED", "USD"), total.keys)
    }

    @Test
    fun `ties on the same day order by kind then name`() {
        val items = build(listOf(bill("Zeta", 4), bill("Alpha", 4)), listOf(sub("Mid", 4)))
        assertEquals(listOf("Alpha", "Zeta", "Mid"), items.map { it.name })
    }

    @Test
    fun `nothing tracked means an empty list`() {
        assertTrue(build().isEmpty())
        assertTrue(UpcomingPayments.grouped(emptyList()).isEmpty())
    }

    private fun payLaterRow(number: Int, inDays: Long, paid: Boolean = false): PayLaterSummary.Row {
        val plan = PayLaterPlan(id = 1, merchant = "Carrefour", totalAmount = BigDecimal("327.32"), currencyCode = "aed", installmentCount = 4, createdAt = 0)
        val due = today.plusDays(inDays)
        return PayLaterSummary.Row(
            plan = plan,
            installment = PayLaterInstallment(
                planId = 1, number = number, amount = BigDecimal("81.83"), dueDateMillis = millis(due),
                paidAtMillis = if (paid) 1L else null,
            ),
            dueDate = due, daysUntil = inDays,
        )
    }

    @Test
    fun `pay later installments join the list named by their position, and paid ones are left out`() {
        val items = UpcomingPayments.build(
            emptyList(), emptyList(), emptyList(), today, utc, UpcomingPayments.DEFAULT_HORIZON_DAYS,
            payLater = listOf(payLaterRow(2, 9), payLaterRow(1, -2, paid = true)),
        )
        assertEquals(1, items.size)
        val item = items.single()
        assertEquals(Kind.PAY_LATER, item.kind)
        assertEquals("Carrefour", item.name)
        assertEquals(2, item.installment)
        assertEquals(4, item.installmentCount)
        assertEquals("AED", item.currencyCode)
        assertEquals(9L, item.daysUntil)
    }

    @Test
    fun `pay later respects the horizon like everything else`() {
        val items = UpcomingPayments.build(
            emptyList(), emptyList(), emptyList(), today, utc, 30L,
            payLater = listOf(payLaterRow(2, 9), payLaterRow(3, 40)),
        )
        assertEquals(listOf(2), items.map { it.installment })
    }

    @Test
    fun `loan instalments join the list, uppercased, and respect the horizon`() {
        val items = UpcomingPayments.build(
            emptyList(), emptyList(), emptyList(), today, utc, 30L,
            loans = listOf(
                UpcomingPayments.LoanDue("ADCB loan", BigDecimal("2500"), "aed", today.plusDays(4)),
                UpcomingPayments.LoanDue("Far loan", BigDecimal("900"), "AED", today.plusDays(45)),
            ),
        )
        assertEquals(1, items.size)
        val item = items.single()
        assertEquals(Kind.LOAN, item.kind)
        assertEquals("ADCB loan", item.name)
        assertEquals("AED", item.currencyCode)
        assertEquals(4L, item.daysUntil)
        assertEquals(BigDecimal("2500"), item.amount)
    }

    @Test
    fun `a loan payment found as a subscription is listed once, as the loan`() {
        fun loan(amount: String, currency: String = "AED") = UpcomingPayments.LoanDue("Car loan", BigDecimal(amount), currency, today.plusDays(4))
        fun names(subs: List<Subscription>, loans: List<UpcomingPayments.LoanDue>) =
            UpcomingPayments.build(emptyList(), subs, emptyList(), today, utc, loans = loans).map { it.kind to it.name }

        assertEquals(listOf(Kind.LOAN to "Car loan"), names(listOf(sub("Loan payment", 3, "2500")), listOf(loan("2500"))))
        // One loan explains one payment: a second one of the same size is still owed.
        assertEquals(
            listOf(Kind.SUBSCRIPTION to "Loan payment", Kind.LOAN to "Car loan"),
            names(listOf(sub("Loan payment", 3, "2500"), sub("Loan payment", 3, "2500")), listOf(loan("2500"))),
        )
        // No loan account, another amount, another currency, or not a loan at all: it stays.
        assertEquals(listOf(Kind.SUBSCRIPTION to "Loan payment"), names(listOf(sub("Loan payment", 3, "2500")), emptyList()))
        assertEquals(2, names(listOf(sub("Loan payment", 3, "2500")), listOf(loan("900"))).size)
        assertEquals(2, names(listOf(sub("Loan payment", 3, "2500")), listOf(loan("2500", "USD"))).size)
        assertEquals(2, names(listOf(sub("Gym", 3, "2500")), listOf(loan("2500"))).size)
    }

    @Test
    fun `a subscription that is also a bill is listed once, as the bill`() {
        fun kinds(bills: List<Bill>, subs: List<Subscription>) = build(bills, subs).map { it.kind }
        val monthly = com.xemmy.mmbank.domain.model.BillRecurrence.MONTHLY
        val netflixBill = bill("Netflix", 5, "56").copy(recurrence = monthly)
        assertEquals(listOf(Kind.BILL), kinds(listOf(netflixBill), listOf(sub("NETFLIX.COM", 4, "55.99"))))
        // Paid and moved on to next month while the bank's charge is still to be seen: the same money.
        assertEquals(listOf(Kind.BILL), kinds(listOf(bill("Netflix", 33, "56").copy(recurrence = monthly)), listOf(sub("Netflix", 2, "56"))))
        // One bill explains one subscription.
        assertEquals(2, kinds(listOf(netflixBill), listOf(sub("Netflix", 4, "56"), sub("Netflix", 6, "56"))).size)
    }

    @Test
    fun `a bill for something else leaves the subscription alone`() {
        val monthly = com.xemmy.mmbank.domain.model.BillRecurrence.MONTHLY
        fun count(bill: Bill) = build(listOf(bill), listOf(sub("Netflix", 4, "56"))).size
        assertEquals("another payee", 2, count(bill("Gym", 4, "56").copy(recurrence = monthly)))
        assertEquals("another amount", 2, count(bill("Netflix", 4, "80").copy(recurrence = monthly)))
        assertEquals("another currency", 2, count(bill("Netflix", 4, "56", currency = "USD").copy(recurrence = monthly)))
        assertEquals("another rhythm", 2, count(bill("Netflix", 4, "56").copy(recurrence = com.xemmy.mmbank.domain.model.BillRecurrence.YEARLY)))
    }

    @Test
    fun `every row knows what it came from and has its own key`() {
        val plan = PayLaterPlan(id = 8, merchant = "Noon", totalAmount = BigDecimal("200"), currencyCode = "AED", installmentCount = 2, createdAt = 0)
        val installments = listOf(1, 2).map {
            PayLaterInstallment(id = 80L + it, planId = 8, number = it, amount = BigDecimal("100"), dueDateMillis = millis(today.plusDays(4)))
        }
        val items = UpcomingPayments.build(
            listOf(bill("Rent", 3).copy(id = 5), bill("Rent", 3).copy(id = 6)), listOf(sub("Netflix", 3).copy(id = 7)), listOf(card("Visa", 20)),
            today, utc, UpcomingPayments.DEFAULT_HORIZON_DAYS, PayLaterSummary.unpaid(listOf(plan), installments, today, utc),
        )
        assertEquals(setOf(5L, 6L, 7L, 1L, 8L), items.map { it.sourceId }.toSet())
        assertEquals(setOf(81L, 82L), items.mapNotNull { it.installmentId }.toSet())
        assertEquals(items.size, items.map { it.key }.toSet().size)
        assertEquals(setOf(Kind.BILL, Kind.PAY_LATER), items.filter { it.canMarkPaid }.map { it.kind }.toSet())
    }

    @Test
    fun `an ended subscription is not planned, nor one a bill is known to pay`() {
        assertTrue(build(subs = listOf(sub("Netflix", 3).copy(endedAtMillis = 1L))).isEmpty())
        val items = build(bills = listOf(bill("Gym membership", 3, amount = "30").copy(payee = "Fitness Time")), subs = listOf(sub("Fitness Time", 3)))
        assertEquals(listOf("Gym membership"), items.map { it.name })
    }

    @Test
    fun `without the bills, a subscription a bill speaks for is in the list itself`() {
        val netflix = sub("Netflix", 3)
        assertEquals(listOf(Kind.BILL), build(listOf(bill("Netflix", 3, amount = "30")), listOf(netflix)).map { it.kind })
        assertEquals(listOf(Kind.SUBSCRIPTION), build(subs = listOf(netflix)).map { it.kind })
    }

    @Test
    fun `due soon is what needs paying within a week or is late, without subscriptions`() {
        val items = build(
            bills = listOf(bill("Water", -2), bill("Rent", 7), bill("Gym", 8)),
            subs = listOf(sub("Netflix", 1)),
            cards = listOf(card("Visa", 3)),
        )
        assertEquals(listOf("Water", "Visa", "Rent"), UpcomingPayments.dueSoon(items).map { it.name })
    }
}

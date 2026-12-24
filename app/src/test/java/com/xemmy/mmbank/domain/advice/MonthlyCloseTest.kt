package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.model.Bill
import com.xemmy.mmbank.domain.model.BillRecurrence
import com.xemmy.mmbank.domain.model.Subscription
import com.xemmy.mmbank.domain.model.SubscriptionCadence
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MonthlyCloseTest {

    private val nov = YearMonth.of(2026, 11)

    private fun inputs(toReview: Int = 0, accounts: Int = 0, bills: Int = 0, subs: Int = 0, seen: Boolean = true) =
        MonthlyClose.Inputs(toReview, accounts, bills, subs, seen)

    @Test
    fun `four steps in order, all done when nothing is left`() {
        val steps = MonthlyClose.steps(inputs())
        assertEquals(
            listOf(MonthlyClose.StepKind.REVIEW, MonthlyClose.StepKind.RECONCILE, MonthlyClose.StepKind.RECURRING, MonthlyClose.StepKind.REPORT),
            steps.map { it.kind },
        )
        assertTrue(MonthlyClose.canClose(steps))
    }

    @Test
    fun `each open item keeps its step open with a count and a route`() {
        val steps = MonthlyClose.steps(inputs(toReview = 3, accounts = 1, bills = 1, subs = 2, seen = false))
        assertFalse(MonthlyClose.canClose(steps))
        assertTrue(steps.none { it.done })
        assertEquals(listOf(3, 1, 3, 0), steps.map { it.count })
        assertEquals(
            listOf(AdviceAction.REVIEW_TRANSACTIONS, AdviceAction.INTEGRITY, AdviceAction.BILLS, AdviceAction.MONTHLY_REPORT),
            steps.map { it.action },
        )
    }

    @Test
    fun `recurring step opens subscriptions when only subscriptions are left`() {
        assertEquals(AdviceAction.SUBSCRIPTIONS, MonthlyClose.steps(inputs(subs = 1))[2].action)
        assertEquals(AdviceAction.BILLS, MonthlyClose.steps(inputs())[2].action)
    }

    @Test
    fun `the report alone keeps the month open`() {
        assertFalse(MonthlyClose.canClose(MonthlyClose.steps(inputs(seen = false))))
    }

    @Test
    fun `the month to close is last month, across a year boundary, unless closed`() {
        assertEquals(nov, MonthlyClose.monthToClose(LocalDate.of(2026, 12, 18), emptySet()))
        assertEquals(YearMonth.of(2026, 12), MonthlyClose.monthToClose(LocalDate.of(2027, 1, 3), emptySet()))
        assertNull(MonthlyClose.monthToClose(LocalDate.of(2026, 12, 18), setOf("2026-11")))
        assertEquals("2026-11", MonthlyClose.key(nov))
    }

    @Test
    fun `the reminder runs to the tenth and only for a month with transactions`() {
        assertEquals(nov, MonthlyClose.reminderMonth(LocalDate.of(2026, 12, 10), emptySet()) { true })
        assertNull(MonthlyClose.reminderMonth(LocalDate.of(2026, 12, 11), emptySet()) { true })
        assertNull(MonthlyClose.reminderMonth(LocalDate.of(2026, 12, 1), emptySet()) { false })
        assertNull(MonthlyClose.reminderMonth(LocalDate.of(2026, 12, 1), setOf("2026-11")) { true })
    }

    @Test
    fun `to review counts only that month's rows`() {
        val rows = listOf(debit("10", 2026, 11), debit("10", 2026, 10), debit("10", 2026, 11, categoryId = 1))
        assertEquals(1, MonthlyClose.toReview(rows, nov, UTC))
    }

    private fun bill(due: Long, paid: Long? = null, recurrence: BillRecurrence? = null) = Bill(
        name = "DEWA", amount = BigDecimal("300"), currencyCode = "AED", recurrence = recurrence,
        nextDueDateMillis = due, createdAt = 0L, lastPaidMillis = paid,
    )

    @Test
    fun `a bill is open when due by the month's end and not paid in the month`() {
        val bills = listOf(
            bill(due = millisOf(2026, 11, 20)), // open
            bill(due = millisOf(2026, 12, 20), paid = millisOf(2026, 11, 19)), // paid, moved on
            bill(due = millisOf(2026, 12, 5)), // due next month
            bill(due = millisOf(2026, 11, 2), paid = millisOf(2026, 11, 1)), // paid in the month
            bill(due = millisOf(2026, 10, 2), paid = millisOf(2026, 9, 30)), // overdue since October
        )
        assertEquals(2, MonthlyClose.billsOpen(bills, nov, UTC))
    }

    @Test
    fun `a late payment of last month's bill does not hide this month's own bill`() {
        // October's DEWA bill (due 28 Oct) was paid on 3 Nov, so it is now due 28 Nov and still unpaid.
        val latePaid = bill(due = millisOf(2026, 11, 28), paid = millisOf(2026, 11, 3), recurrence = BillRecurrence.MONTHLY)
        assertEquals(1, MonthlyClose.billsOpen(listOf(latePaid), nov, UTC))
    }

    @Test
    fun `a payment after the midpoint of the cycle still covers a due date that has not moved`() {
        // Due 28 Nov, paid on 20 Nov (after the 13 Nov midpoint) and not advanced: it was this month's payment.
        val paidOnTime = bill(due = millisOf(2026, 11, 28), paid = millisOf(2026, 11, 20), recurrence = BillRecurrence.MONTHLY)
        assertEquals(0, MonthlyClose.billsOpen(listOf(paidOnTime), nov, UTC))
    }

    @Test
    fun `the same rule applies to a weekly bill`() {
        // Due Sun 29 Nov; the previous due date was 22 Nov, the midpoint 25 Nov.
        val early = bill(due = millisOf(2026, 11, 29), paid = millisOf(2026, 11, 23), recurrence = BillRecurrence.WEEKLY)
        val late = bill(due = millisOf(2026, 11, 29), paid = millisOf(2026, 11, 27), recurrence = BillRecurrence.WEEKLY)
        assertEquals(1, MonthlyClose.billsOpen(listOf(early), nov, UTC))
        assertEquals(0, MonthlyClose.billsOpen(listOf(late), nov, UTC))
    }

    @Test
    fun `a payment in another month never covers the bill`() {
        val paidInOctober = bill(due = millisOf(2026, 11, 28), paid = millisOf(2026, 10, 30), recurrence = BillRecurrence.MONTHLY)
        assertEquals(1, MonthlyClose.billsOpen(listOf(paidInOctober), nov, UTC))
    }

    private fun sub(due: Long, seen: Long, dismissed: Boolean = false) = Subscription(
        merchant = "Netflix", averageAmount = BigDecimal("40"), currencyCode = "AED",
        cadence = SubscriptionCadence.MONTHLY, nextDueDateMillis = due, lastSeenMillis = seen,
        occurrenceCount = 4, dismissed = dismissed,
    )

    @Test
    fun `a subscription is open when it should have charged but was last seen before the month`() {
        val subs = listOf(
            sub(due = millisOf(2026, 11, 10), seen = millisOf(2026, 10, 10)), // missed November
            sub(due = millisOf(2026, 12, 10), seen = millisOf(2026, 11, 10)), // charged in November
            sub(due = millisOf(2026, 11, 10), seen = millisOf(2026, 10, 10), dismissed = true),
            sub(due = millisOf(2027, 1, 10), seen = millisOf(2026, 10, 10)), // not due yet
        )
        assertEquals(1, MonthlyClose.subscriptionsOpen(subs, nov, UTC))
    }

    @Test
    fun `step words count singular and plural`() {
        val steps = MonthlyClose.steps(inputs(toReview = 1, accounts = 2, bills = 1, seen = false))
        assertEquals("1 transaction still needs a category.", DataHealthText.step(steps[0]).body)
        assertEquals("4 transactions still need a category.", DataHealthText.step(MonthlyClose.steps(inputs(toReview = 4))[0]).body)
        assertEquals("2 accounts need a look.", DataHealthText.step(steps[1]).body)
        assertTrue(DataHealthText.step(steps[2]).body.startsWith("1 still unpaid"))
        assertEquals("Done.", DataHealthText.step(MonthlyClose.steps(inputs())[3]).body)
    }
}

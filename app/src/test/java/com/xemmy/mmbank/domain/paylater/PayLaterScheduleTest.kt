package com.xemmy.mmbank.domain.paylater

import com.xemmy.mmbank.domain.model.PayLaterCadence
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PayLaterScheduleTest {

    private val utc = ZoneOffset.UTC
    private fun date(millis: Long) = java.time.Instant.ofEpochMilli(millis).atZone(utc).toLocalDate()

    @Test
    fun `an even total splits equally`() {
        assertEquals(List(4) { "81.83" }, PayLaterSchedule.splitAmounts(BigDecimal("327.32"), 4, "AED").map { it.toPlainString() })
    }

    @Test
    fun `the rounding remainder lands on the last installment and the parts add up exactly`() {
        val parts = PayLaterSchedule.splitAmounts(BigDecimal("100.00"), 3, "AED")
        assertEquals(listOf("33.33", "33.33", "33.34"), parts.map { it.toPlainString() })
        assertEquals(0, BigDecimal("100.00").compareTo(parts.fold(BigDecimal.ZERO) { a, b -> a + b }))
    }

    @Test
    fun `a total with no cents is given cents`() {
        assertEquals(listOf("25.00", "25.00", "25.00", "25.00"), PayLaterSchedule.splitAmounts(BigDecimal("100"), 4, "AED").map { it.toPlainString() })
    }

    @Test
    fun `monthly dates step from the first date so a 31st returns after a short month`() {
        val first = LocalDate.of(2026, 1, 31)
        val dates = (0..3).map { PayLaterSchedule.dueDate(first, PayLaterCadence.MONTHLY, it) }
        assertEquals(
            listOf(LocalDate.of(2026, 1, 31), LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 31), LocalDate.of(2026, 4, 30)),
            dates,
        )
    }

    @Test
    fun `weekly and biweekly dates`() {
        val first = LocalDate.of(2026, 3, 1)
        assertEquals(LocalDate.of(2026, 3, 22), PayLaterSchedule.dueDate(first, PayLaterCadence.WEEKLY, 3))
        assertEquals(LocalDate.of(2026, 3, 29), PayLaterSchedule.dueDate(first, PayLaterCadence.BIWEEKLY, 2))
    }

    @Test
    fun `generate numbers the installments from one and stores due dates at the start of the day`() {
        val list = PayLaterSchedule.generate(BigDecimal("327.32"), "AED", 4, LocalDate.of(2026, 1, 15), PayLaterCadence.MONTHLY, utc)
        assertEquals(listOf(1, 2, 3, 4), list.map { it.number })
        assertEquals(LocalDate.of(2026, 4, 15), date(list.last().dueDateMillis))
        assertEquals(PayLaterSchedule.millisOf(LocalDate.of(2026, 1, 15), utc), list.first().dueDateMillis)
        assertTrue(list.all { it.planId == 0L && !it.isPaid })
    }

    @Test
    fun `the first installment can start out paid, stamped at its due date`() {
        val list = PayLaterSchedule.generate(BigDecimal("400"), "AED", 4, LocalDate.of(2026, 1, 15), PayLaterCadence.MONTHLY, utc, firstPaid = true)
        assertTrue(list.first().isPaid)
        assertEquals(list.first().dueDateMillis, list.first().paidAtMillis)
        assertNull(list.first().paymentTransactionId)
        assertFalse(list[1].isPaid)
    }

    private fun plan(first: LocalDate, cadence: PayLaterCadence = PayLaterCadence.MONTHLY) =
        PayLaterSchedule.generate(BigDecimal("400"), "AED", 4, first, cadence, utc).map { it.copy(id = it.number.toLong()) }

    @Test
    fun `later payments follow a moved one at the plan's rhythm`() {
        val moved = PayLaterSchedule.followingDates(plan(LocalDate.of(2026, 1, 15)), 2, LocalDate.of(2026, 2, 20), PayLaterCadence.MONTHLY, utc)
        assertEquals(mapOf(3L to LocalDate.of(2026, 3, 20), 4L to LocalDate.of(2026, 4, 20)), moved)
        val weekly = PayLaterSchedule.followingDates(
            plan(LocalDate.of(2026, 3, 1), PayLaterCadence.BIWEEKLY), 3, LocalDate.of(2026, 4, 1), PayLaterCadence.BIWEEKLY, utc,
        )
        assertEquals(mapOf(4L to LocalDate.of(2026, 4, 15)), weekly)
    }

    @Test
    fun `a payment moved to the 31st keeps the month ends`() {
        val moved = PayLaterSchedule.followingDates(plan(LocalDate.of(2026, 1, 15)), 1, LocalDate.of(2026, 1, 31), PayLaterCadence.MONTHLY, utc)
        assertEquals(listOf(LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 31), LocalDate.of(2026, 4, 30)), moved.values.toList())
    }

    @Test
    fun `paid payments, earlier ones and ones already on that day are not moved`() {
        val rows = plan(LocalDate.of(2026, 1, 15)).map { if (it.number == 3) it.copy(paidAtMillis = 1L) else it }
        assertEquals(setOf(4L), PayLaterSchedule.followingDates(rows, 2, LocalDate.of(2026, 2, 20), PayLaterCadence.MONTHLY, utc).keys)
        assertTrue(PayLaterSchedule.followingDates(rows, 4, LocalDate.of(2026, 4, 20), PayLaterCadence.MONTHLY, utc).isEmpty())
        // The first alone was late: moving it back onto the rhythm leaves the rest where they are.
        assertTrue(PayLaterSchedule.followingDates(rows, 1, LocalDate.of(2026, 1, 15), PayLaterCadence.MONTHLY, utc).isEmpty())
    }

    @Test
    fun `each currency is split into its own smallest coin`() {
        fun parts(total: String, count: Int, currency: String) =
            PayLaterSchedule.splitAmounts(BigDecimal(total), count, currency).map { it.toPlainString() }
        assertEquals(listOf("3.333", "3.333", "3.334"), parts("10", 3, "KWD"))
        assertEquals(listOf("333", "333", "334"), parts("1000", 3, "JPY"))
        // Cents printed on a yen amount are kept, so the parts still add up to it.
        assertEquals(listOf("166.75", "166.75", "166.76"), parts("500.26", 3, "JPY"))
    }
}

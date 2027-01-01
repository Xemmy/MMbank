package com.xemmy.mmbank.domain.budget

import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyBudgetPacingTest {

    @Test
    fun `dailyAllowance splits the remaining budget evenly across remaining days`() {
        val allowance = DailyBudgetPacing.dailyAllowance(
            monthlyBudget = BigDecimal("3000"),
            fixedExpenses = BigDecimal("500"),
            spentSoFar = BigDecimal("1000"),
            remainingDaysInMonth = 10,
        )
        // spent (1000) already covers the 500 fixed: (3000 - 1000) / 10 = 200
        assertEquals(BigDecimal("200.00"), allowance)
    }

    @Test
    fun `dailyAllowance can go negative once spend has outpaced budget`() {
        val allowance = DailyBudgetPacing.dailyAllowance(
            monthlyBudget = BigDecimal("1000"),
            fixedExpenses = BigDecimal("200"),
            spentSoFar = BigDecimal("1500"),
            remainingDaysInMonth = 5,
        )
        // (1000 - 1500) / 5 = -100
        assertEquals(BigDecimal("-100.00"), allowance)
    }

    @Test
    fun `fixed expenses are not counted twice once they have been paid`() {
        // 3100 budget, 1000 rent. Before rent: (3100 - 1000) / 10 = 210.
        val before = DailyBudgetPacing.dailyAllowance(
            BigDecimal("3100"), BigDecimal("1000"), BigDecimal.ZERO, 10,
        )
        // After the 1000 rent debit lands, the allowance must not drop.
        val after = DailyBudgetPacing.dailyAllowance(
            BigDecimal("3100"), BigDecimal("1000"), BigDecimal("1000"), 10,
        )
        assertEquals(BigDecimal("210.00"), before)
        assertEquals(before, after)
    }

    @Test
    fun `dailyAllowance with zero remaining days is zero, not a division error`() {
        val allowance = DailyBudgetPacing.dailyAllowance(
            monthlyBudget = BigDecimal("1000"),
            fixedExpenses = BigDecimal.ZERO,
            spentSoFar = BigDecimal.ZERO,
            remainingDaysInMonth = 0,
        )
        assertEquals(BigDecimal.ZERO, allowance)
    }

    @Test
    fun `remainingDaysInMonth counts today plus the rest of a 31-day month`() {
        assertEquals(31, DailyBudgetPacing.remainingDaysInMonth(LocalDate.of(2026, 7, 1)))
        assertEquals(1, DailyBudgetPacing.remainingDaysInMonth(LocalDate.of(2026, 7, 31)))
        assertEquals(5, DailyBudgetPacing.remainingDaysInMonth(LocalDate.of(2026, 7, 27)))
    }

    @Test
    fun `remainingDaysInMonth handles a February leap-year rollover`() {
        // 2028 is a leap year: 29 days in February.
        assertEquals(29, DailyBudgetPacing.remainingDaysInMonth(LocalDate.of(2028, 2, 1)))
        assertEquals(1, DailyBudgetPacing.remainingDaysInMonth(LocalDate.of(2028, 2, 29)))
    }

    private val zone = ZoneId.of("Asia/Dubai")
    private val today = LocalDate.of(2026, 11, 21) // ten days left, today included
    private var nextId = 1L

    private fun spend(
        amount: String,
        day: LocalDate = today,
        currency: String = "AED",
        kind: TransactionKind = TransactionKind.SPEND,
        hidden: Boolean = false,
    ) = Transaction(
        id = nextId++,
        amount = BigDecimal(amount),
        currencyCode = currency,
        direction = if (kind == TransactionKind.REFUND) TransactionDirection.CREDIT else TransactionDirection.DEBIT,
        source = TransactionSource.SMS,
        timestampMillis = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
        kind = kind,
        excludeFromStats = hidden,
    )

    /** 1 AED = 0.25 USD; nothing is known about JPY. */
    private val convert = CategoryBudgetCalculator.converter("AED", mapOf("USD" to BigDecimal("0.25")))

    private fun measure(vararg txs: Transaction, budget: String = "1000", fixed: String = "0") =
        DailyBudgetPacing.measure(txs.toList(), BigDecimal(budget), BigDecimal(fixed), convert, today, zone)

    private fun alert(vararg txs: Transaction, budget: String = "1000", recorded: Transaction = txs.last()) =
        DailyBudgetPacing.alertFor(recorded, txs.toList(), BigDecimal(budget), BigDecimal.ZERO, convert, today, zone)

    @Test
    fun `without a monthly budget there is nothing to measure`() {
        assertNull(measure(spend("50"), budget = "0"))
        assertNull(alert(spend("50"), budget = "0"))
    }

    @Test
    fun `today is what is left of today's share`() {
        val d = measure(spend("200", today.minusDays(3)), spend("30"))!!
        assertEquals(BigDecimal("80.00"), d.allowance) // (1000 - 200) / 10
        assertEquals(DailyBudget.Standing.LEFT, d.standing)
        assertEquals(BigDecimal("50.00"), d.amount)
        assertEquals(BigDecimal("230"), d.spentThisMonth)
    }

    @Test
    fun `a payment in another currency counts at its rate`() {
        val d = measure(spend("50", today.minusDays(1), "USD"), spend("10", currency = "USD"), spend("5000", currency = "JPY"))!!
        assertEquals(0, BigDecimal("80").compareTo(d.allowance)) // 50 USD = 200 AED
        assertEquals(0, BigDecimal("40").compareTo(d.spentToday)) // and the JPY payment has no rate
    }

    @Test
    fun `last month, tomorrow and hidden rows don't count`() {
        val d = measure(
            spend("500", LocalDate.of(2026, 10, 31)), spend("500", today.plusDays(1)), spend("500", hidden = true), spend("40"),
        )!!
        assertEquals(BigDecimal("40"), d.spentThisMonth)
        assertEquals(BigDecimal("100.00"), d.allowance)
    }

    @Test
    fun `a day past its share says by how much`() {
        val d = measure(spend("130"))!!
        assertEquals(DailyBudget.Standing.TODAY_OVER, d.standing)
        assertEquals(BigDecimal("30.00"), d.amount)
    }

    @Test
    fun `once the month's budget is gone the allowance is zero, never below, and the month is what is over`() {
        val d = measure(spend("3000", today.minusDays(2)), spend("20"))!!
        assertEquals(BigDecimal.ZERO, d.allowance)
        assertEquals(DailyBudget.Standing.MONTH_OVER, d.standing)
        assertEquals(BigDecimal("2020"), d.amount)
    }

    @Test
    fun `a refund today loosens the days left and never makes today's spending negative`() {
        val d = measure(spend("500", today.minusDays(2)), spend("300", kind = TransactionKind.REFUND))!!
        assertEquals(BigDecimal.ZERO, d.spentToday)
        assertEquals(BigDecimal("200"), d.spentThisMonth)
        assertEquals(BigDecimal("80.00"), d.allowance)
    }

    @Test
    fun `many small payments raise one alert, when the day's share is crossed`() {
        val txs = List(5) { spend("30") } // a share of 100
        val alerts = txs.indices.map { i -> alert(*txs.take(i + 1).toTypedArray()) }
        assertEquals(listOf(true, true, true, false, true), alerts.map { it == null })
        assertEquals(
            DailyBudgetAlert.TodayOver(spentToday = BigDecimal("120"), over = BigDecimal("20.00"), allowance = BigDecimal("100.00")),
            alerts[3],
        )
    }

    @Test
    fun `crossing the month's budget is announced once`() {
        val old = spend("950", today.minusDays(1))
        val crossing = spend("80")
        assertEquals(
            DailyBudgetAlert.MonthOver(spentThisMonth = BigDecimal("1030"), over = BigDecimal("30"), monthlyBudget = BigDecimal("1000")),
            alert(old, crossing),
        )
        assertNull(alert(old, crossing, spend("10")))
    }

    @Test
    fun `a purchase of yesterday that arrives late is not called today's spending`() {
        assertNull(alert(spend("95"), spend("200", today.minusDays(1))))
        // It can still be the one that breaks the month.
        assertTrue(alert(spend("95"), spend("2000", today.minusDays(1))) is DailyBudgetAlert.MonthOver)
    }

    @Test
    fun `two payments captured together are judged one after the other`() {
        val first = spend("60")
        val second = spend("60")
        assertNull(alert(first, second, recorded = first))
        assertTrue(alert(first, second, recorded = second) is DailyBudgetAlert.TodayOver)
    }

    @Test
    fun `a payment that takes nothing off the budget raises no alert`() {
        assertNull(alert(spend("150"), spend("500", currency = "JPY")))
        assertNull(alert(spend("150", hidden = true)))
    }
}

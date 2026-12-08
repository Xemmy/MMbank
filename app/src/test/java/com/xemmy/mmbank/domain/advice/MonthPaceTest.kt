package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MonthPaceTest {

    private val today = LocalDate.of(2026, 12, 10)

    private fun spend(amount: String, year: Int, month: Int, day: Int) = Transaction(
        amount = BigDecimal(amount),
        currencyCode = "AED",
        direction = TransactionDirection.DEBIT,
        source = TransactionSource.MANUAL,
        timestampMillis = millisOf(year, month, day),
        kind = TransactionKind.SPEND,
    )

    private fun compute(vararg tx: Transaction) = MonthPace.compute(tx.toList(), { it.amount.toDouble() }, today, UTC)

    /** Sep-Nov: 2,000 by day 10, 5,000 in the whole month. */
    private val history = listOf(9, 10, 11).flatMap { m -> listOf(spend("2000", 2026, m, 3), spend("3000", 2026, m, 20)) }

    @Test
    fun `compares the same days of earlier months`() {
        val pace = compute(*(history + spend("3600", 2026, 12, 2)).toTypedArray())!!
        assertEquals(10, pace.dayOfMonth)
        assertEquals(3_600.0, pace.spentSoFar, 0.001)
        assertEquals(2_000.0, pace.typicalSoFar, 0.001)
        assertEquals(5_000.0, pace.typicalMonth, 0.001)
        assertEquals(3, pace.monthsCompared)
        assertEquals(6_600.0, pace.projectedMonth, 0.001)
    }

    @Test
    fun `later days of this month do not count yet`() {
        val pace = compute(*(history + spend("100", 2026, 12, 5) + spend("9000", 2026, 12, 11)).toTypedArray())!!
        assertEquals(100.0, pace.spentSoFar, 0.001)
    }

    @Test
    fun `too little history gives nothing`() {
        assertNull(compute(*history.take(4).toTypedArray()))
        assertNotNull(compute(*history.toTypedArray()))
    }

    @Test
    fun `projection never goes below what is already spent`() {
        val pace = MonthPace(10, 9_000.0, 2_000.0, 5_000.0, 3)
        assertEquals(12_000.0, pace.projectedMonth, 0.001)
        assertEquals(9_000.0, MonthPace(28, 9_000.0, 6_000.0, 5_000.0, 3).projectedMonth, 0.001)
    }

    private fun snapshot(pace: MonthPace?) = AdviceSnapshot(
        baselines = sampleBaselines(),
        confidence = DataConfidence.Result(Confidence.HIGH, emptyList()),
        health = HealthCheck.build(HealthCheck.Inputs(sampleBaselines(), 50_000.0, 6, false, 0.0, 0.0, 0.0, GoalPace.NONE)),
        profile = AdviceProfile(), liquidBalance = 50_000.0, hasEmergencyGoal = false, cardsDue = emptyList(),
        dueBeforePayday = null, daysToPayday = null, debts = emptyList(), idleCards = emptyList(),
        monthlyDebtObligation = 0.0, wantTrends = emptyList(), pace = pace,
    )

    @Test
    fun `the rule fires only when well above the usual pace, after day 7`() {
        val over = MonthPace(10, 3_600.0, 2_000.0, 5_000.0, 3)
        val a = AdviceRules.monthPace(snapshot(over))!!
        assertEquals("month_pace", a.key)
        assertEquals(1_600.0, a.impact!!, 0.001)
        assertNull(AdviceRules.monthPace(snapshot(null)))
        assertNull(AdviceRules.monthPace(snapshot(over.copy(dayOfMonth = 6))))
        assertNull(AdviceRules.monthPace(snapshot(over.copy(spentSoFar = 2_200.0))))
        // 20% over but only AED 400 more
        assertNull(AdviceRules.monthPace(snapshot(MonthPace(10, 2_400.0, 2_000.0, 5_000.0, 3))))
        assertNull(AdviceRules.monthPace(snapshot(over.copy(typicalSoFar = 0.0))))
    }

    @Test
    fun `wording gives the pace and the projection`() {
        val wording = AdviceWording { String.format(Locale.US, "AED %,.0f", it) }
        val f = AdviceFacts.AbovePace(10, 3_600.0, 2_000.0, 6_600.0, 5_000.0)
        val r = wording.render(Advice("month_pace", 4, 1_600.0, AdviceAction.BUDGETS, f))
        assertEquals("You are AED 1,600 above your usual pace this month", r.title)
        assertEquals(
            "By day 10 you have spent AED 3,600; a typical month is at AED 2,000 by now. " +
                "If the rest of the month is typical you would finish near AED 6,600, against a usual AED 5,000.",
            r.why,
        )
    }
}

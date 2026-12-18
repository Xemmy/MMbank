package com.xemmy.mmbank.domain.advice

import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PaydayReminderTest {

    private val today = LocalDate.of(2026, 12, 18)
    private val high = DataConfidence.Result(Confidence.HIGH, emptyList())
    private val low = DataConfidence.Result(Confidence.LOW, listOf(DataFix(FixKind.HISTORY, AdviceAction.NONE, 1)))
    private val money: (Double) -> String = { String.format(Locale.US, "AED %,.0f", it) }

    private fun due(paydayOfMonth: Int? = null, salary: LocalDate? = null, lastSent: LocalDate? = null, on: LocalDate = today) =
        PaydayReminder.due(on, paydayOfMonth, salary, lastSent)

    /** Needs 4,000 a month; [liquid] decides whether the emergency fund is short. */
    private fun snapshot(
        income: Double = 10_000.0,
        liquid: Double = 100_000.0,
        confidence: DataConfidence.Result = high,
    ): AdviceSnapshot {
        val baselines = sampleBaselines(income = income)
        val profile = AdviceProfile()
        return AdviceSnapshot(
            baselines = baselines,
            confidence = confidence,
            health = HealthCheck.build(
                HealthCheck.Inputs(baselines, liquid, profile.targetMonths(), false, 0.0, 0.0, 0.0, GoalPace.NONE),
            ),
            profile = profile,
            liquidBalance = liquid,
            hasEmergencyGoal = false,
            cardsDue = emptyList(),
            dueBeforePayday = null,
            daysToPayday = null,
            debts = emptyList(),
            idleCards = emptyList(),
            monthlyDebtObligation = 0.0,
            wantTrends = emptyList(),
        )
    }

    @Test
    fun `a salary that just landed is the payday, early or late`() {
        assertEquals(LocalDate.of(2026, 12, 16), due(salary = LocalDate.of(2026, 12, 16)))
        assertEquals(LocalDate.of(2026, 12, 15), due(salary = LocalDate.of(2026, 12, 15), paydayOfMonth = 25))
        assertNull(due(salary = LocalDate.of(2026, 12, 14)))
    }

    @Test
    fun `a salary date in the future is ignored`() {
        assertEquals(today, due(salary = LocalDate.of(2026, 12, 20), paydayOfMonth = 18))
        assertNull(due(salary = LocalDate.of(2026, 12, 20)))
    }

    @Test
    fun `the set payday counts for three days`() {
        assertEquals(today, due(paydayOfMonth = 18))
        assertEquals(LocalDate.of(2026, 12, 15), due(paydayOfMonth = 15))
        assertNull(due(paydayOfMonth = 14))
        // The 25th is still a week away; last month's is long past.
        assertNull(due(paydayOfMonth = 25))
    }

    @Test
    fun `a payday on the 31st falls on the last day of a short month`() {
        val feb28 = LocalDate.of(2027, 2, 28)
        assertEquals(feb28, due(paydayOfMonth = 31, on = feb28))
        assertEquals(feb28, due(paydayOfMonth = 31, on = LocalDate.of(2027, 3, 2)))
    }

    @Test
    fun `one reminder per pay cycle`() {
        val salary = LocalDate.of(2026, 12, 16)
        assertNull(due(salary = salary, lastSent = today))
        assertNull(due(salary = salary, lastSent = today.minusDays(10)))
        assertEquals(salary, due(salary = salary, lastSent = today.minusDays(20)))
    }

    @Test
    fun `no payday known, no reminder`() {
        assertNull(due())
        assertNull(due(paydayOfMonth = 0))
    }

    @Test
    fun `the amount is the emergency fund's monthly step while it is short`() {
        // 2,000 against 4,000 of needs: stage 1, a quarter of the 2,000 surplus.
        assertEquals(500.0, PaydayReminder.suggestedAmount(snapshot(liquid = 2_000.0))!!, 0.001)
    }

    @Test
    fun `otherwise ten percent of a typical month's income, rounded up to 50`() {
        assertEquals(1_050.0, PaydayReminder.suggestedAmount(snapshot(income = 10_250.0))!!, 0.001)
    }

    @Test
    fun `no honest figure, no amount`() {
        assertNull(PaydayReminder.suggestedAmount(snapshot(confidence = low)))
        assertNull(PaydayReminder.suggestedAmount(snapshot(income = 0.0)))
    }

    @Test
    fun `the message names the amount when there is one`() {
        assertEquals(
            "Payday: pay yourself first" to
                "Move AED 1,050 to savings today, before the month's spending starts. What you save first doesn't get spent.",
            PaydayReminder.message(1_050.0, money),
        )
        assertEquals(
            "Move your savings today, before the month's spending starts. What you save first doesn't get spent.",
            PaydayReminder.message(null, money).second,
        )
    }
}

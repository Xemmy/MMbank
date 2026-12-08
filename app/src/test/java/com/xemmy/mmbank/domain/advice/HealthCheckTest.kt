package com.xemmy.mmbank.domain.advice

import org.junit.Assert.assertEquals
import org.junit.Test

class HealthCheckTest {

    /** Everything healthy: income 10,000, spend 8,000, needs 4,000, six surplus months, 100,000 in cash. */
    private fun inputs(
        baselines: MoneyBaselines = sampleBaselines(),
        liquid: Double = 100_000.0,
        target: Int = 6,
        overdue: Boolean = false,
        obligation: Double = 1_000.0,
        carried: Double = 0.0,
        committed: Double = 2_000.0,
        goal: GoalPace = GoalPace.ON_TRACK,
    ) = HealthCheck.Inputs(baselines, liquid, target, overdue, obligation, carried, committed, goal)

    private fun level(id: IndicatorId, i: HealthCheck.Inputs) =
        HealthCheck.build(i).indicators.single { it.id == id }.level

    @Test
    fun `a healthy month is eight of eight`() {
        val h = HealthCheck.build(inputs())
        assertEquals(8, h.indicators.size)
        assertEquals(8, h.healthyCount)
        assertEquals(8, h.knownCount)
        assertEquals(listOf(Pillar.SPEND, Pillar.SAVE, Pillar.BORROW, Pillar.PLAN), h.byPillar().map { it.first })
        assertEquals(List(4) { 2 }, h.byPillar().map { it.second.size })
    }

    @Test
    fun `savings rate bands`() {
        // Income 10,000: spend 9,000 is exactly 10% kept.
        assertEquals(HealthLevel.HEALTHY, level(IndicatorId.SAVINGS_RATE, inputs(sampleBaselines(spend = 9_000.0))))
        assertEquals(HealthLevel.COPING, level(IndicatorId.SAVINGS_RATE, inputs(sampleBaselines(spend = 9_500.0))))
        assertEquals(HealthLevel.COPING, level(IndicatorId.SAVINGS_RATE, inputs(sampleBaselines(spend = 10_000.0))))
        assertEquals(HealthLevel.VULNERABLE, level(IndicatorId.SAVINGS_RATE, inputs(sampleBaselines(spend = 10_500.0))))
        assertEquals(HealthLevel.UNKNOWN, level(IndicatorId.SAVINGS_RATE, inputs(sampleBaselines(income = 0.0))))
        assertEquals(HealthLevel.UNKNOWN, level(IndicatorId.SAVINGS_RATE, inputs(sampleBaselines(history = 1))))
    }

    @Test
    fun `overdue payments make paying on time vulnerable`() {
        assertEquals(HealthLevel.VULNERABLE, level(IndicatorId.ON_TIME, inputs(overdue = true)))
        assertEquals(HealthLevel.HEALTHY, level(IndicatorId.ON_TIME, inputs()))
    }

    @Test
    fun `emergency months against the target`() {
        // Needs 4,000 a month, target 6 months = 24,000.
        assertEquals(HealthLevel.HEALTHY, level(IndicatorId.EMERGENCY_FUND, inputs(liquid = 24_000.0)))
        assertEquals(HealthLevel.COPING, level(IndicatorId.EMERGENCY_FUND, inputs(liquid = 23_999.0)))
        assertEquals(HealthLevel.COPING, level(IndicatorId.EMERGENCY_FUND, inputs(liquid = 4_000.0)))
        assertEquals(HealthLevel.VULNERABLE, level(IndicatorId.EMERGENCY_FUND, inputs(liquid = 3_999.0)))
        assertEquals(HealthLevel.UNKNOWN, level(IndicatorId.EMERGENCY_FUND, inputs(sampleBaselines(need = 0.0))))
        assertEquals(HealthLevel.HEALTHY, level(IndicatorId.EMERGENCY_FUND, inputs(liquid = 12_000.0, target = 3)))
    }

    @Test
    fun `months with a surplus`() {
        fun withNets(vararg spends: Double) = inputs(sampleBaselines(monthsList = months(*spends)))
        // Income 10,000 a month: a spend under 10,000 is a surplus month.
        assertEquals(HealthLevel.HEALTHY, level(IndicatorId.SURPLUS_MONTHS, withNets(9.0e3, 9.0e3, 9.0e3, 9.0e3, 11.0e3, 11.0e3)))
        assertEquals(HealthLevel.COPING, level(IndicatorId.SURPLUS_MONTHS, withNets(9.0e3, 9.0e3, 9.0e3, 11.0e3, 11.0e3, 11.0e3)))
        assertEquals(HealthLevel.COPING, level(IndicatorId.SURPLUS_MONTHS, withNets(9.0e3, 9.0e3, 11.0e3, 11.0e3, 11.0e3, 11.0e3)))
        assertEquals(HealthLevel.VULNERABLE, level(IndicatorId.SURPLUS_MONTHS, withNets(9.0e3, 11.0e3, 11.0e3, 11.0e3, 11.0e3, 11.0e3)))
        assertEquals(HealthLevel.UNKNOWN, level(IndicatorId.SURPLUS_MONTHS, withNets(9.0e3, 9.0e3)))
    }

    @Test
    fun `debt burden is judged against income`() {
        // 2,000 loan + 5% of 20,000 card limits = 3,000 on 10,000 income = exactly 30%.
        assertEquals(HealthLevel.COPING, level(IndicatorId.DEBT_BURDEN, inputs(obligation = 3_000.0)))
        assertEquals(HealthLevel.HEALTHY, level(IndicatorId.DEBT_BURDEN, inputs(obligation = 2_999.0)))
        assertEquals(HealthLevel.COPING, level(IndicatorId.DEBT_BURDEN, inputs(obligation = 4_999.0)))
        assertEquals(HealthLevel.VULNERABLE, level(IndicatorId.DEBT_BURDEN, inputs(obligation = 5_000.0)))
        assertEquals(HealthLevel.UNKNOWN, level(IndicatorId.DEBT_BURDEN, inputs(sampleBaselines(income = 0.0))))
    }

    @Test
    fun `a balance carried past the due date`() {
        assertEquals(HealthLevel.HEALTHY, level(IndicatorId.CARDS, inputs(carried = 0.0)))
        assertEquals(HealthLevel.COPING, level(IndicatorId.CARDS, inputs(carried = 5_000.0)))
        assertEquals(HealthLevel.VULNERABLE, level(IndicatorId.CARDS, inputs(carried = 10_000.0)))
        assertEquals(HealthLevel.VULNERABLE, level(IndicatorId.CARDS, inputs(sampleBaselines(income = 0.0), carried = 1.0)))
    }

    @Test
    fun `the next thirty days`() {
        // Commitments 3,000 and a month of needs 4,000 = 7,000 to be fully covered.
        assertEquals(HealthLevel.HEALTHY, level(IndicatorId.NEXT_30_DAYS, inputs(liquid = 10_000.0, committed = 3_000.0)))
        assertEquals(HealthLevel.COPING, level(IndicatorId.NEXT_30_DAYS, inputs(liquid = 5_000.0, committed = 3_000.0)))
        assertEquals(HealthLevel.VULNERABLE, level(IndicatorId.NEXT_30_DAYS, inputs(liquid = 2_000.0, committed = 3_000.0)))
        assertEquals(HealthLevel.UNKNOWN, level(IndicatorId.NEXT_30_DAYS, inputs(sampleBaselines(history = 1), committed = 0.0)))
    }

    @Test
    fun `goal pace maps to a level`() {
        assertEquals(HealthLevel.HEALTHY, level(IndicatorId.GOAL, inputs(goal = GoalPace.ON_TRACK)))
        assertEquals(HealthLevel.COPING, level(IndicatorId.GOAL, inputs(goal = GoalPace.BEHIND)))
        assertEquals(HealthLevel.VULNERABLE, level(IndicatorId.GOAL, inputs(goal = GoalPace.NONE)))
    }

    @Test
    fun `unknown indicators are left out of the known count`() {
        val h = HealthCheck.build(inputs(sampleBaselines(income = 0.0)))
        // No income: savings rate and debt burden cannot be judged.
        assertEquals(2, h.indicators.count { it.level == HealthLevel.UNKNOWN })
        assertEquals(6, h.knownCount)
    }
}

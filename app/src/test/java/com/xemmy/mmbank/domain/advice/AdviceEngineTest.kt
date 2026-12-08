package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.account.DebtPayoffSimulator
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdviceEngineTest {

    private val high = DataConfidence.Result(Confidence.HIGH, emptyList())

    /** Income 10,000, spend 8,000, needs 4,000, plenty of cash: no rule fires until a test changes something. */
    private fun snapshot(
        baselines: MoneyBaselines = sampleBaselines(),
        confidence: DataConfidence.Result = high,
        profile: AdviceProfile = AdviceProfile(),
        liquid: Double = 100_000.0,
        hasGoal: Boolean = false,
        cards: List<CardDueInput> = emptyList(),
        dueBeforePayday: Double? = null,
        daysToPayday: Int? = null,
        debts: List<DebtPayoffSimulator.Debt> = emptyList(),
        idle: List<IdleCard> = emptyList(),
        obligation: Double = 1_000.0,
        trends: List<WantTrend> = emptyList(),
    ) = AdviceSnapshot(
        baselines = baselines,
        confidence = confidence,
        health = HealthCheck.build(
            HealthCheck.Inputs(baselines, liquid, profile.targetMonths(), false, obligation, 0.0, 0.0, GoalPace.NONE),
        ),
        profile = profile,
        liquidBalance = liquid,
        hasEmergencyGoal = hasGoal,
        cardsDue = cards,
        dueBeforePayday = dueBeforePayday,
        daysToPayday = daysToPayday,
        debts = debts,
        idleCards = idle,
        monthlyDebtObligation = obligation,
        wantTrends = trends,
    )

    private fun keys(s: AdviceSnapshot, dismissals: Map<String, Long> = emptyMap(), now: Long = 0L, max: Int = 8) =
        AdviceEngine.build(s, dismissals, now, max).map { it.key }

    @Test
    fun `healthy finances give no advice`() {
        assertTrue(AdviceEngine.build(snapshot(), emptyMap(), 0L).isEmpty())
    }

    @Test
    fun `a card due soon asks to be paid in full, with the interest at stake`() {
        val withRate = AdviceRules.cardDue(snapshot(cards = listOf(CardDueInput("Visa", 2_000.0, 3, 24.0)))).single()
        val facts = withRate.facts as AdviceFacts.CardDue
        assertEquals(40.0, facts.interestIfLate, 0.001) // 24% a year = 2% a month
        assertEquals(false, facts.rateIsTypical)
        assertEquals(1, withRate.tier)
        assertEquals("card_due:Visa", withRate.key)

        val typical = AdviceRules.cardDue(snapshot(cards = listOf(CardDueInput("Visa", 2_000.0, 3, null)))).single()
        assertEquals(60.0, (typical.facts as AdviceFacts.CardDue).interestIfLate, 0.001) // typical 3% a month
        assertEquals(true, (typical.facts as AdviceFacts.CardDue).rateIsTypical)
    }

    @Test
    fun `a card due in eight days, or paid, or past due is handled`() {
        assertTrue(AdviceRules.cardDue(snapshot(cards = listOf(CardDueInput("Visa", 2_000.0, 8, null)))).isEmpty())
        assertEquals(1, AdviceRules.cardDue(snapshot(cards = listOf(CardDueInput("Visa", 2_000.0, 7, null)))).size)
        assertTrue(AdviceRules.cardDue(snapshot(cards = listOf(CardDueInput("Visa", 0.0, 1, null)))).isEmpty())
        assertEquals(1, AdviceRules.cardDue(snapshot(cards = listOf(CardDueInput("Visa", 500.0, -2, null)))).size)
    }

    @Test
    fun `cash short before payday`() {
        val a = AdviceRules.cashShortfall(snapshot(liquid = 10_000.0, dueBeforePayday = 12_000.0, daysToPayday = 5))!!
        assertEquals(AdviceFacts.CashShortfall(2_000.0, 5), a.facts)
        assertEquals(2_000.0, a.impact!!, 0.001)
        assertNull(AdviceRules.cashShortfall(snapshot(liquid = 10_000.0, dueBeforePayday = 10_000.0, daysToPayday = 5)))
        assertNull(AdviceRules.cashShortfall(snapshot(liquid = 10_000.0)))
    }

    @Test
    fun `emergency fund stage one builds a first month`() {
        // Needs 4,000, cash 3,000: 0.75 months. Goal one month; gap 1,000; a quarter of the 2,000 surplus is 500.
        val a = AdviceRules.emergencyFund(snapshot(liquid = 3_000.0))!!
        val f = a.facts as AdviceFacts.EmergencyFund
        assertEquals(1, f.stage)
        assertEquals(4_000.0, f.goalAmount, 0.001)
        assertEquals(1_000.0, f.gap, 0.001)
        assertEquals(500.0, f.perMonth, 0.001)
        assertEquals(2, a.tier)
        assertEquals("emergency_fund:stage1", a.key)
        assertEquals(AdviceAction.CREATE_EMERGENCY_GOAL, a.action)
        assertEquals(AdviceAction.GOALS, AdviceRules.emergencyFund(snapshot(liquid = 3_000.0, hasGoal = true))!!.action)
    }

    @Test
    fun `emergency fund stage two grows toward the target`() {
        // Cash 10,000 = 2.5 months of 4,000; target 6 = 24,000; gap 14,000; /12 = 1,166.67 -> up to 1,200.
        val a = AdviceRules.emergencyFund(snapshot(liquid = 10_000.0))!!
        val f = a.facts as AdviceFacts.EmergencyFund
        assertEquals(2, f.stage)
        assertEquals(6, f.targetMonths)
        assertEquals(24_000.0, f.goalAmount, 0.001)
        assertEquals(14_000.0, f.gap, 0.001)
        assertEquals(1_200.0, f.perMonth, 0.001)
        assertEquals(4, a.tier)
    }

    @Test
    fun `the emergency card says whether the target came from the profile`() {
        val untouched = AdviceRules.emergencyFund(snapshot(liquid = 10_000.0))!!.facts as AdviceFacts.EmergencyFund
        assertEquals(false, untouched.fromProfile)
        val answered = AdviceRules.emergencyFund(
            snapshot(liquid = 10_000.0, profile = AdviceProfile(visaTiedToJob = false)),
        )!!.facts as AdviceFacts.EmergencyFund
        assertEquals(true, answered.fromProfile)
        assertEquals(3, answered.targetMonths) // visa not tied to the job: the base 3 months
    }

    @Test
    fun `emergency fund is quiet at the target, with a lower own target, or without needs`() {
        assertNull(AdviceRules.emergencyFund(snapshot(liquid = 24_000.0)))
        assertNull(AdviceRules.emergencyFund(snapshot(liquid = 12_000.0, profile = AdviceProfile(emergencyMonthsTarget = 3))))
        assertNull(AdviceRules.emergencyFund(snapshot(baselines = sampleBaselines(need = 0.0), liquid = 0.0)))
    }

    @Test
    fun `high interest debt compares avalanche with snowball`() {
        val debts = listOf(
            DebtPayoffSimulator.Debt(1, "Card A", BigDecimal("10000"), 36.0, BigDecimal("500")),
            DebtPayoffSimulator.Debt(2, "Card B", BigDecimal("3000"), 24.0, BigDecimal("150")),
        )
        val a = AdviceRules.highInterestDebt(snapshot(debts = debts))!!
        val f = a.facts as AdviceFacts.HighInterestDebt
        assertEquals(2, f.debtCount)
        assertEquals(13_000.0, f.totalOwed, 0.001)
        // Minimums 650 plus half of the 2,000 surplus.
        assertEquals(1_650.0, f.monthlyBudget, 0.001)
        assertNotNull(f.avalancheSaves)
        assertTrue(f.avalancheSaves!! > 0.0)
        // Snowball clears the smaller balance first; avalanche goes for the 36% card.
        assertEquals("Card B", f.snowballFirst)
        assertEquals(3, a.tier)
        assertEquals(AdviceAction.DEBT_PLANNER, a.action)
    }

    @Test
    fun `cheap debt or none is not flagged`() {
        assertNull(AdviceRules.highInterestDebt(snapshot()))
        val cheap = listOf(DebtPayoffSimulator.Debt(1, "Car loan", BigDecimal("20000"), 5.0, BigDecimal("900")))
        assertNull(AdviceRules.highInterestDebt(snapshot(debts = cheap)))
    }

    @Test
    fun `debt burden warns at 40 percent and is critical at 50`() {
        assertNull(AdviceRules.debtBurden(snapshot(obligation = 3_999.0)))
        val warn = AdviceRules.debtBurden(snapshot(obligation = 4_000.0))!!
        assertEquals(false, (warn.facts as AdviceFacts.DebtBurden).critical)
        assertEquals(true, (AdviceRules.debtBurden(snapshot(obligation = 5_000.0))!!.facts as AdviceFacts.DebtBurden).critical)
        assertNull(AdviceRules.debtBurden(snapshot(baselines = sampleBaselines(income = 0.0), obligation = 5_000.0)))
    }

    @Test
    fun `debt burden names the three biggest idle cards and the room closing them frees`() {
        val idle = listOf(IdleCard("A", 20_000.0), IdleCard("B", 10_000.0), IdleCard("C", 5_000.0), IdleCard("D", 30_000.0))
        val f = AdviceRules.debtBurden(snapshot(obligation = 5_000.0, idle = idle))!!.facts as AdviceFacts.DebtBurden
        assertEquals(listOf("D", "A", "B"), f.idleCards)
        assertEquals(3_000.0, f.freedPerMonth, 0.001) // 5% of 60,000
    }

    @Test
    fun `saving less than a tenth suggests paying yourself first`() {
        // Income 10,000, spend 9,500: 5% kept. 10% of income is 1,000.
        val a = AdviceRules.savingsRate(snapshot(baselines = sampleBaselines(spend = 9_500.0)))!!
        val facts = a.facts as AdviceFacts.SavingsRate
        assertEquals(5.0, facts.ratePercent, 0.001)
        assertEquals(1_000.0, facts.payYourselfFirst, 0.001)
        assertEquals(12_000.0, a.impact!!, 0.001)
        assertEquals(5, a.tier)
        assertNull(AdviceRules.savingsRate(snapshot(baselines = sampleBaselines(spend = 9_000.0))))
        assertNull(AdviceRules.savingsRate(snapshot(baselines = sampleBaselines(spend = 9_500.0, history = 1))))
        assertNull(AdviceRules.savingsRate(snapshot(baselines = sampleBaselines(income = 0.0, spend = 9_500.0))))
    }

    @Test
    fun `spending creep needs both a quarter more and AED 200 more a month`() {
        val big = WantTrend("Dining", recentMedian = 1_500.0, priorMedian = 1_000.0)
        val a = AdviceRules.spendingCreep(snapshot(trends = listOf(big)))!!
        assertEquals(AdviceFacts.SpendingCreep("Dining", 1_500.0, 1_000.0, 6_000.0), a.facts)
        assertEquals("creep:Dining", a.key)
        // 400 vs 300 is +33% but only +100 a month.
        assertNull(AdviceRules.spendingCreep(snapshot(trends = listOf(WantTrend("Coffee", 400.0, 300.0)))))
        // 1,100 vs 1,000 is +100 and only +10%.
        assertNull(AdviceRules.spendingCreep(snapshot(trends = listOf(WantTrend("Travel", 1_100.0, 1_000.0)))))
        // A brand-new category has no earlier level to creep from.
        assertNull(AdviceRules.spendingCreep(snapshot(trends = listOf(WantTrend("New", 900.0, 0.0)))))
        // Several: the biggest rise wins.
        val worst = AdviceRules.spendingCreep(snapshot(trends = listOf(big, WantTrend("Shopping", 3_000.0, 2_000.0))))!!
        assertEquals("creep:Shopping", worst.key)
    }

    /** Cash short (2,000), a card due (impact 40), a thin first month (tier 2) and a 2% savings rate (tier 5). */
    private fun busy() = snapshot(
        baselines = sampleBaselines(spend = 9_800.0),
        liquid = 3_000.0,
        cards = listOf(CardDueInput("Visa", 2_000.0, 2, 24.0)),
        dueBeforePayday = 5_000.0,
        daysToPayday = 9,
    )

    @Test
    fun `advice is ranked by tier, then by what is at stake`() {
        assertEquals(
            listOf("cash_shortfall", "card_due:Visa", "emergency_fund:stage1", "savings_rate"),
            keys(busy()),
        )
    }

    @Test
    fun `a snoozed or dismissed card is hidden, an expired snooze is not`() {
        assertEquals(
            listOf("card_due:Visa", "emergency_fund:stage1", "savings_rate"),
            keys(busy(), mapOf("cash_shortfall" to AdviceDismissals.FOREVER)),
        )
        assertEquals(
            listOf("card_due:Visa", "emergency_fund:stage1", "savings_rate"),
            keys(busy(), mapOf("cash_shortfall" to 2_000L), now = 1_000L),
        )
        assertEquals(4, keys(busy(), mapOf("cash_shortfall" to 2_000L), now = 2_000L).size)
    }

    @Test
    fun `the list is capped`() {
        assertEquals(listOf("cash_shortfall", "card_due:Visa"), keys(busy(), max = 2))
    }

    @Test
    fun `low data confidence shows only the urgent cards`() {
        val low = DataConfidence.Result(Confidence.LOW, listOf(DataFix(FixKind.HISTORY, AdviceAction.NONE, 1)))
        assertEquals(
            listOf("fix_data:history", "cash_shortfall", "card_due:Visa"),
            keys(busy().copy(confidence = low)),
        )
    }

    @Test
    fun `a fix card only appears when confidence is low, and never for a backup alone`() {
        val medium = DataConfidence.Result(Confidence.MEDIUM, listOf(DataFix(FixKind.NO_ACCOUNT, AdviceAction.UNASSIGNED_ACTIVITY, 2)))
        assertNull(AdviceRules.fixData(snapshot(confidence = medium)))
        val lowBackupOnly = DataConfidence.Result(Confidence.LOW, listOf(DataFix(FixKind.BACKUP, AdviceAction.BACKUP, 40)))
        assertNull(AdviceRules.fixData(snapshot(confidence = lowBackupOnly)))
        val low = DataConfidence.Result(Confidence.LOW, listOf(DataFix(FixKind.UNCATEGORISED, AdviceAction.REVIEW_TRANSACTIONS, 40)))
        val a = AdviceRules.fixData(snapshot(confidence = low))!!
        assertEquals("fix_data:uncategorised", a.key)
        assertEquals(0, a.tier)
        assertEquals(AdviceAction.REVIEW_TRANSACTIONS, a.action)
    }
}

package com.xemmy.mmbank.domain.advice

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AffordCheckTest {

    private fun snapshot(liquid: Double, due: Double?, need: Double = 4_000.0) = AdviceSnapshot(
        baselines = sampleBaselines(need = need),
        confidence = DataConfidence.Result(Confidence.HIGH, emptyList()),
        health = HealthCheck.build(HealthCheck.Inputs(sampleBaselines(need = need), liquid, 6, false, 0.0, 0.0, 0.0, GoalPace.NONE)),
        profile = AdviceProfile(), liquidBalance = liquid, hasEmergencyGoal = false, cardsDue = emptyList(),
        dueBeforePayday = due, daysToPayday = due?.let { 10 }, debts = emptyList(), idleCards = emptyList(),
        monthlyDebtObligation = 0.0, wantTrends = emptyList(),
    )

    private fun money(v: Double) = String.format(Locale.US, "AED %,.0f", v)

    @Test
    fun `amounts are read from the question`() {
        assertEquals(5_000.0, AffordCheck.parseAmount("Can I afford 5000?")!!, 0.001)
        assertEquals(2_500.0, AffordCheck.parseAmount("can i afford AED 2,500 for a phone")!!, 0.001)
        assertEquals(5_000.0, AffordCheck.parseAmount("could I afford a 5k laptop")!!, 0.001)
        assertEquals(1_250.5, AffordCheck.parseAmount("can I afford 1250.50")!!, 0.001)
        assertEquals(300.0, AffordCheck.parseAmount("can I afford ٣٠٠")!!, 0.001)
    }

    @Test
    fun `other questions and missing amounts give nothing`() {
        assertNull(AffordCheck.parseAmount("how much did I spend on 5000 dining"))
        assertNull(AffordCheck.parseAmount("can I afford a new car"))
        assertNull(AffordCheck.parseAmount("can I afford 0"))
    }

    @Test
    fun `verdict bands`() {
        // cash 20,000, due 3,000, need 4,000
        assertEquals(AffordCheck.Kind.COMFORTABLE, AffordCheck.evaluate(5_000.0, snapshot(20_000.0, 3_000.0)).kind)
        assertEquals(AffordCheck.Kind.TIGHT, AffordCheck.evaluate(14_000.0, snapshot(20_000.0, 3_000.0)).kind)
        assertEquals(AffordCheck.Kind.SHORT_BEFORE_PAYDAY, AffordCheck.evaluate(18_000.0, snapshot(20_000.0, 3_000.0)).kind)
        assertEquals(AffordCheck.Kind.NO_CASH, AffordCheck.evaluate(25_000.0, snapshot(20_000.0, 3_000.0)).kind)
        // exactly one month of needs left is comfortable
        assertEquals(AffordCheck.Kind.COMFORTABLE, AffordCheck.evaluate(13_000.0, snapshot(20_000.0, 3_000.0)).kind)
    }

    @Test
    fun `without a payday nothing is reserved and the wording says so`() {
        val v = AffordCheck.evaluate(5_000.0, snapshot(20_000.0, null))
        assertEquals(AffordCheck.Kind.COMFORTABLE, v.kind)
        assertEquals(15_000.0, v.spare, 0.001)
        assertTrue(AffordCheck.wording(v, ::money).contains("no payday set"))
    }

    @Test
    fun `wording names the numbers`() {
        val short = AffordCheck.evaluate(18_000.0, snapshot(20_000.0, 3_000.0))
        assertEquals(
            "Not yet. You hold AED 20,000, but with AED 3,000 due before payday, AED 18,000 would leave you AED 1,000 short before payday.",
            AffordCheck.wording(short, ::money),
        )
        val ok = AffordCheck.wording(AffordCheck.evaluate(5_000.0, snapshot(20_000.0, 3_000.0)), ::money)
        assertTrue(ok.startsWith("Yes, AED 5,000 fits."))
        assertTrue(ok.contains("3.8 months of essentials"))
    }

    @Test
    fun `the price wins over other numbers in the question`() {
        assertEquals(AffordCheck.Ask(5_000.0, null), AffordCheck.parse("Can I afford an iPhone 16 for 5000?"))
        assertEquals(AffordCheck.Ask(5_000.0, null), AffordCheck.parse("can I afford 5000 for 2 weeks"))
        // Next to a currency beats larger.
        assertEquals(AffordCheck.Ask(900.0, "AED"), AffordCheck.parse("can I afford a 2024 console at 900 AED"))
        assertEquals(AffordCheck.Ask(4_500.0, "AED"), AffordCheck.parse("can I afford an iPhone 16 AED 4,500"))
        // Digits inside a product name are not a price, and "try" is a verb here, not the lira.
        assertEquals(AffordCheck.Ask(2_000.0, null), AffordCheck.parse("can I afford a 256gb phone for 2000"))
        assertEquals(AffordCheck.Ask(300.0, null), AffordCheck.parse("can I afford to try 2 classes for 300"))
        assertNull(AffordCheck.parse("can I afford a PS5"))
    }

    @Test
    fun `the currency is read with the amount`() {
        assertEquals(AffordCheck.Ask(1_000.0, "USD"), AffordCheck.parse("Can I afford 1000 USD?"))
        assertEquals(AffordCheck.Ask(250.0, "USD"), AffordCheck.parse("can I afford \$250 shoes"))
        assertEquals(AffordCheck.Ask(800.0, "EUR"), AffordCheck.parse("can I afford 800 euros"))
        assertEquals(AffordCheck.Ask(5_000.0, "AED"), AffordCheck.parse("can I afford 5000dhs"))
        assertEquals(AffordCheck.Ask(2_500.0, "AED"), AffordCheck.parse("can I afford 2.5k dirhams"))
        assertEquals(AffordCheck.Ask(5_000.0, null), AffordCheck.parse("can I afford 5000"))
    }

    @Test
    fun `no exchange rate is said, not guessed`() {
        assertEquals(
            "I have no exchange rate for USD yet, so I can't compare that with your money. Ask again with the price in AED.",
            AffordCheck.noRateWording("USD", "AED"),
        )
    }
}

package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IncomeSourcesTest {

    private val today = LocalDate.of(2026, 12, 10)

    private fun pay(amount: String, month: Int, merchant: String?, year: Int = 2026) = Transaction(
        amount = BigDecimal(amount),
        currencyCode = "AED",
        direction = TransactionDirection.CREDIT,
        source = TransactionSource.MANUAL,
        timestampMillis = millisOf(year, month, 25),
        kind = TransactionKind.INCOME,
        merchant = merchant,
    )

    private fun compute(vararg tx: Transaction) = IncomeSources.compute(tx.toList(), { it.amount.toDouble() }, today, UTC)

    @Test
    fun `groups by payer, biggest first, over complete months`() {
        val r = compute(
            pay("9000", 9, "Acme LLC"), pay("9000", 10, "Acme LLC"), pay("9000", 11, "Acme LLC"),
            pay("1000", 10, "Side Client"), pay("500", 11, null),
            pay("99999", 12, "Acme LLC"), // this month is not complete
        )
        assertEquals(listOf("Acme LLC", "Side Client", "Other"), r.sources.map { it.name })
        assertEquals(27_000.0, r.sources[0].total, 0.001)
        assertEquals(28_500.0, r.total, 0.001)
        assertEquals(27_000.0 / 28_500.0, r.top!!.share, 0.0001)
        assertEquals(3, r.months)
    }

    @Test
    fun `old months outside the window are ignored and no income gives no top`() {
        val r = compute(pay("5000", 1, "Acme LLC"))
        assertEquals(0, r.sources.size)
        assertNull(r.top)
        assertEquals(0.0, r.total, 0.001)
    }

    private fun snapshot(sources: IncomeSources?, profile: AdviceProfile = AdviceProfile()) = AdviceSnapshot(
        baselines = sampleBaselines(),
        confidence = DataConfidence.Result(Confidence.HIGH, emptyList()),
        health = HealthCheck.build(HealthCheck.Inputs(sampleBaselines(), 50_000.0, 6, false, 0.0, 0.0, 0.0, GoalPace.NONE)),
        profile = profile, liquidBalance = 50_000.0, hasEmergencyGoal = false, cardsDue = emptyList(),
        dueBeforePayday = null, daysToPayday = null, debts = emptyList(), idleCards = emptyList(),
        monthlyDebtObligation = 0.0, wantTrends = emptyList(), incomeSources = sources,
    )

    private fun sources(vararg shares: Pair<String, Double>, months: Int = 4) =
        IncomeSources(shares.map { IncomeSource(it.first, it.second * 1000.0, it.second) }, months, 1000.0)

    @Test
    fun `the rule fires for one dominant payer over enough months`() {
        val a = AdviceRules.incomeConcentration(snapshot(sources("Acme" to 0.9, "Other" to 0.1)))!!
        assertEquals("income_concentration", a.key)
        assertEquals(6, (a.facts as AdviceFacts.IncomeConcentration).targetMonths)
        assertNull(AdviceRules.incomeConcentration(snapshot(sources("Acme" to 0.8, "Other" to 0.2))))
        assertNull(AdviceRules.incomeConcentration(snapshot(sources("Acme" to 1.0, months = 2))))
        assertNull(AdviceRules.incomeConcentration(snapshot(null)))
        assertNull(AdviceRules.incomeConcentration(snapshot(IncomeSources(emptyList(), 0, 0.0))))
    }

    @Test
    fun `wording names the payer and the cushion`() {
        val wording = AdviceWording { String.format(Locale.US, "AED %,.0f", it) }
        val r = wording.render(Advice("income_concentration", 5, null, AdviceAction.GOALS, AdviceFacts.IncomeConcentration("Acme", 0.92, 4, 6)))
        assertEquals("Acme is 92% of your income", r.title)
    }
}

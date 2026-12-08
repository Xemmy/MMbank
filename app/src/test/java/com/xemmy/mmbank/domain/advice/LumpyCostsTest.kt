package com.xemmy.mmbank.domain.advice

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LumpyCostsTest {

    private val today = LocalDate.of(2026, 12, 8)
    private val categories = mapOf(1L to cat(1, "School fees"), 2L to cat(2, "Uncategorized"))

    private fun detect(vararg tx: com.xemmy.mmbank.domain.model.Transaction) =
        LumpyCosts.detect(tx.toList(), categories, { it.amount.toDouble() }, today, UTC)

    @Test
    fun `termly school fees forecast the next term`() {
        val found = detect(
            debit("6000", 2026, 1, 1), debit("6000", 2026, 5, 1), debit("6000", 2026, 9, 1),
        ).single()
        assertEquals("School fees", found.categoryName)
        assertEquals(6_000.0, found.amount, 0.001)
        assertEquals(LocalDate.of(2027, 1, 15), found.nextDue)
        assertEquals(38L, found.daysUntil)
    }

    @Test
    fun `charges days apart count as one payment`() {
        val tx = arrayOf(
            debit("3000", 2026, 1, 1), debit("3000", 2026, 1, 1),
            debit("3000", 2026, 5, 1), debit("3000", 2026, 5, 1),
            debit("3000", 2026, 9, 1), debit("3000", 2026, 9, 1),
        )
        assertEquals(6_000.0, detect(*tx).single().amount, 0.001)
    }

    @Test
    fun `monthly or irregular bills and small amounts are ignored`() {
        val monthly = (1..11).map { debit("2000", 2026, it, 1) }.toTypedArray()
        assertTrue(detect(*monthly).isEmpty())
        assertTrue(detect(debit("6000", 2026, 1, 1), debit("6000", 2026, 3, 1), debit("6000", 2026, 9, 1)).isEmpty())
        assertTrue(detect(debit("500", 2026, 1, 1), debit("500", 2026, 5, 1), debit("500", 2026, 9, 1)).isEmpty())
    }

    @Test
    fun `a bill too far away, one occurrence, or no category gives nothing`() {
        assertTrue(detect(debit("6000", 2025, 1, 1), debit("6000", 2025, 5, 1)).isEmpty())
        assertTrue(detect(debit("6000", 2026, 9, 1)).isEmpty())
        assertTrue(detect(debit("6000", 2026, 1), debit("6000", 2026, 5), debit("6000", 2026, 9)).isEmpty())
        assertTrue(detect(debit("6000", 2026, 1, 2), debit("6000", 2026, 5, 2), debit("6000", 2026, 9, 2)).isEmpty())
    }

    @Test
    fun `sinking fund card sets money aside and hides when cash covers it`() {
        val bill = LumpyCost("School fees", 6_000.0, LocalDate.of(2027, 1, 15), 38, 121)
        val base = AdviceSnapshot(
            baselines = sampleBaselines(), confidence = DataConfidence.Result(Confidence.HIGH, emptyList()),
            health = HealthCheck.build(HealthCheck.Inputs(sampleBaselines(), 5_000.0, 6, false, 0.0, 0.0, 0.0, GoalPace.NONE)),
            profile = AdviceProfile(), liquidBalance = 5_000.0, hasEmergencyGoal = false, cardsDue = emptyList(),
            dueBeforePayday = null, daysToPayday = null, debts = emptyList(), idleCards = emptyList(),
            monthlyDebtObligation = 0.0, wantTrends = emptyList(), lumpyCosts = listOf(bill),
        )
        val a = AdviceRules.sinkingFund(base)!!
        assertEquals("sinking:School fees", a.key)
        val f = a.facts as AdviceFacts.SinkingFund
        // 38 days is two months away: 6,000 over 2 months
        assertEquals(3_000.0, f.perMonth, 0.001)
        assertNull(AdviceRules.sinkingFund(base.copy(liquidBalance = 100_000.0)))
    }
}

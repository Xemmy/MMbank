package com.xemmy.mmbank.domain.advice

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdviceWordingTest {

    private val wording = AdviceWording { String.format(Locale.US, "AED %,.0f", it) }

    private fun advice(facts: AdviceFacts, action: AdviceAction = AdviceAction.NONE) =
        Advice(key = "k", tier = 1, impact = null, action = action, facts = facts)

    @Test
    fun `a card due names the card, the amount and the interest`() {
        val r = wording.render(advice(AdviceFacts.CardDue("Visa", 2_000.0, 3, 60.0, rateIsTypical = true), AdviceAction.ACCOUNTS))
        assertEquals("Pay Visa's AED 2,000 by its due date in 3 days", r.title)
        assertTrue(r.why.contains("AED 60"))
        assertTrue(r.why.contains("typical"))
        assertEquals("Open accounts", r.actionLabel)
        assertTrue(r.how.isNotBlank())
    }

    @Test
    fun `due dates read naturally`() {
        fun title(days: Long) = wording.render(advice(AdviceFacts.CardDue("Visa", 100.0, days, 3.0, false))).title
        assertEquals("Pay Visa's AED 100 today", title(0))
        assertEquals("Pay Visa's AED 100 by tomorrow", title(1))
        assertEquals("Pay Visa's AED 100 (was due yesterday)", title(-1))
        assertEquals("Pay Visa's AED 100 (was due 4 days ago)", title(-4))
    }

    @Test
    fun `a known card rate leaves out the typical-rate note`() {
        val r = wording.render(advice(AdviceFacts.CardDue("Visa", 2_000.0, 3, 40.0, rateIsTypical = false)))
        assertEquals(false, r.why.contains("typical"))
    }

    @Test
    fun `cash shortfall and emergency fund state the numbers`() {
        assertEquals(
            "You may be AED 2,000 short before payday",
            wording.render(advice(AdviceFacts.CashShortfall(2_000.0, 5))).title,
        )
        val first = wording.render(advice(AdviceFacts.EmergencyFund(1, 0.75, 6, 4_000.0, 1_000.0, 500.0, false), AdviceAction.CREATE_EMERGENCY_GOAL))
        assertEquals("Build your first month of essentials: AED 4,000", first.title)
        assertTrue(first.why.contains("0.8 months") || first.why.contains("0.7 months"))
        assertTrue(first.why.contains("AED 500"))
        assertEquals("Create the goal", first.actionLabel)
        val grow = wording.render(advice(AdviceFacts.EmergencyFund(2, 2.5, 6, 24_000.0, 14_000.0, 1_200.0, true)))
        assertEquals("Grow your emergency fund to 6 months", grow.title)
        assertTrue(grow.why.contains("AED 14,000"))
        // Not answered yet: the card invites the profile; answered: it says where the target came from.
        assertTrue(grow.why.contains("Answer a few questions in your Money profile"))
        val own = wording.render(advice(AdviceFacts.EmergencyFund(2, 2.5, 6, 24_000.0, 14_000.0, 1_200.0, true, fromProfile = true)))
        assertTrue(own.why.contains("The target comes from your Money profile."))
    }

    @Test
    fun `debt cards explain the strategy and the limit`() {
        val debt = wording.render(advice(AdviceFacts.HighInterestDebt(2, 13_000.0, 4_500.0, "Card B", 1_650.0)))
        assertTrue(debt.why.contains("2 debts"))
        assertTrue(debt.why.contains("AED 4,500"))
        assertTrue(debt.why.contains("Card B"))
        val single = wording.render(advice(AdviceFacts.HighInterestDebt(1, 5_000.0, null, null, 900.0)))
        assertTrue(single.why.contains("1 debt "))
        assertEquals(false, single.why.contains("saves"))

        val warn = wording.render(advice(AdviceFacts.DebtBurden(0.42, false, emptyList(), 0.0)))
        assertEquals("Debt payments take 42% of your income", warn.title)
        val critical = wording.render(advice(AdviceFacts.DebtBurden(0.55, true, listOf("Old card"), 1_000.0)))
        assertTrue(critical.title.contains("55%"))
        assertTrue(critical.why.contains("Old card"))
        assertTrue(critical.why.contains("AED 1,000"))
    }

    @Test
    fun `savings and creep cards`() {
        val save = wording.render(advice(AdviceFacts.SavingsRate(5.0, 1_000.0)))
        assertEquals("Pay yourself first on payday", save.title)
        assertTrue(save.why.contains("5%"))
        assertTrue(save.why.contains("AED 1,000"))
        val creep = wording.render(advice(AdviceFacts.SpendingCreep("Dining", 1_500.0, 1_000.0, 6_000.0)))
        assertEquals("Dining is up AED 500 a month", creep.title)
        assertTrue(creep.why.contains("AED 6,000"))
        assertTrue(creep.why.contains("AED 1,000"))
    }

    @Test
    fun `every fix kind has words and a reason`() {
        FixKind.entries.forEach { kind ->
            val r = wording.render(advice(AdviceFacts.FixData(kind, 12)))
            assertTrue(kind.name, r.title.isNotBlank() && r.why.isNotBlank() && r.how.isNotBlank())
        }
        assertEquals(
            "Give MMbank a little more history",
            wording.render(advice(AdviceFacts.FixData(FixKind.HISTORY, 1))).title,
        )
        assertTrue(wording.render(advice(AdviceFacts.FixData(FixKind.HISTORY, 1))).why.contains("there is 1 so far"))
        assertTrue(wording.render(advice(AdviceFacts.FixData(FixKind.UNCATEGORISED, 40))).title.startsWith("40%"))
    }

    @Test
    fun `every action has a label except none`() {
        AdviceAction.entries.forEach { action ->
            assertEquals(action.name, action == AdviceAction.NONE, wording.actionLabel(action).isEmpty())
        }
    }
}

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
        fun why(days: Int) = wording.render(advice(AdviceFacts.CashShortfall(2_000.0, days))).why
        assertEquals("What is due in the next 5 days is more than the cash you hold now.", why(5))
        assertEquals("What is due today is more than the cash you hold now.", why(0))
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
    fun `the minimum-payment trap says how long and how much, or that it never clears`() {
        fun title(months: Int?) = wording.render(advice(AdviceFacts.MinimumTrap("Card A", 10_000.0, months, if (months == null) null else 5_500.0))).title
        assertEquals("Paying only the minimum on Card A takes 2 years 7 months", title(31))
        assertEquals("Paying only the minimum on Card A takes 1 year", title(12))
        assertEquals("Paying only the minimum on Card A takes 2 years", title(24))
        assertEquals("Paying only the minimum on Card A takes 5 months", title(5))
        assertEquals("Paying only the minimum on Card A takes 1 month", title(1))
        assertEquals("Paying only the minimum on Card A takes 1 year 1 month", title(13))
        assertEquals("Paying only the minimum on Card A takes 3 years 1 month", title(37))
        assertEquals("The minimum payment on Card A never clears it", title(null))
        val why = wording.render(advice(AdviceFacts.MinimumTrap("Card A", 10_000.0, 31, 5_500.0))).why
        assertTrue(why.contains("AED 10,000 at the current minimum costs about AED 5,500"))
        assertTrue(wording.render(advice(AdviceFacts.MinimumTrap("Card A", 10_000.0, null, null))).why.contains("grows faster"))
    }

    @Test
    fun `utilisation, pay later and early settlement cards`() {
        assertEquals("Visa is 63% used", wording.render(advice(AdviceFacts.CardUtilisation("Visa", 0.63))).title)
        val stack = wording.render(advice(AdviceFacts.PayLaterStacking(3, 800.0, 0.08)))
        assertEquals("3 Pay Later plans running, AED 800 due in 30 days", stack.title)
        assertTrue(stack.why.contains("8% of a typical month's income"))
        val one = wording.render(advice(AdviceFacts.PayLaterStacking(1, 1_000.0, null)))
        assertEquals("1 Pay Later plan running, AED 1,000 due in 30 days", one.title)
        assertEquals(false, one.why.contains("typical month's income"))
        val early = wording.render(advice(AdviceFacts.EarlySettlement("Car loan", 40_000.0, 400.0, 3_600.0)))
        assertEquals("Settling Car loan early could save about AED 3,200", early.title)
        assertTrue(early.how.contains("1% of the balance"))
        assertTrue(early.how.contains("check it with the bank"))
    }

    @Test
    fun `sinking fund card names the bill, date and monthly amount`() {
        val r = wording.render(advice(AdviceFacts.SinkingFund("School fees", 6_000.0, 38, 3_000.0)))
        assertEquals("School fees: about AED 6,000 due in 38 days", r.title)
        assertTrue(r.why.contains("AED 3,000 a month"))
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
    fun `one payment is one payment, not one payments`() {
        fun title(kind: FixKind, count: Int) = wording.render(advice(AdviceFacts.FixData(kind, count))).title
        assertEquals("1 transaction belongs to no account", title(FixKind.NO_ACCOUNT, 1))
        assertEquals("3 transactions belong to no account", title(FixKind.NO_ACCOUNT, 3))
        assertEquals("1 transaction could not be converted to your currency", title(FixKind.UNCONVERTED, 1))
        assertEquals("2 transactions could not be converted to your currency", title(FixKind.UNCONVERTED, 2))
    }

    @Test
    fun `every action has a label except none`() {
        AdviceAction.entries.forEach { action ->
            assertEquals(action.name, action == AdviceAction.NONE, wording.actionLabel(action).isEmpty())
        }
    }

    @Test
    fun `the close card names the month and its four steps`() {
        val r = wording.render(advice(AdviceFacts.MonthToClose(java.time.YearMonth.of(2026, 11)), AdviceAction.MONTHLY_CLOSE))
        assertEquals("Close November", r.title)
        assertTrue(r.why.contains("Four quick steps"))
        assertTrue(r.how.contains("10th"))
        assertEquals("Close the month", r.actionLabel)
    }

    @Test
    fun `the weekday card names the day, the difference and the year`() {
        val r = wording.render(
            advice(AdviceFacts.WeekdayCost(java.time.DayOfWeek.FRIDAY, 200.0, 300.0, 100.0, 13), AdviceAction.BUDGETS),
        )
        assertEquals("Fridays cost you about AED 200 more", r.title)
        assertTrue(r.why.startsWith("A typical Friday is AED 300, against AED 100 on other days, over the last 13 weeks."))
        assertTrue(r.why.contains("AED 10,400 a year"))
        assertTrue(r.how.contains("13 weeks"))
        assertTrue(r.how.contains("AED 50"))
    }
}

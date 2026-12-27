package com.xemmy.mmbank.domain.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenLayoutTest {
    private val specs = listOf(
        SectionSpec("a", "A"), SectionSpec("b", "B"), SectionSpec("c", "C", removable = false), SectionSpec("d", "D"),
    )

    @Test fun roundTrip() {
        val l = ScreenLayout(listOf("d", "a", "c", "b"), setOf("a"))
        assertEquals(l, ScreenLayoutCodec.decode(ScreenLayoutCodec.encode(l), specs))
    }

    @Test fun blankAndGarbageFallBackToDefaults() {
        val def = ScreenLayout.default(specs)
        assertEquals(def, ScreenLayoutCodec.decode("", specs))
        assertEquals(def, ScreenLayoutCodec.decode(null, specs))
        assertEquals(def, ScreenLayoutCodec.decode("???", specs))
    }

    @Test fun unknownAndDuplicateIdsDropped() {
        val l = ScreenLayoutCodec.decode("b,zzz,b,a,c,d|nope", specs)
        assertEquals(listOf("b", "a", "c", "d"), l.order)
        assertTrue(l.hidden.isEmpty())
    }

    @Test fun newSectionInsertedAfterPredecessor() {
        val l = ScreenLayoutCodec.decode("d,a,b|", specs) // "c" is new
        assertEquals(listOf("d", "a", "b", "c").let { it }, l.order.filter { it != "c" } + "c")
        assertEquals(l.order.indexOf("b") + 1, l.order.indexOf("c"))
    }

    @Test fun newFirstSectionGoesToFront() {
        val l = ScreenLayoutCodec.decode("b,c,d|", specs)
        assertEquals(listOf("a", "b", "c", "d"), l.order)
    }

    @Test fun nonRemovableNeverHidden() {
        assertTrue(ScreenLayoutCodec.decode("a,b,c,d|c,a", specs).hidden == setOf("a"))
        val l = ScreenLayout.default(specs)
        assertEquals(l, l.toggle("c", specs))
        assertEquals(setOf("a"), l.toggle("a", specs).hidden)
        assertTrue(l.toggle("a", specs).toggle("a", specs).hidden.isEmpty())
        assertEquals(l, l.toggle("unknown", specs))
    }

    @Test fun moveAndVisibleOrder() {
        val l = ScreenLayout.default(specs)
        assertEquals(l, l.move("a", -1))
        assertEquals(l, l.move("d", 1))
        assertEquals(listOf("b", "a", "c", "d"), l.move("a", 1).order)
        assertEquals(listOf("a", "c", "d"), l.toggle("b", specs).visibleOrder)
    }

    @Test fun defaultIdsUnique() {
        assertEquals(HomeSections.specs.size, HomeSections.specs.map { it.id }.toSet().size)
    }

    @Test fun insightsDefaultIdsUnique() {
        assertEquals(InsightsSections.specs.size, InsightsSections.specs.map { it.id }.toSet().size)
        assertTrue(InsightsSections.specs.all { it.removable })
    }

    @Test fun insightsDropsTheOldPlanToolRowsAndAddsOneLink() {
        // A layout saved before 0.183.0, with the six Plan-tool rows and Rewards hidden.
        val old = "period_tiles,insights_card,advice_card,net_worth_trend,goal_card,category_budgets_card," +
            "cashflow_card,category_card,person_card,analytics_row,subscriptions_row,bills_row,goals_row," +
            "splits_row,budgets_row,report_row,copilot_row,rewards_row|rewards_row,person_card"
        val layout = ScreenLayoutCodec.decode(old, InsightsSections.specs)
        val gone = listOf("subscriptions_row", "bills_row", "goals_row", "splits_row", "budgets_row", "rewards_row")
        assertTrue(gone.none { it in layout.order || it in layout.hidden })
        assertEquals(InsightsSections.specs.map { it.id }, layout.order)
        assertEquals(InsightsSections.COPILOT, layout.order[layout.order.indexOf(InsightsSections.PLAN_TOOLS) - 1])
        assertEquals(setOf(InsightsSections.PERSON), layout.hidden)
        assertTrue(InsightsSections.PLAN_TOOLS in layout.visibleOrder)
    }

    @Test fun insightsKeepsTheUsersOrderWhenAddingThePlanLink() {
        val old = "copilot_row,period_tiles,insights_card,advice_card,net_worth_trend,goal_card,category_budgets_card," +
            "cashflow_card,category_card,person_card,analytics_row,report_row,bills_row|"
        val layout = ScreenLayoutCodec.decode(old, InsightsSections.specs)
        assertEquals(listOf(InsightsSections.COPILOT, InsightsSections.PLAN_TOOLS, InsightsSections.PERIOD_TILES), layout.order.take(3))
        assertEquals(InsightsSections.specs.size, layout.order.size)
    }

    @Test fun dueSoonMovesUnderNetWorthFromItsOldDefaultPlaceOnly() {
        fun moved(order: String) = HomeSections.withDueSoonUnderNetWorth(ScreenLayoutCodec.decode(order, HomeSections.specs))
        val old = "weekly_digest,net_worth,financial_health,next_step,month_card,accounts,cards_due,unassigned,crypto,recent|crypto"
        val layout = moved(old)
        assertEquals(layout.order.indexOf(HomeSections.NET_WORTH) + 1, layout.order.indexOf(HomeSections.CARDS_DUE))
        assertEquals(HomeSections.specs.size, layout.order.size)
        assertEquals(setOf(HomeSections.CRYPTO), layout.hidden)
        // Moved by the user, so it stays.
        val chosen = "cards_due,weekly_digest,net_worth,financial_health,next_step,month_card,accounts,unassigned,crypto,recent|"
        assertEquals(HomeSections.CARDS_DUE, moved(chosen).order.first())
        // The default already has it there.
        val fresh = ScreenLayout.default(HomeSections.specs)
        assertEquals(fresh, HomeSections.withDueSoonUnderNetWorth(fresh))
        assertEquals(1, fresh.order.indexOf(HomeSections.CARDS_DUE) - fresh.order.indexOf(HomeSections.NET_WORTH))
    }
}

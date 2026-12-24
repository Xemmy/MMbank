package com.xemmy.mmbank.ui.screens.plan

import com.xemmy.mmbank.ui.navigation.AppTab
import com.xemmy.mmbank.ui.navigation.TabRouting
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test

class PlanHubTest {
    @Test fun everyPlanToolKeepsThePlanTabHighlighted() {
        PlanEntry.entries.forEach { assertEquals(it.name, AppTab.PLAN, TabRouting.tabFor(it.route)) }
    }

    @Test fun routesAndTitlesAreUnique() {
        assertEquals(PlanEntry.entries.size, PlanEntry.entries.map { it.route }.toSet().size)
        assertEquals(PlanEntry.entries.size, PlanEntry.entries.map { it.title }.toSet().size)
    }

    @Test fun listsThePlannedTools() {
        assertEquals(
            listOf("Upcoming payments", "Budgets", "Bills", "Subscriptions", "Pay Later", "Debt payoff", "Goals", "Splits", "Rewards"),
            PlanEntry.entries.map { it.title },
        )
    }

    @Test fun upcomingIsTheOverviewOnItsOwn() {
        assertEquals(listOf(PlanEntry.UPCOMING), PlanEntry.entries.filter { it.group == PlanGroup.OVERVIEW })
        assertEquals(PlanEntry.UPCOMING, PlanEntry.entries.first())
    }

    @Test fun groupsAreContiguous() {
        // Listing order is screen order: once a group ends, none of its tools turn up later.
        val runs = PlanEntry.entries.map { it.group }.fold(emptyList<PlanGroup>()) { acc, g ->
            if (acc.lastOrNull() == g) acc else acc + g
        }
        assertEquals(PlanGroup.entries.toList(), runs)
    }

    @Test fun groupedShowsEveryToolOnceUnderItsHeading() {
        val grouped = PlanEntry.grouped()
        assertEquals(PlanGroup.entries.toList(), grouped.map { it.first })
        assertEquals(PlanEntry.entries.toList(), grouped.flatMap { it.second })
        assertEquals(
            listOf(PlanEntry.BUDGETS, PlanEntry.BILLS, PlanEntry.SUBSCRIPTIONS, PlanEntry.PAY_LATER, PlanEntry.DEBT),
            grouped.single { it.first == PlanGroup.GOING_OUT }.second,
        )
        assertEquals(
            listOf(PlanEntry.GOALS, PlanEntry.SPLITS, PlanEntry.REWARDS),
            grouped.single { it.first == PlanGroup.SAVING }.second,
        )
    }

    /** Search looks through [PlanEntry.title] and [PlanEntry.subtitle], the screen shows the resources: they must agree. */
    @Test fun screenTextMatchesTheSearchedText() {
        val file = listOf("src/main/res/values/strings.xml", "app/src/main/res/values/strings.xml").map(::File).first { it.exists() }
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string")
        val texts = (0 until nodes.length).associate {
            nodes.item(it).attributes.getNamedItem("name").nodeValue to nodes.item(it).textContent.replace("\\'", "'")
        }
        PlanEntry.entries.forEach {
            val key = "plan_entry_" + it.name.lowercase()
            assertEquals(it.title, texts[key])
            assertEquals(it.subtitle, texts[key + "_about"])
        }
    }
}

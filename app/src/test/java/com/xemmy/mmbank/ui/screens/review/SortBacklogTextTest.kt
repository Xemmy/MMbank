package com.xemmy.mmbank.ui.screens.review

import com.xemmy.mmbank.domain.categorize.CategoryCoverage.Step
import com.xemmy.mmbank.domain.categorize.CategoryCoverage
import com.xemmy.mmbank.domain.categorize.BacklogSorter
import com.xemmy.mmbank.domain.categorize.DirectoryConfidence
import com.xemmy.mmbank.domain.categorize.MerchantType
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SortBacklogTextTest {

    private fun group(merchant: String, ids: List<Long>) = BacklogSorter.Group(
        merchantKey = merchant.lowercase(),
        merchant = merchant,
        type = MerchantType.SUPERMARKET,
        confidence = DirectoryConfidence.HIGH,
        categoryId = 1,
        categoryName = "Groceries",
        transactionIds = ids,
        totals = mapOf("AED" to BigDecimal.TEN),
    )

    @Test
    fun `summary says nothing is waiting when the plan is empty`() {
        assertEquals("Nothing is waiting for a category.", summaryLine(BacklogSorter.Plan(emptyList(), 0, 0)))
    }

    @Test
    fun `summary says the list cannot place anything when only unplaced rows remain`() {
        assertEquals(
            "The shop list can't place any of the waiting payments.",
            summaryLine(BacklogSorter.Plan(emptyList(), 3, 0)),
        )
    }

    @Test
    fun `summary counts payments and shops`() {
        val one = summaryLine(BacklogSorter.Plan(listOf(group("Carrefour", listOf(1))), 0, 0))
        assertTrue(one, one.startsWith("1 payment from 1 shop can be sorted now. Accepting"))
        val many = summaryLine(BacklogSorter.Plan(listOf(group("Carrefour", listOf(1, 2, 3)), group("ENOC", listOf(4))), 0, 0))
        assertTrue(many, many.startsWith("4 payments from 2 shops can be sorted now. Accepting"))
    }

    @Test
    fun `footer names what was left alone`() {
        assertEquals(
            "Not recognised, still in To review: 2 · Left alone (Pay Later splits and closed months): 1",
            footerLine(BacklogSorter.Plan(emptyList(), 2, 1)),
        )
        assertEquals("Not recognised, still in To review: 5", footerLine(BacklogSorter.Plan(emptyList(), 5, 0)))
    }

    @Test
    fun `nothing left alone means no footer`() {
        assertEquals("", footerLine(BacklogSorter.Plan(emptyList(), 0, 0)))
    }

    @Test
    fun `coverage counts what has a category and names each step`() {
        assertEquals("No spending to look at yet.", coverageSummary(CategoryCoverage.Report(0, emptyMap(), emptyList())))
        val report = CategoryCoverage.Report(200, mapOf(Step.SHOP_LIST to 40, Step.UNSORTED to 58), emptyList())
        assertEquals("142 of 200 payments (71%) have a category.", coverageSummary(report))
        assertEquals("Shop list: 40 (20%)", coverageStep(report, Step.SHOP_LIST))
        assertEquals("Not sorted: 58 (29%)", coverageStep(report, Step.UNSORTED))
        assertEquals(Step.entries.size, Step.entries.map { stepLabel(it) }.toSet().size)
    }

    @Test
    fun `every kind of shop has its own name`() {
        val names = MerchantType.entries.map { shopTypeLabel(it) }
        assertTrue(names.none { it.isBlank() })
        assertEquals(names.size, names.toSet().size)
    }

    @Test
    fun `a rule for a kind of shop says what it does`() {
        val row = TypeRuleRow(MerchantType.CAFE, 3, "Coffee", 3)
        assertEquals("You moved shops of the type “Cafe” to Coffee 3 times. Always file them there?", typeRuleOffer(row))
        assertEquals("Cafe: filed under Coffee", typeRuleLine(row))
    }
}

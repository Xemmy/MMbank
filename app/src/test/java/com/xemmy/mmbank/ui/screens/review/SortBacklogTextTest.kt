package com.xemmy.mmbank.ui.screens.review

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
        assertTrue(one.startsWith("1 payment from 1 shop can be sorted."))
        val many = summaryLine(BacklogSorter.Plan(listOf(group("Carrefour", listOf(1, 2, 3)), group("ENOC", listOf(4))), 0, 0))
        assertTrue(many.startsWith("4 payments from 2 shops can be sorted."))
    }

    @Test
    fun `footer names what was left alone`() {
        assertEquals(
            "2 not recognised (they stay in To review); 1 left alone (Pay Later splits and closed months).",
            footerLine(BacklogSorter.Plan(emptyList(), 2, 1)),
        )
        assertEquals("5 not recognised (they stay in To review).", footerLine(BacklogSorter.Plan(emptyList(), 5, 0)))
    }
}

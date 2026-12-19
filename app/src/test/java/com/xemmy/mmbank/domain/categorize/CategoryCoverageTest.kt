package com.xemmy.mmbank.domain.categorize

import com.xemmy.mmbank.domain.categorize.CategoryCoverage.Step
import com.xemmy.mmbank.domain.model.AssignmentSource
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryCoverageTest {

    private fun tx(
        id: Long,
        merchant: String? = "Zzqx Trading",
        amount: String = "10",
        currency: String = "AED",
        categoryId: Long? = null,
        source: AssignmentSource = AssignmentSource.DEFAULT,
        direction: TransactionDirection = TransactionDirection.DEBIT,
        kind: TransactionKind = TransactionKind.SPEND,
        demo: Boolean = false,
    ) = Transaction(
        id = id,
        amount = BigDecimal(amount),
        currencyCode = currency,
        direction = direction,
        merchant = merchant,
        source = TransactionSource.SMS,
        timestampMillis = 1_700_000_000_000L + id,
        kind = kind,
        isDemo = demo,
        categoryId = categoryId,
        categorySource = source,
    )

    @Test fun eachStepIsCountedByWhoDecided() {
        val rows = listOf(
            tx(1, categoryId = 1, source = AssignmentSource.USER),
            tx(2, categoryId = 1, source = AssignmentSource.LEARNED),
            tx(3, categoryId = 1, source = AssignmentSource.DIRECTORY),
            tx(4, categoryId = 1, source = AssignmentSource.KEYWORD),
            tx(5, categoryId = 1, source = AssignmentSource.AI),
            tx(6, categoryId = 1, source = AssignmentSource.PLAN),
            tx(7),
        )
        val r = CategoryCoverage.report(rows)
        assertEquals(7, r.total)
        assertEquals(2, r.count(Step.YOUR_RULES))
        assertEquals(1, r.count(Step.SHOP_LIST))
        assertEquals(1, r.count(Step.KEYWORD))
        assertEquals(1, r.count(Step.AI))
        assertEquals(1, r.count(Step.PAY_LATER))
        assertEquals(1, r.count(Step.UNSORTED))
        assertEquals(6, r.sorted)
        assertEquals(2, r.automatic)
    }

    @Test fun categoryIdDecidesNotTheSourceAlone() {
        // A leftover USER source with no category is still unsorted; a default with a category too.
        val r = CategoryCoverage.report(
            listOf(tx(1, source = AssignmentSource.USER), tx(2, categoryId = 3, source = AssignmentSource.DEFAULT)),
        )
        assertEquals(2, r.count(Step.UNSORTED))
    }

    @Test fun onlyRealSpendingIsCounted() {
        val r = CategoryCoverage.report(
            listOf(
                tx(1),
                tx(2, demo = true),
                tx(3, direction = TransactionDirection.CREDIT),
                tx(4, kind = TransactionKind.TRANSFER),
                tx(5, kind = TransactionKind.CARD_PAYMENT),
                tx(6, kind = TransactionKind.ADJUSTMENT),
            ),
        )
        assertEquals(1, r.total)
    }

    @Test fun percentsAndEmptyReport() {
        val empty = CategoryCoverage.report(emptyList())
        assertEquals(0, empty.total)
        assertEquals(0, empty.percent(Step.SHOP_LIST))
        val r = CategoryCoverage.report(
            listOf(tx(1, categoryId = 1, source = AssignmentSource.DIRECTORY), tx(2), tx(3), tx(4)),
        )
        assertEquals(25, r.percent(Step.SHOP_LIST))
        assertEquals(75, r.percent(Step.UNSORTED))
    }

    @Test fun unrecognisedShopsGroupBySpellingAndSortBiggestFirst() {
        val r = CategoryCoverage.report(
            listOf(
                tx(1, "Zzqx Trading", "10"),
                tx(2, "ZZQX TRADING", "20"),
                tx(3, "  zzqx trading ", "5"),
                tx(4, "Qwvk Works", "500"),
                tx(5, "Plmn Shop", "50"),
                tx(6, "Plmn Shop", "50"),
            ),
        )
        assertEquals(listOf("Zzqx Trading", "Plmn Shop", "Qwvk Works"), r.unrecognised.map { it.merchant })
        assertEquals(3, r.unrecognised[0].count)
        assertEquals(BigDecimal("35"), r.unrecognised[0].totals["AED"])
    }

    @Test fun totalsStayPerCurrency() {
        val r = CategoryCoverage.report(listOf(tx(1, "Zzqx", "10", "AED"), tx(2, "Zzqx", "4", "USD")))
        val shop = r.unrecognised.single()
        assertEquals(2, shop.totals.size)
        assertEquals(BigDecimal("10"), shop.totals["AED"])
        assertEquals(BigDecimal("4"), shop.totals["USD"])
    }

    @Test fun shopsTheListKnowOrAlreadySortedAreNotListed() {
        val r = CategoryCoverage.report(
            listOf(
                tx(1, "CARREFOUR"), // the list would place it: not "unrecognised"
                tx(2, "Tabby"), // a Pay Later collector names no shop
                tx(3, "Zzqx Trading", categoryId = 1, source = AssignmentSource.USER), // already sorted
                tx(4, null),
                tx(5, "   "),
                tx(6, "Qwvk Works"),
            ),
        )
        assertEquals(listOf("Qwvk Works"), r.unrecognised.map { it.merchant })
        assertEquals(5, r.count(Step.UNSORTED))
    }

    @Test fun topLimitsTheList() {
        val rows = (1..30L).map { tx(it, "Shop${('a'..'z').random()}$it Zq") }
        assertEquals(5, CategoryCoverage.report(rows, top = 5).unrecognised.size)
        assertTrue(CategoryCoverage.report(rows).unrecognised.size <= CategoryCoverage.DEFAULT_TOP)
    }

    @Test fun wording() {
        val r = CategoryCoverage.report(
            listOf(tx(1, categoryId = 1, source = AssignmentSource.DIRECTORY), tx(2), tx(3, "Zzqx Trading"), tx(4, "Zzqx Trading")),
        )
        assertEquals("1 of 4 payments (25%) have a category.", CategoryCoverage.summaryLine(r))
        assertEquals("No spending to look at yet.", CategoryCoverage.summaryLine(CategoryCoverage.report(emptyList())))
        assertEquals("Shop list: 1 (25%)", CategoryCoverage.stepLine(r, Step.SHOP_LIST))
        assertEquals("Zzqx Trading \u00D73", CategoryCoverage.shopTitle(r.unrecognised.first()))
        assertEquals("Qwvk", CategoryCoverage.shopTitle(CategoryCoverage.Unrecognised("Qwvk", 1, emptyMap())))
        assertFalse(Step.values().any { it.label.isBlank() })
    }
}

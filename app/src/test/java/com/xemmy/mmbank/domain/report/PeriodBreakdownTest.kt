package com.xemmy.mmbank.domain.report

import com.xemmy.mmbank.domain.filter.ActivityDrillDown
import com.xemmy.mmbank.domain.filter.ActivityFilters
import com.xemmy.mmbank.domain.filter.PeriodUnit
import com.xemmy.mmbank.domain.filter.PeriodWindow
import com.xemmy.mmbank.domain.filter.TransactionFilterEngine
import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PeriodBreakdownTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 3, 18)
    private val food = Category(id = 1, name = "Food", icon = "x", colorHex = "#FF0000")
    private val dining = Category(id = 2, name = "Dining", icon = "x", colorHex = "#00FF00", parentCategoryId = 1)
    private val fuel = Category(id = 3, name = "Fuel", icon = "x", colorHex = "#0000FF")
    private val cats = listOf(food, dining, fuel)

    private fun tx(
        day: LocalDate, amount: String, kind: TransactionKind = TransactionKind.SPEND,
        categoryId: Long? = null, currency: String = "AED", exclude: Boolean = false,
    ) = Transaction(
        amount = BigDecimal(amount),
        currencyCode = currency,
        direction = if (kind == TransactionKind.INCOME || kind == TransactionKind.REFUND) TransactionDirection.CREDIT else TransactionDirection.DEBIT,
        source = TransactionSource.MANUAL,
        timestampMillis = day.atStartOfDay(zone).toInstant().toEpochMilli(),
        kind = kind,
        categoryId = categoryId,
        excludeFromStats = exclude,
    )

    private val month = PeriodWindow.of(PeriodUnit.MONTH, today)
    private fun conv(t: Transaction): Double? = if (t.currencyCode == "AED") t.amount.toDouble() else if (t.currencyCode == "USD") t.amount.toDouble() * 3.0 else null

    private fun build(txs: List<Transaction>, raw: Boolean = false) =
        PeriodBreakdownBuilder.build(txs, cats, month, today, zone, raw, value = ::conv)

    @Test
    fun `totals equal LedgerMath`() {
        val txs = listOf(
            tx(LocalDate.of(2026, 3, 2), "100", categoryId = 3),
            tx(LocalDate.of(2026, 3, 3), "40", categoryId = 1),
            tx(LocalDate.of(2026, 3, 4), "10", TransactionKind.REFUND, categoryId = 1),
            tx(LocalDate.of(2026, 3, 5), "500", TransactionKind.INCOME),
            tx(LocalDate.of(2026, 3, 6), "20", currency = "USD", categoryId = 3),
            tx(LocalDate.of(2026, 2, 28), "999"), // outside the window
        )
        val b = build(txs)
        val inMonth = txs.dropLast(1)
        assertEquals(LedgerMath.netSpend(inMonth, false, ::conv), b.spendTotal, 1e-9)
        assertEquals(LedgerMath.income(inMonth, false, ::conv), b.incomeTotal, 1e-9)
        assertEquals(190.0, b.spendTotal, 1e-9)
        assertEquals(310.0, b.net, 1e-9)
    }

    @Test
    fun `category shares sum to 100 and roll sub-categories into the parent`() {
        val b = build(
            listOf(
                tx(LocalDate.of(2026, 3, 2), "60", categoryId = 1),
                tx(LocalDate.of(2026, 3, 3), "40", categoryId = 2),
                tx(LocalDate.of(2026, 3, 4), "100", categoryId = 3),
            ),
        )
        assertEquals(2, b.spending.size)
        assertEquals(100.0, b.spending.sumOf { it.share }, 1e-9)
        val foodShare = b.spending.first { it.category.id == 1L }
        assertEquals(100.0, foodShare.amount, 1e-9)
        assertEquals(2, foodShare.count)
        assertEquals(setOf(1L, 2L), foodShare.categoryIds)
    }

    @Test
    fun `excluded and internal kinds stay out and are counted separately`() {
        val b = build(
            listOf(
                tx(LocalDate.of(2026, 3, 2), "50"),
                tx(LocalDate.of(2026, 3, 3), "900", TransactionKind.TRANSFER),
                tx(LocalDate.of(2026, 3, 3), "800", TransactionKind.CARD_PAYMENT),
                tx(LocalDate.of(2026, 3, 4), "70", TransactionKind.ADJUSTMENT),
                tx(LocalDate.of(2026, 3, 5), "5", exclude = true),
            ),
        )
        assertEquals(50.0, b.spendTotal, 1e-9)
        assertEquals(1, b.notCounted.transfers)
        assertEquals(1, b.notCounted.cardPayments)
        assertEquals(1, b.notCounted.adjustments)
    }

    @Test
    fun `a category refunded to zero drops out and unconvertible rows are skipped`() {
        val b = build(
            listOf(
                tx(LocalDate.of(2026, 3, 2), "30", categoryId = 3),
                tx(LocalDate.of(2026, 3, 3), "30", TransactionKind.REFUND, categoryId = 3),
                tx(LocalDate.of(2026, 3, 4), "99", currency = "XXX", categoryId = 1),
            ),
        )
        assertTrue(b.spending.isEmpty())
        assertEquals(0.0, b.spendTotal, 1e-9)
    }

    @Test
    fun `buckets carry per-day flow and add up to the total`() {
        val b = build(
            listOf(
                tx(LocalDate.of(2026, 3, 2), "10"),
                tx(LocalDate.of(2026, 3, 2), "5"),
                tx(LocalDate.of(2026, 3, 9), "25", TransactionKind.INCOME),
            ),
        )
        assertEquals(31, b.buckets.size)
        assertEquals(15.0, b.buckets[1].spend, 1e-9)
        assertEquals(b.spendTotal, b.buckets.sumOf { it.spend }, 1e-9)
        assertEquals(b.incomeTotal, b.buckets.sumOf { it.income }, 1e-9)
    }

    @Test
    fun `raw view counts every debit and credit`() {
        val b = build(listOf(tx(LocalDate.of(2026, 3, 2), "900", TransactionKind.TRANSFER)), raw = true)
        assertEquals(900.0, b.spendTotal, 1e-9)
        assertEquals(0, b.notCounted.total)
    }

    @Test
    fun `income is grouped by source category`() {
        val b = build(listOf(tx(LocalDate.of(2026, 3, 5), "500", TransactionKind.INCOME, categoryId = 3)))
        assertEquals(1, b.income.size)
        assertEquals(500.0, b.income.single().amount, 1e-9)
    }

    @Test
    fun `spending per label counts a transaction under each label it carries`() {
        val holiday = com.xemmy.mmbank.domain.model.Label(1, "Holiday", "#111111")
        val tax = com.xemmy.mmbank.domain.model.Label(2, "Tax", "#222222")
        val a = tx(LocalDate.of(2026, 3, 2), "100", categoryId = 3).copy(id = 10)
        val b = tx(LocalDate.of(2026, 3, 3), "40", categoryId = 3).copy(id = 11)
        val refund = tx(LocalDate.of(2026, 3, 4), "30", TransactionKind.REFUND, categoryId = 3).copy(id = 12)
        val income = tx(LocalDate.of(2026, 3, 5), "900", TransactionKind.INCOME).copy(id = 13)
        val links = mapOf(10L to setOf(1L, 2L), 11L to setOf(1L), 12L to setOf(1L), 13L to setOf(1L))
        val r = PeriodBreakdownBuilder.build(
            listOf(a, b, refund, income), cats, month, today, zone, labels = listOf(holiday, tax),
            labelsOf = { links[it].orEmpty() }, value = ::conv,
        )
        // Holiday: 100 + 40 - 30 refund; income is not spending. Tax: 100.
        assertEquals(listOf("Holiday", "Tax"), r.labels.map { it.label.name })
        assertEquals(110.0, r.labels[0].amount, 1e-9)
        assertEquals(3, r.labels[0].count)
        assertEquals(100.0, r.labels[1].amount, 1e-9)
    }

    @Test
    fun `no labels in use gives no label rows`() {
        assertTrue(build(listOf(tx(LocalDate.of(2026, 3, 2), "10", categoryId = 3))).labels.isEmpty())
    }

    @Test
    fun `each category share drills into exactly the rows it counted, in a mixed-currency ledger`() {
        val txs = listOf(
            tx(LocalDate.of(2026, 3, 1), "100", categoryId = 3),                              // first day of the window
            tx(LocalDate.of(2026, 3, 31), "40", categoryId = 1),                              // last day of the window
            tx(LocalDate.of(2026, 3, 10), "25", categoryId = 2),                              // sub-category of Food
            tx(LocalDate.of(2026, 3, 11), "20", currency = "USD", categoryId = 3),            // converted (x3)
            tx(LocalDate.of(2026, 3, 12), "99", currency = "XXX", categoryId = 1),            // no rate: counted nowhere
            tx(LocalDate.of(2026, 3, 13), "10", TransactionKind.REFUND, categoryId = 1),      // gives money back to Food
            tx(LocalDate.of(2026, 3, 14), "900", TransactionKind.TRANSFER, categoryId = 3),   // listed by Activity, counts for nothing
            tx(LocalDate.of(2026, 2, 28), "999", categoryId = 3),                             // day before the window
            tx(LocalDate.of(2026, 4, 1), "999", categoryId = 3),                              // day after the window
        )
        val b = build(txs)
        val window = b.window!!
        assertEquals(2, b.spending.size)
        b.spending.forEach { share ->
            val filters = ActivityDrillDown(categoryIds = share.categoryIds, from = window.start, to = window.end).applyTo()
            val rows = TransactionFilterEngine.filter(txs, filters, zone = zone, today = today)
            // What Activity totals for the drilled-in rows is what the Spending page showed for the share.
            assertEquals(share.category.name, share.amount, LedgerMath.netSpend(rows, false, ::conv), 1e-9)
        }
        assertEquals(55.0, b.spending.first { it.category.id == 1L }.amount, 1e-9)   // 40 + 25 - 10
        assertEquals(160.0, b.spending.first { it.category.id == 3L }.amount, 1e-9)  // 100 + 20 x 3
        assertEquals(b.spendTotal, b.spending.sumOf { it.amount }, 1e-9)
    }

    /** What Activity lists after tapping [share]: its drill-down over the page's own window. */
    private fun drilled(share: CategoryShare, b: PeriodBreakdown, txs: List<Transaction>): List<Transaction> {
        val window = b.window!!
        val filters = ActivityDrillDown(categoryIds = share.categoryIds, from = window.start, to = window.end).applyTo()
        return TransactionFilterEngine.filter(txs, filters, zone = zone, today = today)
    }

    @Test
    fun `the Uncategorized share drills into the rows with no category, with no Uncategorized category seeded`() {
        val txs = listOf(
            tx(LocalDate.of(2026, 3, 2), "30"),                                      // no category
            tx(LocalDate.of(2026, 3, 3), "10", currency = "USD"),                    // no category, converted (x3)
            tx(LocalDate.of(2026, 3, 4), "5", TransactionKind.REFUND),               // no category, gives money back
            tx(LocalDate.of(2026, 3, 5), "50", categoryId = 77),                     // a category that no longer exists
            tx(LocalDate.of(2026, 3, 6), "70", categoryId = 3),                      // Fuel
            tx(LocalDate.of(2026, 3, 7), "400", TransactionKind.INCOME),             // no category, received
            tx(LocalDate.of(2026, 3, 8), "200", TransactionKind.TRANSFER),           // listed by Activity, counts for nothing
            tx(LocalDate.of(2026, 3, 9), "8", currency = "XXX"),                     // no rate: counted nowhere
            tx(LocalDate.of(2026, 2, 28), "999"),                                    // day before the window
        )
        val b = build(txs)

        val none = b.spending.first { it.category.name == "Uncategorized" }
        assertEquals(105.0, none.amount, 1e-9)                                       // 30 + 10 x 3 - 5 + 50
        // Not an empty set (that drops the filter and shows every row), and not the stand-in's id 0.
        assertEquals(setOf(ActivityFilters.NO_CATEGORY_ID, 77L), none.categoryIds)
        assertEquals(70.0, b.spending.first { it.category.id == 3L }.amount, 1e-9)

        // Every share, the Uncategorized one included, totals the same in Activity as on the page.
        b.spending.forEach { share ->
            assertEquals(share.category.name, share.amount, LedgerMath.netSpend(drilled(share, b, txs), false, ::conv), 1e-9)
        }
        val rows = drilled(none, b, txs)
        assertEquals(7, rows.size)                                                    // not the whole window
        assertTrue(rows.none { it.categoryId == 3L })
        assertTrue(rows.none { it.timestampMillis < b.window!!.start.atStartOfDay(zone).toInstant().toEpochMilli() })

        // The money-in side reads rows with no category the same way.
        val received = b.income.single()
        assertEquals(setOf(ActivityFilters.NO_CATEGORY_ID), received.categoryIds)
        assertEquals(400.0, received.amount, 1e-9)
        assertEquals(received.amount, LedgerMath.income(drilled(received, b, txs), false, ::conv), 1e-9)
    }

    @Test
    fun `the Uncategorized share also holds rows filed under the seeded Uncategorized category`() {
        val uncategorized = Category(id = 9, name = "Uncategorized", icon = "x", colorHex = "#9E9E9E")
        val txs = listOf(
            tx(LocalDate.of(2026, 3, 2), "30"),                       // no category
            tx(LocalDate.of(2026, 3, 3), "20", categoryId = 9),       // filed under Uncategorized
            tx(LocalDate.of(2026, 3, 4), "70", categoryId = 3),       // Fuel
        )
        val b = PeriodBreakdownBuilder.build(txs, cats + uncategorized, month, today, zone, value = ::conv)

        val none = b.spending.single { it.category.id == 9L }
        assertEquals(50.0, none.amount, 1e-9)
        assertEquals(setOf(9L, ActivityFilters.NO_CATEGORY_ID), none.categoryIds)
        assertEquals(2, drilled(none, b, txs).size)
        assertEquals(none.amount, LedgerMath.netSpend(drilled(none, b, txs), false, ::conv), 1e-9)
        // Fuel's drill does not pick the uncategorized rows up.
        val fuelRows = drilled(b.spending.single { it.category.id == 3L }, b, txs)
        assertTrue(fuelRows.all { it.categoryId == 3L })
    }

    @Test
    fun `a ledger where every row has a category never offers the no-category id`() {
        val b = build(
            listOf(
                tx(LocalDate.of(2026, 3, 2), "60", categoryId = 1),
                tx(LocalDate.of(2026, 3, 3), "40", categoryId = 3),
                tx(LocalDate.of(2026, 3, 4), "500", TransactionKind.INCOME, categoryId = 3),
            ),
        )
        assertTrue((b.spending + b.income).none { ActivityFilters.NO_CATEGORY_ID in it.categoryIds })
    }
}

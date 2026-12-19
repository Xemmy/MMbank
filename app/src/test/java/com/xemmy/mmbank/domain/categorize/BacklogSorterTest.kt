package com.xemmy.mmbank.domain.categorize

import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BacklogSorterTest {

    private val zone = ZoneOffset.UTC
    private val categories = listOf(
        Category(id = 1, name = "Groceries", icon = "g", colorHex = "#111111"),
        Category(id = 2, name = "Fuel", icon = "f", colorHex = "#222222"),
        Category(id = 3, name = "Dining", icon = "d", colorHex = "#333333"),
    )

    private fun millis(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atStartOfDay(zone).toInstant().toEpochMilli()

    private fun tx(
        id: Long,
        merchant: String?,
        amount: String = "10",
        currency: String = "AED",
        date: Long = millis(2026, 12, 5),
        categoryId: Long? = null,
        direction: TransactionDirection = TransactionDirection.DEBIT,
        kind: TransactionKind = TransactionKind.SPEND,
        demo: Boolean = false,
        pending: Boolean = false,
        raw: String? = null,
    ) = Transaction(
        id = id,
        amount = BigDecimal(amount),
        currencyCode = currency,
        direction = direction,
        merchant = merchant,
        source = TransactionSource.SMS,
        rawMessage = raw,
        timestampMillis = date,
        kind = kind,
        isDemo = demo,
        categoryId = categoryId,
        needsCategoryApproval = pending,
    )

    private fun plan(
        rows: List<Transaction>,
        splitIds: Set<Long> = emptySet(),
        closed: Set<String> = emptySet(),
        cats: List<Category> = categories,
    ) = BacklogSorter.plan(rows, cats, splitIds, closed, zone)

    @Test
    fun `each shop becomes one group with the shop list category`() {
        val result = plan(
            listOf(
                tx(1, "Carrefour", "40"),
                tx(2, "Carrefour", "60.5"),
                tx(3, "ENOC", "100"),
            ),
        )
        assertEquals(2, result.groups.size)
        val enoc = result.groups.first { it.categoryName == "Fuel" }
        assertEquals(listOf(3L), enoc.transactionIds)
        assertEquals(2L, enoc.categoryId)
        assertEquals(3, result.placedRows)
    }

    @Test
    fun `the same spelling groups together and totals stay per currency`() {
        val result = plan(
            listOf(
                tx(1, "Carrefour", "40", "AED"),
                tx(2, "carrefour", "60", "AED"),
                tx(3, "CARREFOUR", "5", "USD"),
            ),
        )
        assertEquals(1, result.groups.size)
        val g = result.groups.single()
        assertEquals(3, g.count)
        assertEquals(BigDecimal("100"), g.totals["AED"])
        assertEquals(BigDecimal("5"), g.totals["USD"])
        assertEquals("Groceries", g.categoryName)
        assertEquals("Carrefour ×3", BacklogSorter.title(g))
    }

    @Test
    fun `a single payment keeps its plain title`() {
        val g = plan(listOf(tx(1, "ENOC"))).groups.single()
        assertEquals("ENOC", BacklogSorter.title(g))
    }

    @Test
    fun `biggest group first`() {
        val result = plan(
            listOf(
                tx(1, "ENOC", "500"),
                tx(2, "Carrefour", "1"),
                tx(3, "Carrefour", "1"),
            ),
        )
        assertEquals("Groceries", result.groups.first().categoryName)
        assertEquals(2, result.groups.first().count)
    }

    @Test
    fun `rows that are not plainly waiting are never touched`() {
        val rows = listOf(
            tx(1, "Carrefour", categoryId = 1),
            tx(2, "Carrefour", demo = true),
            tx(3, "Carrefour", pending = true),
            tx(4, "Carrefour", direction = TransactionDirection.CREDIT),
            tx(5, "Carrefour", kind = TransactionKind.TRANSFER),
            tx(6, "Carrefour", kind = TransactionKind.CARD_PAYMENT),
            tx(7, "Carrefour", kind = TransactionKind.ADJUSTMENT),
            tx(8, null),
            tx(9, "   "),
        )
        assertTrue(rows.none { BacklogSorter.isWaiting(it) })
        val result = plan(rows)
        assertTrue(result.groups.isEmpty())
        assertEquals(0, result.unplacedRows)
        assertEquals(0, result.heldBackRows)
    }

    @Test
    fun `split rows and closed months are held back, not sorted`() {
        val result = plan(
            listOf(
                tx(1, "Carrefour"),
                tx(2, "Carrefour"),
                tx(3, "Carrefour", date = millis(2026, 11, 20)),
            ),
            splitIds = setOf(2L),
            closed = setOf("2026-11"),
        )
        assertEquals(listOf(1L), result.groups.single().transactionIds)
        assertEquals(2, result.heldBackRows)
    }

    @Test
    fun `a month that is not closed is sorted`() {
        val result = plan(listOf(tx(1, "Carrefour", date = millis(2026, 11, 20))), closed = setOf("2026-10"))
        assertEquals(1, result.placedRows)
        assertEquals(0, result.heldBackRows)
    }

    @Test
    fun `unknown shops and shops without a matching category are counted as unplaced`() {
        val result = plan(
            listOf(
                tx(1, "Zxqv Unknown Place"),
                tx(2, "ENOC"),
            ),
            cats = categories.filterNot { it.name == "Fuel" },
        )
        assertTrue(result.groups.isEmpty())
        assertEquals(2, result.unplacedRows)
    }

    @Test
    fun `category names match without regard to case or spaces`() {
        val result = plan(listOf(tx(1, "ENOC")), cats = listOf(Category(id = 9, name = " fuel ", icon = "f", colorHex = "#000000")))
        assertEquals(9L, result.groups.single().categoryId)
    }

    @Test
    fun `groups remember the type and the confidence`() {
        val g = plan(listOf(tx(1, "ENOC"))).groups.single()
        assertEquals(MerchantType.FUEL_STATION, g.type)
        assertNotNull(g.confidence)
    }
}

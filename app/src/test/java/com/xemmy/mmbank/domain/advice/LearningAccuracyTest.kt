package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.model.AssignmentSource
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LearningAccuracyTest {

    private val today = LocalDate.of(2026, 12, 10)
    private val cats = mapOf(1L to cat(1, "Groceries"), 2L to cat(2, "Uncategorized"))

    private fun row(categoryId: Long?, source: AssignmentSource, month: Int = 12, day: Int = 5) = Transaction(
        amount = BigDecimal("50"),
        currencyCode = "AED",
        direction = TransactionDirection.DEBIT,
        source = TransactionSource.MANUAL,
        timestampMillis = millisOf(2026, month, day),
        kind = TransactionKind.SPEND,
        categoryId = categoryId,
        categorySource = source,
    )

    private fun rows(n: Int, id: Long?, source: AssignmentSource) = List(n) { row(id, source) }

    @Test
    fun `counts who filed each spending row`() {
        val tx = rows(4, 1, AssignmentSource.KEYWORD) + rows(3, 1, AssignmentSource.LEARNED) +
            rows(2, 1, AssignmentSource.USER) + rows(1, 1, AssignmentSource.PLAN) +
            rows(1, null, AssignmentSource.DEFAULT) + rows(1, 2, AssignmentSource.KEYWORD)
        val r = LearningAccuracy.compute(tx, cats, today, UTC)!!
        assertEquals(7, r.byApp)
        assertEquals(3, r.learned)
        assertEquals(2, r.byUser)
        assertEquals(1, r.byPlan)
        assertEquals(2, r.unfiled)
        assertEquals(12, r.total)
        assertEquals(10.0 / 12.0, r.filedShare, 0.0001)
    }

    @Test
    fun `counts the rows the shop list filed inside the app's share`() {
        val tx = rows(4, 1, AssignmentSource.DIRECTORY) + rows(2, 1, AssignmentSource.KEYWORD) +
            rows(3, 1, AssignmentSource.LEARNED) + rows(2, 1, AssignmentSource.USER) +
            rows(1, null, AssignmentSource.DIRECTORY)
        val r = LearningAccuracy.compute(tx, cats, today, UTC)!!
        assertEquals(9, r.byApp)
        assertEquals(4, r.fromShopList)
        assertEquals(3, r.learned)
        // A shop-list row with no category is unfiled, not a shop-list success.
        assertEquals(1, r.unfiled)
    }

    @Test
    fun `old rows and too few rows give nothing`() {
        assertNull(LearningAccuracy.compute(rows(9, 1, AssignmentSource.USER), cats, today, UTC))
        val old = List(12) { row(1, AssignmentSource.USER, month = 6) }
        assertNull(LearningAccuracy.compute(old, cats, today, UTC))
    }

    @Test
    fun `no rows reads as fully filed`() {
        assertEquals(1.0, LearningAccuracy(0, 0, 0, 0, 0).filedShare, 0.0)
    }
}

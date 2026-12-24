package com.xemmy.mmbank.domain.usecase

import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickEditsTest {

    private fun tx(
        id: Long = 1,
        merchant: String? = "Starbucks",
        categoryId: Long? = null,
        accountId: Long? = null,
        person: String? = null,
    ) = Transaction(
        id = id, amount = BigDecimal("12"), currencyCode = "AED", direction = TransactionDirection.DEBIT,
        merchant = merchant, source = TransactionSource.SMS, timestampMillis = 0L,
        categoryId = categoryId, accountId = accountId, person = person,
    )

    private fun category(row: Transaction, id: Long?, inSplit: Boolean = false) =
        QuickEdit(row, QuickField.CATEGORY, QuickValue.Id(id), inSplit)

    @Test
    fun `a second change keeps the first original, so Undo goes all the way back`() {
        val start = tx(categoryId = 3)
        val edits = QuickEdits()
            .record(category(start, 5))
            .record(category(start.copy(categoryId = 5), 8))
        val edit = edits.find(1, QuickField.CATEGORY)!!
        assertEquals(3L, edit.original.categoryId)
        assertEquals(QuickValue.Id(8), edit.after)
        assertEquals(setOf(QuickField.CATEGORY), edits.undoable(1))
    }

    @Test
    fun `changing back to the starting value drops the edit`() {
        val start = tx(categoryId = 3)
        val edits = QuickEdits()
            .record(category(start, 5))
            .record(category(start.copy(categoryId = 5), 3))
        assertTrue(edits.isEmpty)
        assertTrue(QuickEdits().record(category(start, 3)).isEmpty)
    }

    @Test
    fun `each row and field is tracked on its own and undo removes one`() {
        val edits = QuickEdits()
            .record(category(tx(id = 1), 5))
            .record(QuickEdit(tx(id = 1), QuickField.ACCOUNT, QuickValue.Id(2)))
            .record(category(tx(id = 2), 6))
        assertEquals(setOf(QuickField.CATEGORY, QuickField.ACCOUNT), edits.undoable(1))
        val after = edits.without(1, QuickField.CATEGORY)
        assertEquals(setOf(QuickField.ACCOUNT), after.undoable(1))
        assertEquals(setOf(QuickField.CATEGORY), after.undoable(2))
    }

    @Test
    fun `a blank person is nobody`() {
        assertEquals(QuickValue.Name(null), QuickValue.person("  "))
        assertTrue(QuickEdits().record(QuickEdit(tx(person = null), QuickField.PERSON, QuickValue.person(""))).isEmpty)
        assertEquals(QuickValue.Name("Sara"), QuickValue.of(tx(person = " Sara "), QuickField.PERSON))
    }

    @Test
    fun `categories and accounts set to a value teach the merchant, a person never does`() {
        val row = tx(id = 4)
        val lessons = QuickEdits()
            .record(category(row, 5))
            .record(QuickEdit(row, QuickField.ACCOUNT, QuickValue.Id(2)))
            .record(QuickEdit(row, QuickField.PERSON, QuickValue.person("Sara")))
            .lessons()
        assertEquals(
            listOf(QuickLesson.Category(row, "Starbucks", 5), QuickLesson.Account("Starbucks", 2)),
            lessons,
        )
    }

    @Test
    fun `clearing a value or a row with no merchant teaches nothing`() {
        assertTrue(QuickEdits().record(category(tx(categoryId = 3), null)).lessons().isEmpty())
        assertTrue(QuickEdits().record(QuickEdit(tx(accountId = 2), QuickField.ACCOUNT, QuickValue.Id(null))).lessons().isEmpty())
        assertTrue(QuickEdits().record(category(tx(merchant = " "), 5)).lessons().isEmpty())
    }

    @Test
    fun `a split row or a Tabby payment never teaches a category, but still teaches its account`() {
        assertTrue(QuickEdits().record(category(tx(), 5, inSplit = true)).lessons().isEmpty())
        val tabby = tx(merchant = "Tabby")
        val lessons = QuickEdits()
            .record(category(tabby, 5))
            .record(QuickEdit(tabby, QuickField.ACCOUNT, QuickValue.Id(2)))
            .lessons()
        assertEquals(listOf(QuickLesson.Account("Tabby", 2)), lessons)
    }

    @Test
    fun `a split seen on any change stays a split`() {
        val start = tx()
        val edit = QuickEdits()
            .record(category(start, 5, inSplit = true))
            .record(category(start.copy(categoryId = 5), 6, inSplit = false))
            .find(1, QuickField.CATEGORY)!!
        assertTrue(edit.inSplit)
        assertNull(QuickEdits().find(1, QuickField.CATEGORY))
    }
}

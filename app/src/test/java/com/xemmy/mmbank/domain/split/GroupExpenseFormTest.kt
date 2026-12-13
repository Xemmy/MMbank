package com.xemmy.mmbank.domain.split

import com.xemmy.mmbank.domain.model.ExpenseSplit
import com.xemmy.mmbank.domain.model.GroupExpense
import com.xemmy.mmbank.domain.model.SplitType
import com.xemmy.mmbank.util.WriteOnce
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupExpenseFormTest {

    private fun expense(id: Long, amount: String, paidBy: Long?, currency: String) = GroupExpense(
        id = id, groupId = 1L, description = "Dinner", amount = BigDecimal(amount),
        currencyCode = currency, paidByFriendId = paidBy, splitType = SplitType.EQUAL, createdAt = 1_000L,
    )

    private fun split(expenseId: Long, friendId: Long?, owed: String) =
        ExpenseSplit(expenseId = expenseId, friendId = friendId, owedAmount = BigDecimal(owed))

    @Test
    fun `balances are kept per currency, default first, codes uppercased`() {
        // Me paid AED 100 split with friend 2; friend 2 paid USD 40 split with me; an old "aed" row.
        val expenses = listOf(
            expense(1, "100", null, "AED"),
            expense(2, "40", 2L, "USD"),
            expense(3, "10", null, "aed"),
        )
        val splits = mapOf(
            1L to listOf(split(1, null, "50"), split(1, 2L, "50")),
            2L to listOf(split(2, null, "20"), split(2, 2L, "20")),
            3L to listOf(split(3, 2L, "10")),
        )
        val byCurrency = GroupBalances.byCurrency(expenses, splits, defaultCurrency = "USD")
        assertEquals(listOf("USD", "AED"), byCurrency.keys.toList())
        assertEquals(0, byCurrency.getValue("AED").getValue(null).compareTo(BigDecimal("60")))
        assertEquals(0, byCurrency.getValue("USD").getValue(null).compareTo(BigDecimal("-20")))

        val settlements = GroupExpenseForm.settlements(byCurrency)
        assertEquals(listOf("USD", "AED"), settlements.map { it.currency })
        // USD: me pays friend 2 twenty; AED: friend 2 pays me sixty. Never netted across currencies.
        assertEquals(null, settlements[0].settlement.from)
        assertEquals(0, settlements[0].settlement.amount.compareTo(BigDecimal("20")))
        assertEquals(2L, settlements[1].settlement.from)
        assertEquals(0, settlements[1].settlement.amount.compareTo(BigDecimal("60")))
    }

    @Test
    fun `form fields read commas like every amount field`() {
        val parsed = GroupExpenseForm.parseFields(mapOf<Long?, String>(null to "12,50", 2L to "-2,5", 3L to ""))!!
        assertEquals(0, parsed.getValue(null).compareTo(BigDecimal("12.50")))
        assertEquals(0, parsed.getValue(2L).compareTo(BigDecimal("-2.5")))
        assertFalse(3L in parsed)
    }

    @Test
    fun `a filled field that does not parse blocks the save`() {
        assertNull(GroupExpenseForm.parseFields(mapOf<Long?, String>(null to "10", 2L to "abc")))
    }

    @Test
    fun `an edit keeps the stored date and currency, a new expense takes the default`() {
        val stored = expense(7, "30", null, "EUR")
        val edited = GroupExpenseForm.expenseToSave(
            stored, groupId = 1L, description = "Lunch", amount = BigDecimal("45"),
            paidByFriendId = 2L, splitType = SplitType.EXACT, defaultCurrency = "AED", now = 9_000L,
        )
        assertEquals("EUR", edited.currencyCode)
        assertEquals(1_000L, edited.createdAt)
        assertEquals(7L, edited.id)
        assertEquals("Lunch", edited.description)
        assertEquals(0, edited.amount.compareTo(BigDecimal("45")))
        assertEquals(2L, edited.paidByFriendId)
        assertEquals(SplitType.EXACT, edited.splitType)

        val fresh = GroupExpenseForm.expenseToSave(
            null, groupId = 1L, description = "Taxi", amount = BigDecimal("20"),
            paidByFriendId = null, splitType = SplitType.EQUAL, defaultCurrency = "AED", now = 9_000L,
        )
        assertEquals("AED", fresh.currencyCode)
        assertEquals(9_000L, fresh.createdAt)
        assertEquals(0L, fresh.id)
    }

    @Test
    fun `a double tap on Record claims the same key, a later identical debt does not`() {
        val item = GroupExpenseForm.CurrencySettlement(
            "AED", DebtSimplifier.Settlement<Long?>(from = 2L, to = null, amount = BigDecimal("60")),
        )
        val once = WriteOnce<GroupExpenseForm.RecordKey>()
        assertTrue(once.claim(GroupExpenseForm.RecordKey(item, expenseCount = 3)))
        assertFalse(once.claim(GroupExpenseForm.RecordKey(item, expenseCount = 3)))
        // After the settlement and new expenses, the same debt again is a new write.
        assertTrue(once.claim(GroupExpenseForm.RecordKey(item, expenseCount = 6)))
    }
}

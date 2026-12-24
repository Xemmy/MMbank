package com.xemmy.mmbank.data.repository

import com.xemmy.mmbank.domain.ledger.LedgerChangeDiff
import com.xemmy.mmbank.domain.model.AssignmentSource
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TypedRowTest {

    private val typed = Transaction(
        accountId = 1, amount = BigDecimal("50"), currencyCode = "AED", direction = TransactionDirection.DEBIT,
        source = TransactionSource.MANUAL, timestampMillis = 0,
    )

    @Test
    fun `a balance corrected in Demo mode is written to the sample account's history`() {
        fun line(demo: Boolean) = LedgerChangeDiff.adjusted(typedRow(typed, demo), { "Cash" }, 1L).single()
        assertTrue(line(demo = true).isDemo)
        assertFalse(line(demo = false).isDemo)
    }

    @Test
    fun `a category without a word about it is the user's own`() {
        assertEquals(AssignmentSource.USER, typedRow(typed.copy(categoryId = 3), demo = false).categorySource)
        assertEquals(
            AssignmentSource.LEARNED,
            typedRow(typed.copy(categoryId = 3, categorySource = AssignmentSource.LEARNED), demo = false).categorySource,
        )
        assertEquals(typed, typedRow(typed, demo = false))
    }
}

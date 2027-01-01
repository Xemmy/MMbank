package com.xemmy.mmbank.domain.usecase

import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShopSuggestionsTest {

    private fun tx(
        merchant: String?,
        at: Long = 0,
        direction: TransactionDirection = TransactionDirection.DEBIT,
        kind: TransactionKind = TransactionKind.defaultFor(direction),
    ) = Transaction(
        amount = BigDecimal.TEN, currencyCode = "AED", direction = direction, merchant = merchant,
        source = TransactionSource.MANUAL, timestampMillis = at, kind = kind,
    )

    private val shops = ShopSuggestions.index(
        listOf(
            tx("Corner Cafe", at = 1), tx("corner cafe ", at = 5), tx("Blue Cafe", at = 3),
            tx("Decathlon", at = 9), tx("Cafe Nero", at = 2), tx("Cafe Nero", at = 4), tx("Cafe Nero", at = 6),
            tx("Employer", direction = TransactionDirection.CREDIT),
            tx("Transfer", kind = TransactionKind.TRANSFER),
            tx(null), tx(" "),
        ),
        TransactionDirection.DEBIT,
    )

    @Test
    fun `each shop once, as it was last written, spending only`() {
        assertEquals(setOf("corner cafe", "Blue Cafe", "Decathlon", "Cafe Nero"), shops.map { it.name }.toSet())
        assertEquals(2, shops.first { it.name == "corner cafe" }.uses)
    }

    @Test
    fun `a word that starts with what was typed comes first, then the most used, then the latest`() {
        assertEquals(listOf("Cafe Nero", "corner cafe", "Blue Cafe"), ShopSuggestions.matching(shops, "caf"))
        // "ca" is inside "Decathlon" but starts no word of it, so it comes after the others.
        assertEquals(listOf("Cafe Nero", "corner cafe", "Blue Cafe", "Decathlon"), ShopSuggestions.matching(shops, "ca", max = 4))
        assertEquals(3, ShopSuggestions.matching(shops, "ca").size)
    }

    @Test
    fun `nothing for an empty field or a name already typed`() {
        assertTrue(ShopSuggestions.matching(shops, "  ").isEmpty())
        assertTrue(ShopSuggestions.matching(shops, "Decathlon").isEmpty())
        assertTrue(ShopSuggestions.matching(shops, "xyz").isEmpty())
    }

    @Test
    fun `money in is offered who paid before`() {
        val payers = ShopSuggestions.index(listOf(tx("Employer", direction = TransactionDirection.CREDIT)), TransactionDirection.CREDIT)
        assertEquals(listOf("Employer"), ShopSuggestions.matching(payers, "emp"))
    }
}

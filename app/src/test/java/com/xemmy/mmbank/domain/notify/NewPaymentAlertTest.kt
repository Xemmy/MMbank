package com.xemmy.mmbank.domain.notify

import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.CategoryFlow
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewPaymentAlertTest {

    private val now = 1_800_000_000_000L
    private val hour = 60L * 60 * 1000
    private val day = 24 * hour

    private val categories = listOf(
        Category(id = 1, name = "Groceries", icon = "🛒", colorHex = "#4CAF50"),
        Category(id = 2, name = "Dining", icon = "🍽️", colorHex = "#FF7043"),
        Category(id = 3, name = "Transport", icon = "🚕", colorHex = "#29B6F6"),
        Category(id = 4, name = "Salary", icon = "💰", colorHex = "#66BB6A", flow = CategoryFlow.INCOME),
        Category(id = 5, name = "Shopping", icon = "🛍️", colorHex = "#AB47BC"),
        Category(id = 9, name = "Uncategorized", icon = "🏷️", colorHex = "#9E9E9E"),
    )

    private fun tx(
        id: Long = 100,
        merchant: String? = "Qwerty Xyz",
        categoryId: Long? = null,
        source: TransactionSource = TransactionSource.SMS,
        timestampMillis: Long = now,
        direction: TransactionDirection = TransactionDirection.DEBIT,
        kind: TransactionKind = TransactionKind.defaultFor(direction),
        isDemo: Boolean = false,
        excludeFromStats: Boolean = false,
        rawMessage: String? = null,
        needsCategoryApproval: Boolean = false,
        suggestedCategoryName: String? = null,
    ) = Transaction(
        id = id,
        amount = BigDecimal("42.00"),
        currencyCode = "AED",
        direction = direction,
        merchant = merchant,
        source = source,
        rawMessage = rawMessage,
        timestampMillis = timestampMillis,
        categoryId = categoryId,
        kind = kind,
        isDemo = isDemo,
        excludeFromStats = excludeFromStats,
        needsCategoryApproval = needsCategoryApproval,
        suggestedCategoryName = suggestedCategoryName,
    )

    /** An earlier payment, at another shop unless [merchant] says otherwise. */
    private var nextId = 1L
    private fun past(
        categoryId: Long?,
        merchant: String = "Zeta Works",
        ageMillis: Long = day,
        kind: TransactionKind = TransactionKind.SPEND,
        isDemo: Boolean = false,
    ) = tx(
        id = nextId++,
        merchant = merchant,
        categoryId = categoryId,
        timestampMillis = now - ageMillis,
        kind = kind,
        isDemo = isDemo,
    )

    private fun ids(choices: List<NewPaymentAlert.Choice>) = choices.map { it.categoryId }

    // --- shouldSend ---

    @Test fun `a live purchase from a named shop with no category raises the alert`() {
        assertTrue(NewPaymentAlert.shouldSend(tx(), now, enabled = true))
        assertTrue(NewPaymentAlert.shouldSend(tx(source = TransactionSource.PUSH_NOTIFICATION), now, enabled = true))
    }

    @Test fun `nothing is sent while the switch is off`() {
        assertFalse(NewPaymentAlert.shouldSend(tx(), now, enabled = false))
    }

    @Test fun `only a saved, real, still uncategorized purchase qualifies`() {
        assertFalse("not saved yet", NewPaymentAlert.shouldSend(tx(id = 0), now, true))
        assertFalse("Demo", NewPaymentAlert.shouldSend(tx(isDemo = true), now, true))
        assertFalse("already filed", NewPaymentAlert.shouldSend(tx(categoryId = 2), now, true))
        assertFalse("money in", NewPaymentAlert.shouldSend(tx(direction = TransactionDirection.CREDIT), now, true))
        assertFalse("transfer", NewPaymentAlert.shouldSend(tx(kind = TransactionKind.TRANSFER), now, true))
        assertFalse("card payment", NewPaymentAlert.shouldSend(tx(kind = TransactionKind.CARD_PAYMENT), now, true))
        assertFalse("hidden from stats", NewPaymentAlert.shouldSend(tx(excludeFromStats = true), now, true))
        assertFalse("no shop", NewPaymentAlert.shouldSend(tx(merchant = null), now, true))
        assertFalse("blank shop", NewPaymentAlert.shouldSend(tx(merchant = "  "), now, true))
    }

    @Test fun `typed, pasted and synced rows never raise it`() {
        for (source in listOf(TransactionSource.MANUAL, TransactionSource.PASTED, TransactionSource.BINANCE_SYNC)) {
            assertFalse("$source", NewPaymentAlert.shouldSend(tx(source = source), now, true))
        }
    }

    @Test fun `a payment older than two days or from the future is a backlog, not news`() {
        assertTrue(NewPaymentAlert.shouldSend(tx(timestampMillis = now - 48 * hour), now, true))
        assertFalse(NewPaymentAlert.shouldSend(tx(timestampMillis = now - 48 * hour - 1), now, true))
        assertTrue(NewPaymentAlert.shouldSend(tx(timestampMillis = now + 5 * 60 * 1000), now, true))
        assertFalse(NewPaymentAlert.shouldSend(tx(timestampMillis = now + 5 * 60 * 1000 + 1), now, true))
    }

    // --- choices ---

    @Test fun `the shop's own history comes first, most used first`() {
        val history = listOf(
            past(2, merchant = "qwerty xyz "),
            past(2, merchant = "Qwerty Xyz"),
            past(3, merchant = "QWERTY XYZ"),
            past(1), past(1), past(1), past(1),
        )
        assertEquals(listOf(2L, 3L), ids(NewPaymentAlert.choices(tx(), categories, history, now)))
    }

    @Test fun `the suggestion engine's evidence comes next, with no filler from the category list`() {
        val careem = tx(merchant = "Careem Ride", rawMessage = "You spent AED 20 at Careem Ride")
        val choices = NewPaymentAlert.choices(careem, categories, emptyList(), now)
        assertEquals(listOf(NewPaymentAlert.Choice(3, "Transport", "🚕")), choices)
    }

    @Test fun `the categories used most lately fill the rest, ignoring old ones`() {
        val history = listOf(
            past(1), past(1), past(1),
            past(2),
            past(3, ageMillis = 91 * day), past(3, ageMillis = 91 * day),
            past(3, ageMillis = 91 * day), past(3, ageMillis = 91 * day),
        )
        assertEquals(listOf(1L, 2L), ids(NewPaymentAlert.choices(tx(), categories, history, now)))
    }

    @Test fun `a category appears once even when several reasons point to it`() {
        val careem = tx(merchant = "Careem Ride", rawMessage = "You spent AED 20 at Careem Ride")
        val history = listOf(
            past(3, merchant = "Careem Ride"),
            past(3), past(3), past(3),
            past(1), past(1),
        )
        assertEquals(listOf(3L, 1L), ids(NewPaymentAlert.choices(careem, categories, history, now)))
    }

    @Test fun `income categories, Uncategorized, deleted categories, Demo and unfiled rows are never offered`() {
        val history = listOf(
            past(4, merchant = "Qwerty Xyz"), past(4, merchant = "Qwerty Xyz"), past(4, merchant = "Qwerty Xyz"),
            past(9, merchant = "Qwerty Xyz"), past(9, merchant = "Qwerty Xyz"),
            past(99, merchant = "Qwerty Xyz"), past(99, merchant = "Qwerty Xyz"),
            past(5, merchant = "Qwerty Xyz", isDemo = true), past(5, isDemo = true), past(5, isDemo = true),
            past(null, merchant = "Qwerty Xyz"), past(null), past(null),
            past(1, merchant = "Qwerty Xyz"),
        )
        assertEquals(listOf(1L), ids(NewPaymentAlert.choices(tx(), categories, history, now)))
    }

    @Test fun `an AI pick becomes a button only when that category exists`() {
        val pending = tx(needsCategoryApproval = true, suggestedCategoryName = "Pets")
        assertTrue(NewPaymentAlert.choices(pending, categories, emptyList(), now).isEmpty())

        val matching = tx(needsCategoryApproval = true, suggestedCategoryName = "dining")
        assertEquals(listOf(2L), ids(NewPaymentAlert.choices(matching, categories, emptyList(), now)))
    }

    @Test fun `no history and no evidence offers nothing, so the alert shows only More`() {
        assertTrue(NewPaymentAlert.choices(tx(), categories, emptyList(), now).isEmpty())
    }

    @Test fun `the limit caps the buttons`() {
        val history = listOf(past(1), past(1), past(2), past(3))
        assertEquals(listOf(1L), ids(NewPaymentAlert.choices(tx(), categories, history, now, limit = 1)))
        assertEquals(NewPaymentAlert.MAX_CHOICES, NewPaymentAlert.choices(tx(), categories, history, now).size)
    }

    @Test fun `the payment itself does not count as its own shop's history`() {
        val history = listOf(tx(id = 100, categoryId = 2))
        assertTrue(NewPaymentAlert.sameShop(tx(id = 100), history).isEmpty())
    }

    @Test fun `most used counts purchases only, and breaks ties by the newer, then the lower id`() {
        val history = listOf(
            past(1, kind = TransactionKind.TRANSFER), past(1, kind = TransactionKind.TRANSFER),
            past(1, kind = TransactionKind.REFUND),
            past(2, ageMillis = 2 * day),
            past(3, ageMillis = day),
            past(5, ageMillis = day),
        )
        assertEquals(listOf(3L, 5L, 2L), NewPaymentAlert.mostUsed(history, now - 90 * day))
    }
}

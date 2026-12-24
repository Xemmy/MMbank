package com.xemmy.mmbank.ui.screens.rules

import com.xemmy.mmbank.domain.model.ParsingRule
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleDraftTest {

    private val pattern = "You paid (?<amount>\\d+(?:\\.\\d+)?) (?<currency>[A-Z]{3}) at (?<merchant>[^.]+)\\."
    private val draft = RuleDraft(name = "Coffee", pattern = pattern, sampleText = "You paid 46.12 AED at CoffeeShop.")

    private fun RuleDraft.read() = preview(fallbackCurrency = "USD", nowMillis = 0L)

    @Test
    fun `the tester reads the message with the pattern`() {
        val read = draft.read()!!
        assertEquals("46.12", read.amount.toPlainString())
        assertEquals("AED", read.currencyCode)
        assertEquals("CoffeeShop", read.merchant)
    }

    @Test
    fun `a rule can be tested before it has a name`() {
        assertNotNull(draft.copy(name = "").read())
        assertFalse(draft.copy(name = "").canSave)
    }

    @Test
    fun `a sender filter does not make every test say no match`() {
        assertNotNull(draft.copy(senderPattern = "^ADCB$").read())
    }

    @Test
    fun `nothing is read without a message or with a broken pattern`() {
        assertNull(draft.copy(sampleText = " ").read())
        assertNull(draft.copy(pattern = "You paid (?<amount>").read())
        assertNull(draft.copy(pattern = "You paid \\d+").read())
        assertNull(draft.copy(sampleText = "Your statement is ready.").read())
    }

    @Test
    fun `saving is off while the pattern or the sender filter is wrong`() {
        assertTrue(draft.canSave)
        assertNull(draft.copy(pattern = "x").toRule(original = null, id = 0))
        assertNull(draft.copy(senderPattern = "(unclosed").toRule(original = null, id = 0))
    }

    @Test
    fun `an opened rule has no unsaved change until something is typed`() {
        val stored = ParsingRule(
            id = 7,
            name = "Card payment",
            pattern = pattern,
            senderPattern = "ADCB",
            direction = TransactionDirection.CREDIT,
            defaultCurrency = "AED",
            priority = 40,
            sampleText = "You paid 1 AED at A.",
            assignAccountId = 3,
            assignKind = TransactionKind.CARD_PAYMENT,
        )
        val opened = RuleDraft.of(stored)
        assertEquals(opened, RuleDraft.of(stored))
        assertNotEquals(opened, opened.copy(sampleText = ""))
        assertEquals("saving it untouched changes nothing", stored, opened.toRule(original = stored, id = 7))
    }

    @Test
    fun `the priority may be typed in Arabic digits and a blank one is the default`() {
        assertEquals(25, draft.copy(priorityText = "٢٥").toRule(null, 0)!!.priority)
        assertEquals(RuleDraft.DEFAULT_PRIORITY, draft.copy(priorityText = "").toRule(null, 0)!!.priority)
    }

    @Test
    fun `turning the direction round drops a kind that only exists the other way`() {
        val oneWay = TransactionKind.entries.first { it.fixedDirection != null }
        val way = oneWay.fixedDirection!!
        val other = TransactionDirection.entries.first { it != way }
        val picked = draft.copy(direction = way, assignKind = oneWay)
        assertNull(picked.withDirection(other).assignKind)
        assertEquals(oneWay, picked.withDirection(way).assignKind)
        val either = TransactionKind.entries.first { it.fixedDirection == null }
        assertEquals(either, draft.copy(assignKind = either).withDirection(other).assignKind)
    }
}

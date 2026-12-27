package com.xemmy.mmbank.ui.screens.transactions

import com.xemmy.mmbank.domain.ledger.TransferLegs
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransactionEditorFormTest {
    private val zone = ZoneOffset.UTC
    private val now = LocalDateTime.of(2026, 3, 18, 14, 35, 42)
    private val aed = Account(id = 1, name = "Main", type = AccountType.CHECKING, currencyCode = "AED")
    private val usd = Account(id = 2, name = "Dollar", type = AccountType.SAVINGS, currencyCode = "USD")
    private val card = Account(id = 3, name = "Card", type = AccountType.CREDIT_CARD, currencyCode = "AED")
    private val accounts = listOf(aed, usd, card)

    private fun blank() = TransactionEditorForm.initial(null, "AED", zone, now)

    @Test
    fun `a blank form starts now without seconds and is not valid`() {
        val f = blank()
        assertEquals(LocalDate.of(2026, 3, 18), f.date)
        assertEquals(LocalTime.of(14, 35), f.time)
        assertEquals("AED", f.currency)
        assertFalse(f.valid(accounts, isEdit = false, zone = zone))
    }

    @Test
    fun `a new entry belongs to the person new transactions belong to, an edit keeps its own`() {
        assertEquals("Sara", TransactionEditorForm.initial(null, "AED", zone, now, defaultPerson = "Sara").person)
        assertNull(blank().person)
        assertNull(TransactionEditorForm.initial(existing(), "AED", zone, now, defaultPerson = "Sara").person)
        val omars = existing().copy(person = "Omar")
        assertEquals("Omar", TransactionEditorForm.initial(omars, "AED", zone, now, defaultPerson = "Sara").person)
    }

    @Test
    fun `amount and currency decide validity for an ordinary entry`() {
        val f = blank().copy(amount = "12.50")
        assertTrue(f.valid(accounts, false, zone))
        assertFalse(f.copy(amount = "0").valid(accounts, false, zone))
        assertFalse(f.copy(amount = "abc").valid(accounts, false, zone))
        assertFalse(f.copy(currency = "").valid(accounts, false, zone))
        assertFalse(f.copy(currency = "A").valid(accounts, false, zone))
        assertFalse("three signs that are no code", f.copy(currency = "12$").valid(accounts, false, zone))
        assertTrue("a coin", f.copy(currency = "USDT").valid(accounts, false, zone))
    }

    @Test
    fun `kind decides direction, a two-way kind keeps the saved side`() {
        assertEquals(TransactionDirection.DEBIT, blank().direction(null))
        assertEquals(TransactionDirection.CREDIT, blank().copy(kind = TransactionKind.INCOME).direction(null))
        val credit = existing(kind = TransactionKind.ADJUSTMENT, direction = TransactionDirection.CREDIT)
        assertEquals(TransactionDirection.CREDIT, blank().copy(kind = TransactionKind.ADJUSTMENT).direction(credit))
    }

    @Test
    fun `adding a transfer needs two different accounts or one tracked side`() {
        val f = blank().copy(amount = "100", kind = TransactionKind.TRANSFER)
        assertTrue(f.transferMode(isEdit = false))
        assertFalse(f.transferMode(isEdit = true))
        assertEquals("Pick at least one account", f.transferError(accounts, false, zone))
        assertFalse(f.valid(accounts, false, zone))
        assertNull(f.copy(fromAccountId = 1, toAccountId = 3).transferError(accounts, false, zone))
        assertEquals("From and To must be different accounts", f.copy(fromAccountId = 1, toAccountId = 1).transferError(accounts, false, zone))
        assertTrue(f.copy(fromAccountId = 1).valid(accounts, false, zone))
    }

    @Test
    fun `a cross-currency transfer needs the received amount`() {
        val f = blank().copy(amount = "100", kind = TransactionKind.TRANSFER, fromAccountId = 1, toAccountId = 2)
        assertTrue(f.crossCurrency(accounts, false))
        assertEquals("Enter the amount received", f.transferError(accounts, false, zone))
        assertFalse(f.valid(accounts, false, zone))
        val ok = f.copy(toAmount = "27.2")
        assertNull(ok.transferError(accounts, false, zone))
        assertEquals(BigDecimal("27.2"), ok.transferDraft(accounts, false, zone)!!.toAmount)
        assertFalse(f.copy(toAccountId = 3).crossCurrency(accounts, false))
    }

    @Test
    fun `editing never uses transfer mode, so the currency field still counts`() {
        val f = blank().copy(amount = "5", kind = TransactionKind.TRANSFER, currency = "")
        assertFalse(f.valid(accounts, isEdit = true, zone = zone))
        assertTrue(f.copy(currency = "AED").valid(accounts, isEdit = true, zone = zone))
    }

    @Test
    fun `editing keeps the exact saved time of day and fields`() {
        val saved = existing(timestamp = LocalDateTime.of(2026, 1, 5, 9, 7, 31).toInstant(zone).toEpochMilli(), merchant = "Careem", categoryId = 4L, person = "Sam")
        val f = TransactionEditorForm.initial(saved, "AED", zone, now)
        assertEquals(LocalDate.of(2026, 1, 5), f.date)
        assertEquals(LocalTime.of(9, 7, 31), f.time)
        assertEquals("Careem", f.merchant)
        assertEquals(4L, f.categoryOverride)
        assertEquals("Sam", f.person)
        assertEquals(saved.timestampMillis, f.timestamp(zone))
    }

    @Test
    fun `changing the date or time changes the timestamp`() {
        val f = blank()
        val moved = f.copy(date = LocalDate.of(2026, 3, 1), time = LocalTime.of(8, 0))
        assertEquals(LocalDateTime.of(2026, 3, 1, 8, 0).toInstant(zone).toEpochMilli(), moved.timestamp(zone))
    }

    @Test
    fun `saveable round-trip keeps every field`() {
        val f = TransactionEditorForm(
            amount = "12.5", currency = "USD", kind = TransactionKind.TRANSFER, merchant = "x", accountId = 7, person = "Sam",
            categoryOverride = 9, excludeFromStats = true, date = LocalDate.of(2026, 2, 3), time = LocalTime.of(1, 2, 3),
            fromAccountId = 1, toAccountId = 2, toAmount = "3", outside = TransferLegs.OutsideParty.SOMEONE_ELSE,
            note = "for Sam", labelIds = setOf(4L, 9L), repeat = com.xemmy.mmbank.domain.bills.Repeat.MONTHLY,
        )
        assertEquals(f, TransactionEditorForm.fromSaveable(f.toSaveable()))
        assertEquals(blank(), TransactionEditorForm.fromSaveable(blank().toSaveable()))
    }

    @Test
    fun `an edited row starts with its note and labels`() {
        val saved = existing().copy(note = "gift")
        val f = TransactionEditorForm.initial(saved, "AED", zone, now, existingLabelIds = setOf(2L))
        assertEquals("gift", f.note)
        assertEquals(setOf(2L), f.labelIds)
        assertTrue(TransactionEditorForm.initial(null, "AED", zone, now).labelIds.isEmpty())
    }

    @Test
    fun `a bill prefills a new form but never overrides a saved row`() {
        val bill = com.xemmy.mmbank.domain.bills.BillPrefill(BigDecimal("150.50"), "USD", "Gym")
        val f = TransactionEditorForm.initial(null, "AED", zone, now, prefill = bill)
        assertEquals("150.50", f.amount)
        assertEquals("USD", f.currency)
        assertEquals("Gym", f.merchant)
        val saved = TransactionEditorForm.initial(existing().copy(merchant = "Own"), "AED", zone, now, prefill = bill)
        assertEquals("Own", saved.merchant)
        assertEquals("AED", saved.currency)
    }

    @Test
    fun `a new form starts on the default account, an edit keeps its own, even none`() {
        assertEquals(4L, TransactionEditorForm.initial(null, "AED", zone, now, defaultAccountId = 4L).accountId)
        assertNull(TransactionEditorForm.initial(null, "AED", zone, now).accountId)
        val unassigned = existing().copy(accountId = null)
        assertNull(TransactionEditorForm.initial(unassigned, "AED", zone, now, defaultAccountId = 4L).accountId)
        val onSeven = existing().copy(accountId = 7L)
        assertEquals(7L, TransactionEditorForm.initial(onSeven, "AED", zone, now, defaultAccountId = 4L).accountId)
    }

    @Test
    fun `a damaged saved state restores to null instead of crashing`() {
        assertNull(TransactionEditorForm.fromSaveable(listOf("only one")))
        assertNotNull(TransactionEditorForm.fromSaveable(blank().toSaveable()))
    }

    private fun existing(
        kind: TransactionKind = TransactionKind.SPEND,
        direction: TransactionDirection = TransactionDirection.DEBIT,
        timestamp: Long = 0L,
        merchant: String? = null,
        categoryId: Long? = null,
        person: String? = null,
    ) = Transaction(
        amount = BigDecimal("10"), currencyCode = "AED", direction = direction, source = TransactionSource.MANUAL,
        timestampMillis = timestamp, kind = kind, merchant = merchant, categoryId = categoryId, person = person,
    )

    @Test
    fun `a transfer draft carries both the description and the note`() {
        val draft = blank().copy(
            amount = "100", kind = TransactionKind.TRANSFER, fromAccountId = 1, toAccountId = 3,
            merchant = "Rent", note = "rent deposit, refundable",
        ).transferDraft(accounts, isEdit = false, zone = zone)!!
        assertEquals("Rent", draft.note)
        assertEquals("rent deposit, refundable", draft.memo)
    }

    @Test
    fun `the amount field shows cents in full and nothing extra on whole amounts`() {
        assertEquals("85.50", amountForField(java.math.BigDecimal("85.5")))
        assertEquals("85", amountForField(java.math.BigDecimal("85.00")))
        assertEquals("1200", amountForField(java.math.BigDecimal("1.2E+3")))
        assertEquals("0.00012345", amountForField(java.math.BigDecimal("0.000123450")))
        assertEquals("1.234", amountForField(java.math.BigDecimal("1.234")))
    }

    @Test
    fun `a transfer starts from the account a new payment goes to`() {
        val picked = TransactionEditorForm.initial(null, "AED", zone, now, defaultAccountId = 2L)
            .choose(TransactionKind.TRANSFER, accounts)
        assertEquals(2L, picked.fromAccountId)
        assertNull(picked.toAccountId)
        assertEquals("USD", picked.currency)
    }

    @Test
    fun `a card payment also goes to the only card there is`() {
        val start = TransactionEditorForm.initial(null, "AED", zone, now, defaultAccountId = 1L)
        val one = start.choose(TransactionKind.CARD_PAYMENT, accounts)
        assertEquals(1L to 3L, one.fromAccountId to one.toAccountId)
        val two = start.choose(TransactionKind.CARD_PAYMENT, accounts + card.copy(id = 4, name = "Second card"))
        assertNull(two.toAccountId)
        // A card isn't where its own payment comes from.
        val onCard = TransactionEditorForm.initial(null, "AED", zone, now, defaultAccountId = 3L)
            .choose(TransactionKind.CARD_PAYMENT, accounts)
        assertNull(onCard.fromAccountId)
        assertEquals(3L, onCard.toAccountId)
    }

    @Test
    fun `picking a kind keeps what was already picked`() {
        val start = TransactionEditorForm.initial(null, "AED", zone, now, defaultAccountId = 1L)
            .copy(toAccountId = 2L)
        val picked = start.choose(TransactionKind.TRANSFER, accounts)
        assertNull(picked.fromAccountId)
        assertEquals(2L, picked.toAccountId)
        assertEquals(TransactionKind.INCOME, start.choose(TransactionKind.INCOME, accounts).kind)
        // From transfer to card payment, the source stays and the only card is filled in.
        val asTransfer = TransactionEditorForm.initial(null, "AED", zone, now, defaultAccountId = 1L)
            .choose(TransactionKind.TRANSFER, accounts)
        val asPayment = asTransfer.choose(TransactionKind.CARD_PAYMENT, accounts)
        assertEquals(1L to 3L, asPayment.fromAccountId to asPayment.toAccountId)
        // Never the card onto itself.
        val fromCard = start.copy(toAccountId = null, fromAccountId = 3L).choose(TransactionKind.CARD_PAYMENT, accounts)
        assertNull(fromCard.toAccountId)
    }
}

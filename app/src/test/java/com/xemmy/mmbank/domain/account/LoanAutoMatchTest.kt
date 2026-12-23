package com.xemmy.mmbank.domain.account

import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LoanAutoMatchTest {

    private fun loan(id: Long, bank: String? = "ADCB", number: String? = null, due: String? = null, notes: String? = null, type: AccountType = AccountType.LOAN) =
        Account(
            id = id, name = "Loan $id", type = type, currencyCode = "AED",
            bankName = bank, accountNumber = number, nextInstallmentAmount = due?.let(::BigDecimal), loanNotes = notes,
        )

    private fun payment(amount: String = "20835.66", sender: String = "ADCB", ref: String? = "550R217253040167") = Transaction(
        id = 1, amount = BigDecimal(amount), currencyCode = "AED", direction = TransactionDirection.DEBIT,
        merchant = "Loan payment", source = TransactionSource.SMS, sender = sender,
        rawMessage = "Dear Customer, payment of AED $amount has been made in respect of financing facility" +
            (ref?.let { " ref. No. $it" } ?: "") + " on 05-DEC-2026.",
        timestampMillis = 0L,
    )

    @Test
    fun `the facility reference picks the loan`() {
        val accounts = listOf(loan(1, number = "550R217253040167"), loan(2, number = "999R000000000001"))
        assertEquals(1L, LoanAutoMatch.match(accounts, payment()))
    }

    @Test
    fun `a reference matches on the loans last characters or its notes`() {
        assertEquals(2L, LoanAutoMatch.match(listOf(loan(1, number = "1111"), loan(2, number = "40167")), payment()))
        assertEquals(1L, LoanAutoMatch.match(listOf(loan(1, notes = "Facility 550R217253040167, 60 months"), loan(2)), payment()))
    }

    @Test
    fun `no reference falls back to bank and instalment amount`() {
        val accounts = listOf(loan(1, due = "20835.66"), loan(2, due = "1500.00"))
        assertEquals(1L, LoanAutoMatch.match(accounts, payment(ref = null)))
    }

    @Test
    fun `amount within one percent matches`() {
        assertEquals(1L, LoanAutoMatch.match(listOf(loan(1, due = "20900.00"), loan(2, due = "1500.00")), payment(ref = null)))
    }

    @Test
    fun `the only loan at the bank is used when nothing else tells`() {
        assertEquals(1L, LoanAutoMatch.match(listOf(loan(1, due = null), loan(2, bank = "FAB")), payment(ref = null)))
    }

    @Test
    fun `two equally good loans means no link`() {
        assertNull(LoanAutoMatch.match(listOf(loan(1, due = "20835.66"), loan(2, due = "20835.66")), payment(ref = null)))
        assertNull(LoanAutoMatch.match(listOf(loan(1), loan(2)), payment(ref = null)))
    }

    @Test
    fun `with no bank to compare the amount alone decides, when it fits one loan`() {
        // The loan was added without its bank name.
        assertEquals(1L, LoanAutoMatch.match(listOf(loan(1, bank = null, due = "20835.66"), loan(2, bank = null, due = "1500.00")), payment(ref = null)))
        assertNull(LoanAutoMatch.match(listOf(loan(1, bank = null, due = "20835.66"), loan(2, bank = null, due = "20835.66")), payment(ref = null)))
        assertNull("no instalment typed in, nothing to compare", LoanAutoMatch.match(listOf(loan(1, bank = null)), payment(ref = null)))
        // The message names no sender.
        assertEquals(2L, LoanAutoMatch.match(listOf(loan(1, due = "1500.00"), loan(2, bank = "FAB", due = "20835.66")), payment(sender = "", ref = null)))
    }

    @Test
    fun `payments captured before their loan was added are found, linked ones are left alone`() {
        val loans = listOf(loan(7, due = "20835.66"))
        val old = payment(ref = null).copy(id = 11)
        val linked = payment(ref = null).copy(id = 12, loanAccountId = 7)
        val groceries = payment(ref = null).copy(id = 13, merchant = "Carrefour", rawMessage = "Purchase of AED 20835.66 at Carrefour")
        val refund = payment(ref = null).copy(id = 14, direction = TransactionDirection.CREDIT)
        assertEquals(mapOf(11L to 7L), LoanAutoMatch.missingLinks(loans, listOf(old, linked, groceries, refund)))
        assertEquals(emptyMap<Long, Long>(), LoanAutoMatch.missingLinks(emptyList(), listOf(old)))
    }

    @Test
    fun `another banks loan or a non loan account is never matched`() {
        assertNull(LoanAutoMatch.match(listOf(loan(1, bank = "FAB", due = "20835.66")), payment(ref = null)))
        assertNull(LoanAutoMatch.match(listOf(loan(1, type = AccountType.CREDIT_CARD, due = "20835.66")), payment(ref = null)))
        assertNull(LoanAutoMatch.match(emptyList(), payment()))
    }
}

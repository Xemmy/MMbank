package com.xemmy.mmbank.ui.screens.accounts

import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.designsystem.moneyDisplayString
import com.xemmy.mmbank.ui.util.AMOUNT_MASK
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountsFormatTest {

    @Test
    fun `negative balance renders signed`() {
        val b = BigDecimal("-1234.5")
        assertEquals(TransactionKind.SPEND, balanceKind(b))
        assertEquals(1234.5, balanceMagnitude(b), 0.0)
        assertEquals("−1,234.50 USD", moneyDisplayString(balanceMagnitude(b), "USD", balanceKind(b), hidden = false))
    }

    @Test
    fun `positive and zero balances render unsigned`() {
        val b = BigDecimal("10")
        assertEquals(TransactionKind.TRANSFER, balanceKind(b))
        assertEquals(TransactionKind.TRANSFER, balanceKind(BigDecimal.ZERO))
        assertEquals("10.00 USD", moneyDisplayString(balanceMagnitude(b), "USD", balanceKind(b), hidden = false))
    }

    @Test
    fun `hidden balance shows only the mask`() {
        val b = BigDecimal("-99")
        assertEquals(AMOUNT_MASK, moneyDisplayString(balanceMagnitude(b), "USD", balanceKind(b), hidden = true))
    }

    private fun account(name: String, bank: String?, number: String?, type: AccountType = AccountType.CREDIT_CARD) = Account(
        id = 1, name = name, type = type, currencyCode = "AED", openingBalance = BigDecimal.ZERO, createdAt = 0, bankName = bank, accountNumber = number,
    )

    @Test
    fun `an account is described by its bank, its kind and its last digits`() {
        assertEquals(listOf("Emirates NBD", "Credit card", "••4821"), accountDetails(account("Skywards", "Emirates NBD", "5432 1098 4821")))
        assertEquals(listOf("Credit card", "••21"), accountDetails(account("Skywards", " ", " 21 ")))
    }

    @Test
    fun `a bank already in the name is not said twice`() {
        assertEquals(listOf("Credit card"), accountDetails(account("FAB platinum", "fab", null)))
        assertEquals(listOf("Cash wallet"), accountDetails(account("Wallet", null, null, AccountType.CASH)))
    }

    @Test
    fun `a loan leads with what is still owed`() {
        val headline = accountHeadline(AccountType.LOAN, BigDecimal.ZERO, BigDecimal("312400"))
        assertEquals(AccountHeadline(BigDecimal("312400"), stillOwed = true), headline)
    }

    @Test
    fun `a loan with no amount entered or fully paid shows its balance`() {
        val balance = BigDecimal("-500")
        assertEquals(AccountHeadline(balance, false), accountHeadline(AccountType.LOAN, balance, null))
        assertEquals(AccountHeadline(balance, false), accountHeadline(AccountType.LOAN, balance, BigDecimal.ZERO))
    }

    @Test
    fun `other accounts always show their balance`() {
        val balance = BigDecimal("-3200")
        AccountType.entries.filter { it != AccountType.LOAN }.forEach { type ->
            assertEquals(AccountHeadline(balance, false), accountHeadline(type, balance, BigDecimal("999")))
        }
    }
}

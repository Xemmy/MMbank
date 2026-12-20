package com.xemmy.mmbank.domain.account

import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DefaultAccountTest {

    private fun account(id: Long, type: AccountType = AccountType.CHECKING, archived: Boolean = false) =
        Account(id = id, name = "A$id", type = type, currencyCode = "AED", archived = archived)

    @Test
    fun `the last manual account wins while it is open`() {
        val accounts = listOf(account(1), account(2, AccountType.CREDIT_CARD), account(3, AccountType.CASH))
        assertEquals(2L, DefaultAccount.pick(2L, accounts))
    }

    @Test
    fun `an archived or deleted last account falls back to the only spendable one`() {
        assertEquals(1L, DefaultAccount.pick(9L, listOf(account(1), account(2, AccountType.LOAN))))
        assertEquals(1L, DefaultAccount.pick(2L, listOf(account(1), account(2, archived = true))))
    }

    @Test
    fun `with no history the only spendable account is used`() {
        assertEquals(5L, DefaultAccount.pick(null, listOf(account(5, AccountType.CASH), account(6, AccountType.INVESTMENT))))
    }

    @Test
    fun `several spendable accounts and no history leave the choice to the user`() {
        assertNull(DefaultAccount.pick(null, listOf(account(1), account(2, AccountType.CREDIT_CARD))))
    }

    @Test
    fun `a loan or crypto account is kept only when the user chose it`() {
        assertNull(DefaultAccount.pick(null, listOf(account(1, AccountType.LOAN))))
        assertNull(DefaultAccount.pick(null, listOf(account(1, AccountType.CRYPTO_SPOT))))
        assertEquals(1L, DefaultAccount.pick(1L, listOf(account(1, AccountType.LOAN), account(2), account(3))))
    }

    @Test
    fun `no accounts means no default`() {
        assertNull(DefaultAccount.pick(3L, emptyList()))
        assertNull(DefaultAccount.pick(null, listOf(account(1, archived = true))))
    }
}

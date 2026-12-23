package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoanScheduleTest {

    private fun loan(
        id: Long = 7,
        day: Int? = 5,
        instalment: String? = "2500",
        owed: String? = "50000",
        type: AccountType = AccountType.LOAN,
        archived: Boolean = false,
    ) = Account(
        id = id, name = "ADCB loan", type = type, currencyCode = "AED",
        outstandingBalance = owed?.let { BigDecimal(it) }, nextInstallmentAmount = instalment?.let { BigDecimal(it) },
        dueDayOfMonth = day, archived = archived,
    )

    private fun payment(loanId: Long, year: Int, month: Int, day: Int) = Transaction(
        amount = BigDecimal("2500"), currencyCode = "AED", direction = TransactionDirection.DEBIT,
        source = TransactionSource.SMS, timestampMillis = millisOf(year, month, day), loanAccountId = loanId,
    )

    private fun due(today: LocalDate, accounts: List<Account>, txs: List<Transaction> = emptyList()) =
        LoanSchedule.due(accounts, txs, today, UTC)

    @Test
    fun `an upcoming due day is this month's`() {
        val d = due(LocalDate.of(2026, 12, 3), listOf(loan())).single()
        assertEquals(LocalDate.of(2026, 12, 5), d.dueDate)
        assertEquals(BigDecimal("2500"), d.amount)
        assertEquals("AED", d.currencyCode)
    }

    @Test
    fun `a payment a few days late still reads as due, a long-past one as paid`() {
        assertEquals(LocalDate.of(2026, 12, 5), due(LocalDate.of(2026, 12, 8), listOf(loan())).single().dueDate)
        assertEquals(LocalDate.of(2026, 12, 5), due(LocalDate.of(2026, 12, 10), listOf(loan())).single().dueDate)
        // Six days past with no captured payment: assume it was paid and look to next month.
        assertEquals(LocalDate.of(2027, 1, 5), due(LocalDate.of(2026, 12, 11), listOf(loan())).single().dueDate)
    }

    @Test
    fun `a captured payment moves the next instalment on`() {
        val txs = listOf(payment(7, 2026, 12, 5))
        assertEquals(LocalDate.of(2027, 1, 5), due(LocalDate.of(2026, 12, 8), listOf(loan()), txs).single().dueDate)
        // Last month's payment (Nov 5) is too far back to cover December's instalment.
        val old = listOf(payment(7, 2026, 11, 5))
        assertEquals(LocalDate.of(2026, 12, 5), due(LocalDate.of(2026, 12, 3), listOf(loan()), old).single().dueDate)
        // Another loan's payment does not count.
        assertEquals(LocalDate.of(2026, 12, 5), due(LocalDate.of(2026, 12, 3), listOf(loan()), listOf(payment(8, 2026, 12, 1))).single().dueDate)
    }

    @Test
    fun `a day past the end of a short month clamps to its last day`() {
        assertEquals(LocalDate.of(2027, 2, 28), due(LocalDate.of(2027, 2, 10), listOf(loan(day = 31))).single().dueDate)
    }

    @Test
    fun `only live loans with an instalment, a due day and a balance count`() {
        assertTrue(due(LocalDate.of(2026, 12, 3), listOf(loan(owed = "0"))).isEmpty())
        assertTrue(due(LocalDate.of(2026, 12, 3), listOf(loan(archived = true))).isEmpty())
        assertTrue(due(LocalDate.of(2026, 12, 3), listOf(loan(day = null))).isEmpty())
        assertTrue(due(LocalDate.of(2026, 12, 3), listOf(loan(day = 0))).isEmpty())
        assertTrue(due(LocalDate.of(2026, 12, 3), listOf(loan(instalment = null))).isEmpty())
        assertTrue(due(LocalDate.of(2026, 12, 3), listOf(loan(instalment = "0"))).isEmpty())
        assertTrue(due(LocalDate.of(2026, 12, 3), listOf(loan(type = AccountType.CREDIT_CARD))).isEmpty())
        // A loan with no stated balance still counts: the instalment is known.
        assertEquals(1, due(LocalDate.of(2026, 12, 3), listOf(loan(owed = null))).size)
    }

    @Test
    fun `loans come soonest first`() {
        val later = loan(id = 1, day = 20)
        val sooner = loan(id = 2, day = 6)
        val ids = due(LocalDate.of(2026, 12, 3), listOf(later, sooner)).map { it.dueDate.dayOfMonth }
        assertEquals(listOf(6, 20), ids)
    }

    @Test
    fun `a late payment of last month's instalment does not cover this month's`() {
        // November's instalment (due Nov 5) was paid late on Nov 10: December's is still due.
        val late = listOf(payment(7, 2026, 11, 10))
        assertEquals(LocalDate.of(2026, 12, 5), due(LocalDate.of(2026, 12, 3), listOf(loan()), late).single().dueDate)
        // A payment after the midpoint (Nov 20) is December's paid early.
        val early = listOf(payment(7, 2026, 11, 28))
        assertEquals(LocalDate.of(2027, 1, 5), due(LocalDate.of(2026, 12, 3), listOf(loan()), early).single().dueDate)
    }

    @Test
    fun `an instalment or due day never typed in is read from the loan's own payments`() {
        val txs = listOf(payment(7, 2026, 10, 5), payment(7, 2026, 11, 5))
        val bare = loan(day = null, instalment = null)
        val d = due(LocalDate.of(2026, 12, 1), listOf(bare), txs).single()
        assertEquals(LocalDate.of(2026, 12, 5), d.dueDate)
        assertEquals(BigDecimal("2500"), d.amount)
        // What the user typed wins.
        val typed = due(LocalDate.of(2026, 12, 1), listOf(loan(day = 9, instalment = "2600")), txs).single()
        assertEquals(LocalDate.of(2026, 12, 9), typed.dueDate)
        assertEquals(BigDecimal("2600"), typed.amount)
    }

    @Test
    fun `one payment, or payments that stopped, plan nothing on their own`() {
        val bare = loan(day = null, instalment = null)
        assertTrue(due(LocalDate.of(2026, 12, 1), listOf(bare), listOf(payment(7, 2026, 11, 5))).isEmpty())
        val stopped = listOf(payment(7, 2026, 7, 5), payment(7, 2026, 8, 5))
        assertTrue(due(LocalDate.of(2026, 12, 1), listOf(bare), stopped).isEmpty())
        val otherCurrency = listOf(payment(7, 2026, 10, 5), payment(7, 2026, 11, 5)).map { it.copy(currencyCode = "USD") }
        assertTrue(due(LocalDate.of(2026, 12, 1), listOf(bare), otherCurrency).isEmpty())
    }
}

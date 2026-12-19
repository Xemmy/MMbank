package com.xemmy.mmbank.ui.screens.dashboard

import com.xemmy.mmbank.domain.advice.cat
import com.xemmy.mmbank.domain.advice.debit
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.Bill
import com.xemmy.mmbank.domain.model.PayLaterInstallment
import com.xemmy.mmbank.domain.model.PayLaterPlan
import com.xemmy.mmbank.domain.paylater.PayLaterSummary
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ComputeFinancialHealthTest {

    private val utc = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 8)

    private fun millis(d: LocalDate) = d.atTime(12, 0).atZone(utc).toInstant().toEpochMilli()

    private val checking = AccountRow(Account(id = 1, name = "Checking", type = AccountType.CHECKING, currencyCode = "AED"), 10_000.0, 10_000.0)
    private val card = AccountRow(
        Account(id = 2, name = "Visa", type = AccountType.CREDIT_CARD, currencyCode = "AED", creditLimit = BigDecimal("10000"), dueDayOfMonth = 12),
        -2_000.0, -2_000.0,
    )
    private val loan = AccountRow(
        Account(
            id = 3, name = "Car loan", type = AccountType.LOAN, currencyCode = "AED",
            nextInstallmentAmount = BigDecimal("2500"), outstandingBalance = BigDecimal("40000"), dueDayOfMonth = 20,
        ),
        0.0, 0.0,
    )

    private fun bill(name: String, inDays: Long, amount: String = "300") = Bill(
        name = name, amount = BigDecimal(amount), currencyCode = "AED",
        nextDueDateMillis = millis(today.plusDays(inDays)), createdAt = 0,
    )

    private fun payLaterRow(inDays: Long, amount: String): PayLaterSummary.Row {
        val plan = PayLaterPlan(id = 1, merchant = "Carrefour", totalAmount = BigDecimal("400"), currencyCode = "AED", installmentCount = 4, createdAt = 0)
        val due = today.plusDays(inDays)
        return PayLaterSummary.Row(
            plan, PayLaterInstallment(planId = 1, number = 2, amount = BigDecimal(amount), dueDateMillis = millis(due)), due, inDays,
        )
    }

    private fun health(
        accounts: List<AccountRow> = listOf(checking),
        bills: List<Bill> = emptyList(),
        payLater: List<PayLaterSummary.Row> = emptyList(),
        fixed: Double = 0.0,
        payday: Int? = 28,
        transactions: List<com.xemmy.mmbank.domain.model.Transaction> = emptyList(),
        categories: List<com.xemmy.mmbank.domain.model.Category> = emptyList(),
    ) = computeFinancialHealth(
        accounts = accounts, transactions = transactions, subscriptions = emptyList(), bills = bills, rates = emptyList(),
        baseCurrency = "AED", fixedMonthlyExpenses = fixed, manualPaydayOfMonth = payday, zone = utc, today = today,
        payLater = payLater, categories = categories,
    )

    @Test
    fun `safe to spend holds back what is due before payday and nothing after it`() {
        val cf = health(bills = listOf(bill("Rent", 5), bill("Insurance", 30))).cashFlow!!
        assertEquals(20, cf.daysUntilPayday)
        // Payday is the 28th, 20 days away: only the bill due in 5 days is held back.
        assertEquals(9_700.0, cf.safeToSpend.toDouble(), 0.001)
        assertEquals(485.0, cf.dailyAllowance.toDouble(), 0.001)
    }

    @Test
    fun `card statements, loan instalments and Pay Later are held back too`() {
        val cf = health(
            accounts = listOf(checking, card, loan),
            payLater = listOf(payLaterRow(6, "100")),
        ).cashFlow!!
        // Card 2,000 (due the 12th) + loan 2,500 (the 20th) + Pay Later 100 = 4,600 of the 10,000 cash.
        assertEquals(5_400.0, cf.safeToSpend.toDouble(), 0.001)
        assertEquals(270.0, cf.dailyAllowance.toDouble(), 0.001)
    }

    @Test
    fun `an overdue bill is still money that has to go out before payday`() {
        val cf = health(bills = listOf(bill("Late", -2))).cashFlow!!
        assertEquals(9_700.0, cf.safeToSpend.toDouble(), 0.001)
    }

    @Test
    fun `without a payday there is no forecast`() {
        assertNull(health(payday = null).cashFlow)
    }

    @Test
    fun `liquid cash counts only current, savings and cash accounts`() {
        val m = health(accounts = listOf(checking, card, loan), fixed = 2_000.0).metrics!!
        // 10,000 of cash over 2,000 a month.
        assertEquals(5.0, m.cashRunwayMonths!!, 0.001)
    }

    @Test
    fun `runway falls back to a typical month of needs when no fixed expenses are set`() {
        val needs = (6..11).map { debit("4000", 2026, it, categoryId = 1) }
        val m = health(transactions = needs, categories = listOf(cat(1, "Groceries"))).metrics!!
        assertNotNull(m.cashRunwayMonths)
        assertEquals(2.5, m.cashRunwayMonths!!, 0.001)
        // Nothing to base it on: undefined, not zero.
        assertNull(health().metrics!!.cashRunwayMonths)
        // A figure the user typed in still wins.
        assertEquals(5.0, health(transactions = needs, categories = listOf(cat(1, "Groceries")), fixed = 2_000.0).metrics!!.cashRunwayMonths!!, 0.001)
    }

    @Test
    fun `a foreign card charge after the statement is not held back as a statement due`() {
        // 1 AED = 0.3 USD: the USD 100 charge of 3 Dec is the card's whole 333.333333 balance.
        val visa = AccountRow(card.account.copy(statementCycleDay = 1), -333.333333, -333.333333)
        val charge = debit("100", 2026, 12, currency = "USD", accountId = 2)
            .copy(timestampMillis = millis(LocalDate.of(2026, 12, 3)))
        val cf = computeFinancialHealth(
            accounts = listOf(checking, visa), transactions = listOf(charge), subscriptions = emptyList(), bills = emptyList(),
            rates = listOf(com.xemmy.mmbank.domain.model.ExchangeRate("AED", "USD", BigDecimal("0.3"), 0)),
            baseCurrency = "AED", fixedMonthlyExpenses = 0.0, manualPaydayOfMonth = 28, zone = utc, today = today,
        ).cashFlow!!
        assertEquals(10_000.0, cf.safeToSpend.toDouble(), 0.0001)
    }

    @Test
    fun `on payday, once the salary is in, the coming month's bills are held back`() {
        fun salary(month: Int) = com.xemmy.mmbank.domain.advice.credit("5000", 2026, month)
            .copy(timestampMillis = millis(LocalDate.of(2026, month, 8)))
        val rent = listOf(bill("Rent", 2))
        // Payday is the 8th, today. Paid: the money has to last until 8 January, 31 days.
        val paid = health(payday = 8, bills = rent, transactions = listOf(salary(11), salary(12))).cashFlow!!
        assertEquals(31, paid.daysUntilPayday)
        assertEquals(9_700.0, paid.safeToSpend.toDouble(), 0.001)
        // Not paid yet: payday is still today.
        val waiting = health(payday = 8, bills = rent, transactions = listOf(salary(10), salary(11))).cashFlow!!
        assertEquals(1, waiting.daysUntilPayday)
        assertEquals(10_000.0, waiting.safeToSpend.toDouble(), 0.001)
    }
}

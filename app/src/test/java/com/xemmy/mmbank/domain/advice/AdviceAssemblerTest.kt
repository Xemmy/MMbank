package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.account.CardPaymentReminders
import com.xemmy.mmbank.domain.account.CreditCardStatusCalculator
import com.xemmy.mmbank.domain.advice.AdviceAssembler.AccountBalance
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.Transaction
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdviceAssemblerTest {

    private val today = LocalDate.of(2026, 12, 8)
    private val categories = listOf(cat(1, "Groceries"), cat(2, "Dining"), cat(3, "Uncategorized"))

    private fun account(
        id: Long,
        name: String,
        type: AccountType,
        limit: String? = null,
        apr: Double? = null,
        instalment: String? = null,
        owed: String? = null,
        dueDay: Int? = null,
        maturity: LocalDate? = null,
    ) = Account(
        id = id, name = name, type = type, currencyCode = "AED",
        creditLimit = limit?.let { BigDecimal(it) }, profitRatePa = apr,
        nextInstallmentAmount = instalment?.let { BigDecimal(it) }, outstandingBalance = owed?.let { BigDecimal(it) },
        dueDayOfMonth = dueDay,
        maturityDateMillis = maturity?.atStartOfDay(UTC)?.toInstant()?.toEpochMilli(),
    )

    private fun card(account: Account, status: CreditCardStatusCalculator.Status, due: String, days: Long, utilisation: Double? = null) =
        CardPaymentReminders.CardReminder(
            accountId = account.id, accountName = account.name, currencyCode = "AED",
            status = CreditCardStatusCalculator.CardStatus(
                outstanding = BigDecimal(due), creditLimit = account.creditLimit, available = null, utilisation = utilisation,
                cycleStart = null, statementBalance = BigDecimal(due), paidSinceStatement = BigDecimal.ZERO,
                amountDue = BigDecimal(due), dueDate = today.plusDays(days), daysUntilDue = days,
                spentThisCycle = BigDecimal.ZERO, status = status, estimated = false,
            ),
        )

    /** Jun-Nov: income 10,000 on account 1; groceries 4,000 and dining 4,000 on the card in account 4. */
    private fun sixMonths(): List<Transaction> = (6..11).flatMap { m ->
        listOf(
            credit("10000", 2026, m, accountId = 1),
            debit("4000", 2026, m, categoryId = 1, accountId = 4),
            debit("4000", 2026, m, categoryId = 2, accountId = 4),
        )
    }

    private val checking = account(1, "Checking", AccountType.CHECKING)
    private val savings = account(2, "Savings", AccountType.SAVINGS)
    private val idleCard = account(3, "Idle card", AccountType.CREDIT_CARD, limit = "20000")
    private val usedCard = account(4, "Used card", AccountType.CREDIT_CARD, limit = "10000", apr = 36.0)
    private val loan = account(5, "Car loan", AccountType.LOAN, instalment = "2500", owed = "40000", dueDay = 20)

    private fun inputs(
        txs: List<Transaction> = sixMonths(),
        accounts: List<AccountBalance> = listOf(
            AccountBalance(checking, BigDecimal("8000")),
            AccountBalance(savings, BigDecimal("4000")),
            AccountBalance(idleCard, BigDecimal.ZERO),
            AccountBalance(usedCard, BigDecimal("-2000")),
            AccountBalance(loan, BigDecimal.ZERO),
        ),
        cards: List<CardPaymentReminders.CardReminder> = listOf(card(usedCard, CreditCardStatusCalculator.Status.DUE_SOON, "2000", 3)),
        payday: Int? = 28,
        profile: AdviceProfile = AdviceProfile(),
        backupDays: Long? = 5,
        rates: Map<String, Double> = emptyMap(),
        payLater: List<com.xemmy.mmbank.domain.paylater.PayLaterSummary.Row> = emptyList(),
    ) = AdviceAssembler.Inputs(
        transactions = txs, categories = categories, accounts = accounts, cards = cards,
        bills = emptyList(), subscriptions = emptyList(), payLater = payLater, goals = emptyList(),
        baseCurrency = "AED",
        toBase = { amount, currency -> if (currency == "AED") amount else rates[currency]?.let { amount / it } },
        profile = profile, manualPaydayOfMonth = payday, captureHealthy = true, daysSinceBackup = backupDays,
        today = today, zone = UTC,
    )

    @Test
    fun `cash, obligations, due-before-payday and idle cards come out in the base currency`() {
        val s = AdviceAssembler.assemble(inputs())
        // Only current, savings and cash accounts are liquid.
        assertEquals(12_000.0, s.liquidBalance, 0.001)
        // Loan instalment 2,500 + 5% of card limits (20,000 + 10,000) = 1,500; no Pay Later.
        assertEquals(4_000.0, s.monthlyDebtObligation, 0.001)
        assertEquals(listOf(IdleCard("Idle card", 20_000.0)), s.idleCards)
        // The used card is not idle (it has spending), and one with a balance never is.
        assertEquals(6, s.baselines.monthsOfHistory)
        assertEquals(10_000.0, s.baselines.medianIncome, 0.001)
        assertEquals(8_000.0, s.baselines.medianSpend, 0.001)
        assertEquals(4_000.0, s.baselines.medianNeed, 0.001)
        assertTrue(s.wantTrends.isEmpty()) // under nine months of history
        assertEquals(Confidence.HIGH, s.confidence.level)
    }

    @Test
    fun `payday splits what is due before it from what is not`() {
        val s = AdviceAssembler.assemble(inputs(payday = 28))
        // Payday Dec 28 is 20 days away: the card (3 days, 2,000) and the loan (Dec 20, 2,500).
        assertEquals(20, s.daysToPayday)
        assertEquals(4_500.0, s.dueBeforePayday!!, 0.001)
        // A payday on the 12th is 4 days away: only the card is due before it.
        val early = AdviceAssembler.assemble(inputs(payday = 12))
        assertEquals(4, early.daysToPayday)
        assertEquals(2_000.0, early.dueBeforePayday!!, 0.001)
        // Payday today: only what is due by today, the same figure Home holds back.
        val onTheDay = AdviceAssembler.assemble(inputs(payday = 8))
        assertEquals(0, onTheDay.daysToPayday)
        assertEquals(0.0, onTheDay.dueBeforePayday!!, 0.001)
    }

    @Test
    fun `a card due soon becomes a due input with its own rate, and a known-rate debt`() {
        val s = AdviceAssembler.assemble(inputs())
        assertEquals(listOf(CardDueInput("Used card", 2_000.0, 3, 36.0)), s.cardsDue)
        val debt = s.debts.single()
        assertEquals("Used card", debt.name)
        assertEquals(36.0, debt.aprPercent, 0.0)
        assertEquals(BigDecimal("2000.00"), debt.balance)
        // The loan has no stated rate, so it is not simulated.
        assertTrue(s.debts.none { it.name == "Car loan" })
    }

    @Test
    fun `a card overdue with no rate set is treated at a typical rate and counts as carried`() {
        val noRate = account(4, "Used card", AccountType.CREDIT_CARD, limit = "10000")
        val s = AdviceAssembler.assemble(
            inputs(
                accounts = listOf(AccountBalance(checking, BigDecimal("8000")), AccountBalance(noRate, BigDecimal("-3000"))),
                cards = listOf(card(noRate, CreditCardStatusCalculator.Status.OVERDUE, "3000", -4)),
            ),
        )
        assertEquals(36.0, s.debts.single().aprPercent, 0.0)
        assertEquals(-4L, s.cardsDue.single().daysUntilDue)
        assertNull(s.cardsDue.single().aprPercent)
        val byId = s.health.indicators.associateBy { it.id }
        assertEquals(HealthLevel.VULNERABLE, byId.getValue(IndicatorId.ON_TIME).level)
        // 3,000 carried against a 10,000 month of income.
        assertEquals(HealthLevel.COPING, byId.getValue(IndicatorId.CARDS).level)
    }

    @Test
    fun `a card not overdue and with no rate is not guessed at`() {
        val noRate = account(4, "Used card", AccountType.CREDIT_CARD, limit = "10000")
        val s = AdviceAssembler.assemble(
            inputs(
                accounts = listOf(AccountBalance(checking, BigDecimal("8000")), AccountBalance(noRate, BigDecimal("-3000"))),
                cards = listOf(card(noRate, CreditCardStatusCalculator.Status.DUE, "3000", 10)),
            ),
        )
        assertTrue(s.debts.isEmpty())
    }

    @Test
    fun `emergency months come from cash over a typical month of needs`() {
        val byId = AdviceAssembler.assemble(inputs()).health.indicators.associateBy { it.id }
        // 12,000 of cash against 4,000 of needs: 3 months, short of the default 6.
        assertEquals(3.0, byId.getValue(IndicatorId.EMERGENCY_FUND).value!!, 0.001)
        assertEquals(HealthLevel.COPING, byId.getValue(IndicatorId.EMERGENCY_FUND).level)
        val relaxed = AdviceAssembler.assemble(inputs(profile = AdviceProfile(emergencyMonthsTarget = 3)))
        assertEquals(
            HealthLevel.HEALTHY,
            relaxed.health.indicators.single { it.id == IndicatorId.EMERGENCY_FUND }.level,
        )
    }

    @Test
    fun `uncategorised spending and rows in no account lower the confidence`() {
        // Three quarters of the recent spending has no category: low.
        val messy = sixMonths() + (9..11).map { debit("12000", 2026, it, categoryId = null, accountId = 4) }
        assertEquals(Confidence.LOW, AdviceAssembler.assemble(inputs(txs = messy)).confidence.level)
        // A row that belongs to no account makes it medium.
        val orphan = sixMonths() + debit("10", 2026, 11, categoryId = 1, accountId = null)
        val r = AdviceAssembler.assemble(inputs(txs = orphan)).confidence
        assertEquals(Confidence.MEDIUM, r.level)
        assertTrue(r.fixes.any { it.kind == FixKind.NO_ACCOUNT && it.count == 1 })
    }

    @Test
    fun `a missing exchange rate is counted, never read as zero`() {
        val foreign = sixMonths() + debit("500", 2026, 11, categoryId = 1, currency = "XYZ", accountId = 4)
        val s = AdviceAssembler.assemble(inputs(txs = foreign))
        assertEquals(1, s.baselines.unconvertedRows)
        assertEquals(8_000.0, s.baselines.medianSpend, 0.001)
        assertEquals(Confidence.MEDIUM, s.confidence.level)
    }

    @Test
    fun `a want that has crept up is found once nine months of history exist`() {
        // Mar-Aug dining 1,000 a month, Sep-Nov 1,500; income every month.
        val txs = (3..11).flatMap { m ->
            listOf(credit("10000", 2026, m, accountId = 1), debit(if (m >= 9) "1500" else "1000", 2026, m, categoryId = 2, accountId = 4))
        }
        val trend = AdviceAssembler.assemble(inputs(txs = txs)).wantTrends.single()
        assertEquals("Dining", trend.categoryName)
        assertEquals(1_500.0, trend.recentMedian, 0.001)
        assertEquals(1_000.0, trend.priorMedian, 0.001)
    }

    private fun payLaterRow(planId: Long, number: Int, inDays: Long, amount: String): com.xemmy.mmbank.domain.paylater.PayLaterSummary.Row {
        val plan = com.xemmy.mmbank.domain.model.PayLaterPlan(
            id = planId, merchant = "Shop $planId", totalAmount = BigDecimal("400"), currencyCode = "AED", installmentCount = 4, createdAt = 0,
        )
        val due = today.plusDays(inDays)
        return com.xemmy.mmbank.domain.paylater.PayLaterSummary.Row(
            plan,
            com.xemmy.mmbank.domain.model.PayLaterInstallment(planId = planId, number = number, amount = BigDecimal(amount), dueDateMillis = millisOf(due.year, due.monthValue, due.dayOfMonth)),
            due, inDays,
        )
    }

    @Test
    fun `card use, pay later load and settleable loans reach the snapshot`() {
        val used = account(4, "Used card", AccountType.CREDIT_CARD, limit = "10000", apr = 36.0)
        val carLoan = account(6, "Car loan", AccountType.LOAN, instalment = "1100", owed = "40000", apr = 6.0, maturity = LocalDate.of(2029, 12, 8))
        val s = AdviceAssembler.assemble(
            inputs(
                accounts = listOf(
                    AccountBalance(checking, BigDecimal("8000")), AccountBalance(used, BigDecimal("-2000")), AccountBalance(carLoan, BigDecimal.ZERO),
                ),
                cards = listOf(card(used, CreditCardStatusCalculator.Status.DUE_SOON, "2000", 3, utilisation = 0.2)),
                payLater = listOf(payLaterRow(1, 2, 5, "100"), payLaterRow(2, 1, 10, "150"), payLaterRow(1, 3, 40, "100")),
            ),
        )
        assertEquals(listOf(CardUse("Used card", 0.2)), s.cardUse)
        // Two plans with something left to pay; 250 of it due inside 30 days (the third payment is 40 days out).
        assertEquals(2, s.payLaterPlans)
        assertEquals(250.0, s.payLaterDue30, 0.001)
        // 36 whole months to the end date.
        assertEquals(listOf(LoanInfo("Car loan", 40_000.0, 6.0, 36)), s.loans)
    }

    @Test
    fun `an emergency goal and a goal that is on pace are recognised`() {
        val goal = com.xemmy.mmbank.domain.model.SavingsGoal(
            title = "Emergency fund", targetAmount = BigDecimal("10000"), currentAmount = BigDecimal("5000"),
        )
        val base = inputs()
        val withGoal = AdviceAssembler.Inputs(
            base.transactions, base.categories, base.accounts, base.cards, base.bills, base.subscriptions,
            base.payLater, listOf(goal), base.baseCurrency, base.toBase, base.profile, base.manualPaydayOfMonth,
            base.captureHealthy, base.daysSinceBackup, base.today, base.zone,
        )
        val s = AdviceAssembler.assemble(withGoal)
        assertTrue(s.hasEmergencyGoal)
        // A 2,000 surplus a month closes the 5,000 gap in 3 months: on pace (no target date).
        assertEquals(
            HealthLevel.HEALTHY,
            s.health.indicators.single { it.id == IndicatorId.GOAL }.level,
        )
        assertEquals(HealthLevel.VULNERABLE, AdviceAssembler.assemble(base).health.indicators.single { it.id == IndicatorId.GOAL }.level)
    }
}

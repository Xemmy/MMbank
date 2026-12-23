package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.account.CardPaymentReminders
import com.xemmy.mmbank.domain.account.CreditCardStatusCalculator
import com.xemmy.mmbank.domain.account.DebtCandidates
import com.xemmy.mmbank.domain.account.DebtPayoffSimulator
import com.xemmy.mmbank.domain.intelligence.CashFlowForecaster
import com.xemmy.mmbank.domain.intelligence.GoalForecaster
import com.xemmy.mmbank.domain.intelligence.UpcomingPayments
import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.Bill
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.SavingsGoal
import com.xemmy.mmbank.domain.model.Subscription
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.paylater.PayLaterSummary
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Turns the app's raw data into the [AdviceSnapshot] the rules read: cash on hand, what is due before
 * payday, debts, idle cards, typical months, how trustworthy the data is. Pure (the caller fetches the
 * data and supplies [Inputs.toBase]), so the whole join is JVM-tested. All money comes out in the
 * base currency; anything that cannot be converted is left out and counted, never read as zero.
 */
object AdviceAssembler {

    /** An account and its computed balance in the account's own currency (negative = owed). */
    data class AccountBalance(val account: Account, val balance: BigDecimal)

    class Inputs(
        val transactions: List<Transaction>,
        val categories: List<Category>,
        val accounts: List<AccountBalance>,
        val cards: List<CardPaymentReminders.CardReminder>,
        val bills: List<Bill>,
        val subscriptions: List<Subscription>,
        /** Unpaid Pay Later installments. */
        val payLater: List<PayLaterSummary.Row>,
        val goals: List<SavingsGoal>,
        val baseCurrency: String,
        /** Converts an amount in a currency to the base currency; null when no rate is known. */
        val toBase: (Double, String) -> Double?,
        val profile: AdviceProfile,
        /** The user's own payday (1-31), or null to detect it. */
        val manualPaydayOfMonth: Int?,
        val captureHealthy: Boolean,
        /** Days since the last encrypted backup; null = never. */
        val daysSinceBackup: Long?,
        val today: LocalDate,
        val zone: ZoneId,
        /** Months the user closed ("2026-11", see [MonthlyClose]). */
        val closedMonths: Set<String> = emptySet(),
    )

    /** Used for a card carrying a balance past its due date whose own rate is not set. */
    const val TYPICAL_CARD_APR_PERCENT = 36.0
    private const val IDLE_DAYS = 90L
    private const val RECENT_DAYS = 90L
    private const val TREND_MONTHS = 9
    private val LIQUID = setOf(AccountType.CHECKING, AccountType.SAVINGS, AccountType.CASH)

    fun assemble(i: Inputs): AdviceSnapshot {
        val byId = i.categories.associateBy { it.id }
        val explicit = i.categories.mapNotNull { c -> c.spendKind?.let { c.id to it } }.toMap()
        val toBaseTx: (Transaction) -> Double? = { tx -> i.toBase(tx.amount.toDouble(), tx.currencyCode) }
        val amountToBase: (BigDecimal, String) -> Double? = { amount, currency -> i.toBase(amount.toDouble(), currency) }
        val accounts = i.accounts.map { it.account }

        val baselines = MoneyBaselines.compute(i.transactions, i.categories, toBaseTx, i.today, i.zone, explicit = explicit)

        val liquid = i.accounts
            .filter { it.account.type in LIQUID }
            .sumOf { i.toBase(it.balance.toDouble(), it.account.currencyCode) ?: 0.0 }

        // Everything about to leave: one list shared with the Upcoming payments screen.
        val loans = LoanSchedule.due(accounts, i.transactions, i.today, i.zone)
        val items = UpcomingPayments.build(
            i.bills, i.subscriptions, i.cards, i.today, i.zone,
            UpcomingPayments.DEFAULT_HORIZON_DAYS, i.payLater, loans,
        )
        val committed30 = CommittedOutflows.dueWithin(items, 30, amountToBase)

        val pattern = CashFlowForecaster.detectIncomePattern(i.transactions, i.baseCurrency)
        val payday = CashFlowForecaster.projectNextPayday(pattern, i.manualPaydayOfMonth, i.today, i.zone)
        val daysToPayday = payday?.let { ChronoUnit.DAYS.between(i.today, it).toInt().coerceAtLeast(0) }
        val dueBeforePayday = daysToPayday?.let { CommittedOutflows.dueWithin(items, it.toLong(), amountToBase).amount }

        val aprByAccount = accounts.associate { it.id to it.profitRatePa }
        val cardsDue = i.cards.mapNotNull { c ->
            val days = c.status.daysUntilDue ?: return@mapNotNull null
            if (c.status.amountDue.signum() <= 0) return@mapNotNull null
            val amount = i.toBase(c.status.amountDue.toDouble(), c.currencyCode) ?: return@mapNotNull null
            CardDueInput(c.accountName, amount, days, aprByAccount[c.accountId]?.takeIf { it > 0.0 })
        }

        val overdueCards = i.cards.filter { it.status.status == CreditCardStatusCalculator.Status.OVERDUE }
        val overdueCardIds = overdueCards.map { it.accountId }.toSet()
        val carriedCardBalance = overdueCards.sumOf { i.toBase(it.status.amountDue.toDouble(), it.currencyCode) ?: 0.0 }

        // Debts the payoff simulator can judge: a known rate, or a card carrying a balance past its due date.
        val balances = i.accounts.associate { it.account.id to it.balance }
        val debts = DebtCandidates.build(accounts, balances).mapNotNull { c ->
            val apr = c.aprPercent?.takeIf { it > 0.0 }
                ?: if (c.accountId in overdueCardIds) TYPICAL_CARD_APR_PERCENT else return@mapNotNull null
            val owed = i.toBase(c.owed.toDouble(), c.currencyCode) ?: return@mapNotNull null
            val minimum = i.toBase(c.minimumPayment.toDouble(), c.currencyCode) ?: return@mapNotNull null
            DebtPayoffSimulator.Debt(
                c.accountId, c.name,
                BigDecimal.valueOf(owed).setScale(2, RoundingMode.HALF_UP), apr,
                BigDecimal.valueOf(minimum).setScale(2, RoundingMode.HALF_UP),
            )
        }

        // What lenders count against income each month: loan instalments, 5% of every card limit, Pay Later.
        val loanInstalments = accounts
            .filter { it.type == AccountType.LOAN && !it.archived && (it.outstandingBalance?.signum() ?: 1) > 0 }
            .sumOf { a -> a.nextInstallmentAmount?.takeIf { it.signum() > 0 }?.let { amountToBase(it, a.currencyCode) } ?: 0.0 }
        val cardLimits = accounts
            .filter { it.type == AccountType.CREDIT_CARD && !it.archived }
            .sumOf { a -> a.creditLimit?.takeIf { it.signum() > 0 }?.let { amountToBase(it, a.currencyCode) } ?: 0.0 }
        val payLater30 = items
            .filter { it.kind == UpcomingPayments.Kind.PAY_LATER && it.daysUntil <= 30 }
            .sumOf { item -> item.amount?.let { amountToBase(it, item.currencyCode) } ?: 0.0 }
        val obligation = loanInstalments + AdviceRules.CARD_LIMIT_DBR_SHARE * cardLimits + payLater30

        // Cards with a limit, nothing owed and no spending for 90 days: borrowing room that could be closed.
        val idleSince = i.today.minusDays(IDLE_DAYS).atStartOfDay(i.zone).toInstant().toEpochMilli()
        val idleCards = i.accounts.filter { ab ->
            val a = ab.account
            a.type == AccountType.CREDIT_CARD && !a.archived && (a.creditLimit?.signum() ?: 0) > 0 &&
                ab.balance.signum() >= 0 &&
                i.transactions.none { it.accountId == a.id && it.timestampMillis >= idleSince && LedgerMath.spendSign(it) != 0 }
        }.mapNotNull { ab ->
            ab.account.creditLimit?.let { limit -> amountToBase(limit, ab.account.currencyCode) }?.let { IdleCard(ab.account.name, it) }
        }

        val activeGoals = i.goals.filter { !it.archived }
        val nowMillis = i.today.atStartOfDay(i.zone).toInstant().toEpochMilli()
        val surplus = BigDecimal.valueOf(baselines.medianSurplus)
        val pace = when {
            activeGoals.isEmpty() -> GoalPace.NONE
            activeGoals.any { g ->
                val completion = GoalForecaster.forecast(g, surplus, nowMillis, i.zone).projectedCompletionMillis
                val target = g.targetDateMillis
                completion != null && (target == null || completion <= target)
            } -> GoalPace.ON_TRACK
            else -> GoalPace.BEHIND
        }

        val health = HealthCheck.build(
            HealthCheck.Inputs(
                baselines = baselines,
                liquidBalance = liquid,
                emergencyTargetMonths = i.profile.targetMonths(),
                anyOverdue = items.any { it.daysUntil < 0 },
                monthlyDebtObligation = obligation,
                carriedCardBalance = carriedCardBalance,
                committedNext30Days = committed30.amount,
                goal = pace,
            ),
        )

        val cardUse = i.cards.mapNotNull { c -> c.status.utilisation?.let { CardUse(c.accountName, it) } }
        val payLaterPlans = i.payLater.filter { !it.installment.isPaid }.map { it.plan.id }.toSet().size
        // Loans with a stated balance, rate and end date, for the early-settlement check.
        val loanInfos = accounts.filter { it.type == AccountType.LOAN && !it.archived }.mapNotNull { a ->
            val owed = a.outstandingBalance?.takeIf { it.signum() > 0 } ?: return@mapNotNull null
            val apr = a.profitRatePa?.takeIf { it > 0.0 } ?: return@mapNotNull null
            val maturity = a.maturityDateMillis ?: return@mapNotNull null
            val monthsLeft = ChronoUnit.MONTHS.between(i.today, Instant.ofEpochMilli(maturity).atZone(i.zone).toLocalDate()).toInt()
            val outstanding = amountToBase(owed, a.currencyCode) ?: return@mapNotNull null
            LoanInfo(a.name, outstanding, apr, monthsLeft)
        }

        return AdviceSnapshot(
            baselines = baselines,
            confidence = confidence(i, baselines, committed30.unconverted, byId, explicit, toBaseTx),
            health = health,
            profile = i.profile,
            liquidBalance = liquid,
            hasEmergencyGoal = activeGoals.any { it.title.contains("emergency", ignoreCase = true) },
            cardsDue = cardsDue,
            dueBeforePayday = dueBeforePayday,
            daysToPayday = daysToPayday,
            debts = debts,
            idleCards = idleCards,
            monthlyDebtObligation = obligation,
            wantTrends = wantTrends(i, byId, explicit, toBaseTx),
            cardUse = cardUse,
            payLaterPlans = payLaterPlans,
            payLaterDue30 = payLater30,
            loans = loanInfos,
            lumpyCosts = LumpyCosts.detect(i.transactions, byId, toBaseTx, i.today, i.zone),
            pace = MonthPace.compute(i.transactions, toBaseTx, i.today, i.zone),
            incomeSources = IncomeSources.compute(i.transactions, toBaseTx, i.today, i.zone),
            learning = LearningAccuracy.compute(i.transactions, byId, i.today, i.zone),
            monthToClose = MonthlyClose.reminderMonth(i.today, i.closedMonths) { month ->
                i.transactions.any { !it.isDemo && MonthlyClose.inMonth(it.timestampMillis, month, i.zone) }
            },
            weekday = WeekdayPattern.of(i.transactions, toBaseTx, i.today, i.zone),
        )
    }

    private fun confidence(
        i: Inputs,
        baselines: MoneyBaselines,
        unconvertedDue: Int,
        byId: Map<Long, Category>,
        explicit: Map<Long, SpendKind>,
        toBaseTx: (Transaction) -> Double?,
    ): DataConfidence.Result {
        val since = i.today.minusDays(RECENT_DAYS).atStartOfDay(i.zone).toInstant().toEpochMilli()
        var total = 0.0
        var uncategorised = 0.0
        var categorised = 0.0
        var noKind = 0.0
        i.transactions.forEach { tx ->
            val sign = LedgerMath.spendSign(tx)
            if (sign == 0 || tx.timestampMillis < since) return@forEach
            val value = toBaseTx(tx) ?: return@forEach
            val signed = sign * value
            total += signed
            val category = tx.categoryId?.let { byId[it] }
            if (category == null || SpendKindResolver.isUncategorizedBucket(category)) {
                uncategorised += signed
            } else {
                categorised += signed
                if (SpendKindResolver.resolve(category, byId, explicit) == null) noKind += signed
            }
        }
        return DataConfidence.evaluate(
            DataConfidence.Inputs(
                monthsOfHistory = baselines.monthsOfHistory,
                hasIncome = baselines.medianIncome > 0.0,
                uncategorisedShare = if (total > 0.0) (uncategorised / total).coerceIn(0.0, 1.0) else 0.0,
                unclassifiedKindShare = if (categorised > 0.0) (noKind / categorised).coerceIn(0.0, 1.0) else 0.0,
                rowsNeedingAccount = i.transactions.count { it.needsAccount },
                captureHealthy = i.captureHealthy,
                unconvertedRows = baselines.unconvertedRows + unconvertedDue,
                daysSinceBackup = i.daysSinceBackup,
            ),
        )
    }

    /**
     * Each "want" category's median monthly spend over the latest 3 complete months against the 6 months
     * before, but only once the history spans all 9 months; with less there is nothing to compare against.
     */
    private fun wantTrends(
        i: Inputs,
        byId: Map<Long, Category>,
        explicit: Map<Long, SpendKind>,
        toBaseTx: (Transaction) -> Double?,
    ): List<WantTrend> {
        val lastComplete = YearMonth.from(i.today).minusMonths(1)
        val start = lastComplete.minusMonths((TREND_MONTHS - 1).toLong())
        fun monthOf(tx: Transaction): YearMonth = YearMonth.from(Instant.ofEpochMilli(tx.timestampMillis).atZone(i.zone))
        fun index(m: YearMonth): Int = (m.year * 12 + m.monthValue) - (start.year * 12 + start.monthValue)

        val spending = i.transactions.filter { LedgerMath.spendSign(it) != 0 }
        val first = spending.minOfOrNull { monthOf(it) } ?: return emptyList()
        if (first.isAfter(start)) return emptyList()

        val perCategory = HashMap<Long, DoubleArray>()
        spending.forEach { tx ->
            val id = tx.categoryId ?: return@forEach
            val month = monthOf(tx)
            if (month.isBefore(start) || month.isAfter(lastComplete)) return@forEach
            if (SpendKindResolver.resolve(byId[id], byId, explicit) != SpendKind.WANT) return@forEach
            val value = toBaseTx(tx) ?: return@forEach
            perCategory.getOrPut(id) { DoubleArray(TREND_MONTHS) }[index(month)] += LedgerMath.spendSign(tx) * value
        }
        return perCategory.mapNotNull { (id, months) ->
            val name = byId[id]?.name ?: return@mapNotNull null
            WantTrend(name, MoneyBaselines.median(months.slice(6..8)), MoneyBaselines.median(months.slice(0..5)))
        }
    }
}

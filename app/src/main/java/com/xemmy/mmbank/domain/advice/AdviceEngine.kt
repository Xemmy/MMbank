package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.account.DebtPayoffSimulator
import java.math.BigDecimal

/**
 * The rules that turn an [AdviceSnapshot] into cards. Each rule is one function, returns nothing
 * when it has nothing honest to say, and states the numbers it used ([AdviceFacts]). Thresholds
 * are named constants: the research behind them is in MMbank-ADVICE-PLAN.md.
 */
object AdviceRules {

    /** Typical UAE card rate, used only when the card's own rate is unknown (2-4% a month is common). */
    const val TYPICAL_CARD_MONTHLY_RATE = 0.03
    const val CARD_DUE_WINDOW_DAYS = 7L
    const val HIGH_APR_PERCENT = 15.0
    const val DBR_WARN = 0.40
    const val DBR_CRITICAL = 0.50

    /** Banks count about 5% of each card limit as a monthly obligation, even unused. */
    const val CARD_LIMIT_DBR_SHARE = 0.05
    const val CREEP_RATIO = 1.25
    const val CREEP_MIN_EXCESS = 200.0
    const val SAVINGS_TARGET = 0.10
    private const val MAX_IDLE_CARDS = 3

    fun all(s: AdviceSnapshot): List<Advice> =
        listOfNotNull(fixData(s)) + cardDue(s) +
            listOfNotNull(
                cashShortfall(s), emergencyFund(s), highInterestDebt(s),
                debtBurden(s), savingsRate(s), spendingCreep(s),
            )

    fun fixData(s: AdviceSnapshot): Advice? {
        if (s.confidence.level != Confidence.LOW) return null
        val fix = s.confidence.fixes.firstOrNull { it.kind != FixKind.BACKUP } ?: return null
        return Advice(
            key = "fix_data:${fix.kind.name.lowercase()}",
            tier = 0,
            impact = null,
            action = fix.action,
            facts = AdviceFacts.FixData(fix.kind, fix.count),
        )
    }

    fun cardDue(s: AdviceSnapshot): List<Advice> = s.cardsDue
        .filter { it.amountDue > 0.0 && it.daysUntilDue <= CARD_DUE_WINDOW_DAYS }
        .map { c ->
            val apr = c.aprPercent?.takeIf { it > 0.0 }
            val rate = apr?.let { it / 1200.0 } ?: TYPICAL_CARD_MONTHLY_RATE
            val interest = c.amountDue * rate
            Advice(
                key = AdviceDismissals.cleanKey("card_due:${c.name}"),
                tier = 1,
                impact = interest,
                action = AdviceAction.ACCOUNTS,
                facts = AdviceFacts.CardDue(c.name, c.amountDue, c.daysUntilDue, interest, rateIsTypical = apr == null),
            )
        }

    fun cashShortfall(s: AdviceSnapshot): Advice? {
        val due = s.dueBeforePayday ?: return null
        val days = s.daysToPayday ?: return null
        val shortfall = due - s.liquidBalance
        if (shortfall <= 0.0) return null
        return Advice(
            key = "cash_shortfall",
            tier = 1,
            impact = shortfall,
            action = AdviceAction.UPCOMING_PAYMENTS,
            facts = AdviceFacts.CashShortfall(shortfall, days),
        )
    }

    fun emergencyFund(s: AdviceSnapshot): Advice? {
        val need = s.baselines.medianNeed
        if (need <= 0.0) return null
        val target = s.profile.targetMonths()
        val months = s.liquidBalance / need
        if (months >= target) return null
        val stage = if (months < 1.0) 1 else 2
        val goalAmount = if (stage == 1) need else target * need
        val gap = goalAmount - s.liquidBalance
        if (gap <= 0.0) return null
        val surplus = maxOf(0.0, s.baselines.medianSurplus)
        val perMonth = ceilTo50(maxOf(0.25 * surplus, gap / 12.0))
        return Advice(
            key = "emergency_fund:stage$stage",
            tier = if (stage == 1) 2 else 4,
            impact = gap,
            action = if (s.hasEmergencyGoal) AdviceAction.GOALS else AdviceAction.CREATE_EMERGENCY_GOAL,
            facts = AdviceFacts.EmergencyFund(stage, months, target, goalAmount, gap, perMonth, s.hasEmergencyGoal, !s.profile.isEmpty),
        )
    }

    fun highInterestDebt(s: AdviceSnapshot): Advice? {
        val open = s.debts.filter { it.balance.signum() > 0 }
        val hot = open.filter { it.aprPercent >= HIGH_APR_PERCENT }
        if (hot.isEmpty()) return null
        val extra = BigDecimal.valueOf(0.5 * maxOf(0.0, s.baselines.medianSurplus))
        val budget = DebtPayoffSimulator.minimumBudget(open) + extra
        val (avalanche, snowball) = DebtPayoffSimulator.compare(open, budget)
        val bothPay = avalanche.outcome == DebtPayoffSimulator.Outcome.PAID_OFF &&
            snowball.outcome == DebtPayoffSimulator.Outcome.PAID_OFF
        val saves = if (bothPay) (snowball.totalInterest - avalanche.totalInterest).toDouble().coerceAtLeast(0.0) else null
        val avalancheFirst = avalanche.debts.firstOrNull()
        val snowballFirst = snowball.debts.firstOrNull()?.takeIf { it.id != avalancheFirst?.id }?.name
        return Advice(
            key = "high_interest_debt",
            tier = 3,
            impact = if (avalanche.outcome == DebtPayoffSimulator.Outcome.PAID_OFF) avalanche.totalInterest.toDouble() else null,
            action = AdviceAction.DEBT_PLANNER,
            facts = AdviceFacts.HighInterestDebt(
                debtCount = hot.size,
                totalOwed = hot.sumOf { it.balance.toDouble() },
                avalancheSaves = saves,
                snowballFirst = snowballFirst,
                monthlyBudget = budget.toDouble(),
            ),
        )
    }

    fun debtBurden(s: AdviceSnapshot): Advice? {
        val income = s.baselines.medianIncome
        if (income <= 0.0) return null
        val dbr = s.monthlyDebtObligation / income
        if (dbr < DBR_WARN) return null
        val idle = s.idleCards.sortedByDescending { it.limit }.take(MAX_IDLE_CARDS)
        return Advice(
            key = "debt_burden",
            tier = 3,
            impact = null,
            action = AdviceAction.ACCOUNTS,
            facts = AdviceFacts.DebtBurden(
                dbr = dbr,
                critical = dbr >= DBR_CRITICAL,
                idleCards = idle.map { it.name },
                freedPerMonth = idle.sumOf { it.limit } * CARD_LIMIT_DBR_SHARE,
            ),
        )
    }

    fun savingsRate(s: AdviceSnapshot): Advice? {
        val b = s.baselines
        if (b.medianIncome <= 0.0 || b.monthsOfHistory < 2) return null
        val rate = (b.medianIncome - b.medianSpend) / b.medianIncome
        if (rate >= SAVINGS_TARGET) return null
        val amount = ceilTo50(SAVINGS_TARGET * b.medianIncome)
        return Advice(
            key = "savings_rate",
            tier = 5,
            impact = amount * 12.0,
            action = AdviceAction.GOALS,
            facts = AdviceFacts.SavingsRate(rate * 100.0, amount),
        )
    }

    fun spendingCreep(s: AdviceSnapshot): Advice? {
        val worst = s.wantTrends
            .filter { it.priorMedian > 0.0 && it.recentMedian > it.priorMedian * CREEP_RATIO && it.recentMedian - it.priorMedian > CREEP_MIN_EXCESS }
            .maxByOrNull { it.recentMedian - it.priorMedian } ?: return null
        val yearly = (worst.recentMedian - worst.priorMedian) * 12.0
        return Advice(
            key = AdviceDismissals.cleanKey("creep:${worst.categoryName}"),
            tier = 5,
            impact = yearly,
            action = AdviceAction.BUDGETS,
            facts = AdviceFacts.SpendingCreep(worst.categoryName, worst.recentMedian, worst.priorMedian, yearly),
        )
    }

    /** Rounds up to the next 50, so a suggested monthly amount is a number a person would pick. */
    internal fun ceilTo50(value: Double): Double = if (value <= 0.0) 0.0 else Math.ceil(value / 50.0) * 50.0
}

/** Ranks the rules' cards, hides what the user waved away, and caps the list. */
object AdviceEngine {

    const val MAX_CARDS = 8

    /**
     * With LOW data confidence only the urgent cards (fix the data, a card due, cash short) show:
     * everything else leans on medians that are not trustworthy yet. Then tier, bigger impact first,
     * and a stable key for ties.
     */
    fun build(
        snapshot: AdviceSnapshot,
        dismissals: Map<String, Long>,
        nowMillis: Long,
        max: Int = MAX_CARDS,
    ): List<Advice> {
        val low = snapshot.confidence.level == Confidence.LOW
        return AdviceRules.all(snapshot)
            .filter { !low || it.tier <= 1 }
            .filter { !AdviceDismissals.isHidden(dismissals, it.key, nowMillis) }
            .sortedWith(compareBy<Advice> { it.tier }.thenByDescending { it.impact ?: -1.0 }.thenBy { it.key })
            .take(max)
    }
}

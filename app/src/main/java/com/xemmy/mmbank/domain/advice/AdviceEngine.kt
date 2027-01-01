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

    /** A minimum payment that takes this many months or more is the "minimum-payment trap". */
    const val MINIMUM_TRAP_MONTHS = 24
    const val UTILISATION_WARN = 0.50
    const val PAY_LATER_PLANS_WARN = 3
    const val PAY_LATER_INCOME_SHARE_WARN = 0.10

    /** CBUAE: an early-settlement fee is at most 1% of the balance, capped at AED 10,000 (bank schedules can differ). */
    const val EARLY_SETTLEMENT_FEE_RATE = 0.01
    const val EARLY_SETTLEMENT_FEE_CAP = 10_000.0
    private const val MAX_IDLE_CARDS = 3

    /** A sinking-fund card is skipped when cash already covers the bill plus this many months of needs. */
    const val SINKING_FUND_SPARE_MONTHS = 3.0

    /** Pace: wait until this day of the month, then flag spending this far (ratio and amount) above the usual. */
    const val PACE_MIN_DAY = 7
    const val PACE_RATIO = 1.15
    const val PACE_MIN_EXCESS = 500.0

    /** Income concentration: one payer at or above this share, over at least this many months with income. */
    const val CONCENTRATION_SHARE = 0.85
    const val CONCENTRATION_MIN_MONTHS = 3

    fun all(s: AdviceSnapshot): List<Advice> =
        listOfNotNull(fixData(s)) + cardDue(s) +
            listOfNotNull(
                cashShortfall(s), emergencyFund(s), highInterestDebt(s),
                minimumTrap(s), debtBurden(s), cardUtilisation(s), payLaterStacking(s), earlySettlement(s),
                sinkingFund(s), monthPace(s), incomeConcentration(s), savingsRate(s), spendingCreep(s),
                weekdayPattern(s), monthlyClose(s),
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
        .groupBy { AdviceDismissals.cleanKey(it.name) }.values
        // Two cards can have one name; each still needs a key of its own.
        .flatMap { sameName -> sameName.mapIndexed { i, c -> c to if (i == 0) c.name else "${c.name}#${i + 1}" } }
        .map { (c, id) ->
            val apr = c.aprPercent?.takeIf { it > 0.0 }
            val rate = apr?.let { it / 1200.0 } ?: TYPICAL_CARD_MONTHLY_RATE
            val interest = c.amountDue * rate
            Advice(
                key = AdviceDismissals.cleanKey("card_due:$id"),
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
        // With one debt, or rates that hardly differ, both orders cost the same: nothing to promise then.
        val saves = if (bothPay) (snowball.totalInterest - avalanche.totalInterest).toDouble().takeIf { it >= 1.0 } else null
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

    fun minimumTrap(s: AdviceSnapshot): Advice? {
        val worst = s.debts
            .filter { it.balance.signum() > 0 && it.aprPercent >= HIGH_APR_PERCENT && it.minimumPayment.signum() > 0 }
            .maxByOrNull { it.balance } ?: return null
        val plan = DebtPayoffSimulator.simulate(listOf(worst), worst.minimumPayment, DebtPayoffSimulator.Strategy.AVALANCHE)
        val clears = plan.outcome == DebtPayoffSimulator.Outcome.PAID_OFF
        if (clears && plan.months < MINIMUM_TRAP_MONTHS) return null
        return Advice(
            key = AdviceDismissals.cleanKey("minimum_trap:${worst.name}"),
            tier = 3,
            impact = if (clears) plan.totalInterest.toDouble() else null,
            action = AdviceAction.DEBT_PLANNER,
            facts = AdviceFacts.MinimumTrap(
                debtName = worst.name,
                owed = worst.balance.toDouble(),
                months = if (clears) plan.months else null,
                interest = if (clears) plan.totalInterest.toDouble() else null,
            ),
        )
    }

    fun cardUtilisation(s: AdviceSnapshot): Advice? {
        val worst = s.cardUse.filter { it.utilisation >= UTILISATION_WARN }.maxByOrNull { it.utilisation } ?: return null
        return Advice(
            key = AdviceDismissals.cleanKey("card_utilisation:${worst.name}"),
            tier = 4,
            impact = null,
            action = AdviceAction.ACCOUNTS,
            facts = AdviceFacts.CardUtilisation(worst.name, worst.utilisation),
        )
    }

    fun payLaterStacking(s: AdviceSnapshot): Advice? {
        val income = s.baselines.medianIncome
        val share = if (income > 0.0) s.payLaterDue30 / income else null
        val tooMany = s.payLaterPlans >= PAY_LATER_PLANS_WARN
        val tooMuch = share != null && share >= PAY_LATER_INCOME_SHARE_WARN
        if (!tooMany && !tooMuch) return null
        return Advice(
            key = "pay_later_stacking",
            tier = 4,
            impact = s.payLaterDue30,
            action = AdviceAction.PAY_LATER,
            facts = AdviceFacts.PayLaterStacking(s.payLaterPlans, s.payLaterDue30, share),
        )
    }

    /**
     * Interest left on a loan is approximated as a declining balance: outstanding × rate × years left ÷ 2.
     * It fires only when that is at least twice the fee and the cash on hand covers the balance plus three
     * months of needs, so settling never leaves you exposed.
     */
    fun earlySettlement(s: AdviceSnapshot): Advice? {
        val cashAfter = s.baselines.medianNeed * 3.0
        val best = s.loans
            .filter { it.outstanding > 0.0 && it.aprPercent > 0.0 && it.monthsLeft >= 6 }
            .map { loan ->
                val fee = minOf(loan.outstanding * EARLY_SETTLEMENT_FEE_RATE, EARLY_SETTLEMENT_FEE_CAP)
                val saved = loan.outstanding * (loan.aprPercent / 100.0) * (loan.monthsLeft / 12.0) / 2.0
                Triple(loan, fee, saved)
            }
            .filter { (loan, fee, saved) -> saved >= 2.0 * fee && s.liquidBalance >= loan.outstanding + cashAfter }
            .maxByOrNull { (_, fee, saved) -> saved - fee } ?: return null
        val (loan, fee, saved) = best
        return Advice(
            key = AdviceDismissals.cleanKey("early_settlement:${loan.name}"),
            tier = 4,
            impact = saved - fee,
            action = AdviceAction.ACCOUNTS,
            facts = AdviceFacts.EarlySettlement(loan.name, loan.outstanding, fee, saved),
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

    /** The soonest big regular bill that cash on hand does not comfortably cover: set money aside each month. */
    fun sinkingFund(s: AdviceSnapshot): Advice? {
        val need = s.baselines.medianNeed
        val bill = s.lumpyCosts.firstOrNull { it.liquidShort(s.liquidBalance, need) } ?: return null
        val months = Math.max(1L, Math.ceil(bill.daysUntil / 30.0).toLong())
        val perMonth = ceilTo50(bill.amount / months)
        return Advice(
            key = AdviceDismissals.cleanKey("sinking:${bill.categoryName}"),
            tier = 3,
            impact = bill.amount,
            action = AdviceAction.GOALS,
            facts = AdviceFacts.SinkingFund(bill.categoryName, bill.amount, bill.daysUntil, perMonth),
        )
    }

    private fun LumpyCost.liquidShort(liquid: Double, need: Double): Boolean =
        liquid < amount + SINKING_FUND_SPARE_MONTHS * need

    /** This month's spending so far is well above what the same days usually cost. */
    fun monthPace(s: AdviceSnapshot): Advice? {
        val p = s.pace ?: return null
        if (p.dayOfMonth < PACE_MIN_DAY || p.typicalSoFar <= 0.0 || p.typicalMonth <= 0.0) return null
        val excess = p.spentSoFar - p.typicalSoFar
        if (p.spentSoFar < p.typicalSoFar * PACE_RATIO || excess < PACE_MIN_EXCESS) return null
        return Advice(
            key = "month_pace",
            tier = 4,
            impact = excess,
            action = AdviceAction.BUDGETS,
            facts = AdviceFacts.AbovePace(p.dayOfMonth, p.spentSoFar, p.typicalSoFar, p.projectedMonth, p.typicalMonth),
        )
    }

    /** One payer is nearly all income: a job loss or a lost client would stop everything at once. */
    fun incomeConcentration(s: AdviceSnapshot): Advice? {
        val inc = s.incomeSources ?: return null
        val top = inc.top ?: return null
        if (inc.months < CONCENTRATION_MIN_MONTHS || top.share < CONCENTRATION_SHARE) return null
        val target = s.profile.targetMonths()
        return Advice(
            key = "income_concentration",
            tier = 5,
            impact = null,
            action = AdviceAction.GOALS,
            facts = AdviceFacts.IncomeConcentration(top.name, top.share, inc.months, target),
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

    /** One weekday costs clearly more than the rest ([WeekdayPattern] decides; it only fires above its own thresholds). */
    fun weekdayPattern(s: AdviceSnapshot): Advice? {
        val w = s.weekday ?: return null
        if (w.extra <= 0.0) return null
        return Advice(
            key = AdviceDismissals.cleanKey("weekday:${w.day.name.lowercase()}"),
            tier = 5,
            impact = w.extra * 52.0,
            action = AdviceAction.BUDGETS,
            facts = AdviceFacts.WeekdayCost(w.day, w.extra, w.dayMedian, w.otherMedian, w.weeks),
        )
    }

    fun monthlyClose(s: AdviceSnapshot): Advice? {
        val month = s.monthToClose ?: return null
        return Advice(
            key = AdviceDismissals.cleanKey("close:${MonthlyClose.key(month)}"),
            tier = 5,
            impact = null,
            action = AdviceAction.MONTHLY_CLOSE,
            facts = AdviceFacts.MonthToClose(month),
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

    /**
     * The one card the weekly digest carries (H5): the top of [build], or nothing with LOW data
     * confidence. A card payment due is skipped because the digest already lists payments due this week.
     */
    fun forDigest(snapshot: AdviceSnapshot, dismissals: Map<String, Long>, nowMillis: Long): Advice? {
        if (snapshot.confidence.level == Confidence.LOW) return null
        return build(snapshot, dismissals, nowMillis).firstOrNull { it.facts !is AdviceFacts.CardDue }
    }
}

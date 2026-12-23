package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.account.DebtPayoffSimulator

/** The numbers behind one card, typed so the wording can say them and the engine can be tested. */
sealed interface AdviceFacts {

    data class FixData(val fix: FixKind, val count: Int) : AdviceFacts

    /** A card statement due (or overdue); [interestIfLate] is one month of interest on [amountDue]. */
    data class CardDue(
        val cardName: String,
        val amountDue: Double,
        val daysUntilDue: Long,
        val interestIfLate: Double,
        /** True when the card's own rate is unknown and a typical UAE rate was used. */
        val rateIsTypical: Boolean,
    ) : AdviceFacts

    data class CashShortfall(val shortfall: Double, val daysToPayday: Int) : AdviceFacts

    /** [stage] 1 = build one month of needs, 2 = reach [targetMonths]. */
    data class EmergencyFund(
        val stage: Int,
        val monthsCovered: Double,
        val targetMonths: Int,
        val goalAmount: Double,
        val gap: Double,
        val perMonth: Double,
        val hasGoal: Boolean,
        /** True once the user has answered something in the Money profile, so the target is theirs. */
        val fromProfile: Boolean = false,
    ) : AdviceFacts

    data class HighInterestDebt(
        val debtCount: Int,
        val totalOwed: Double,
        /** Interest saved by avalanche over snowball; null when either plan does not pay off or the saving is under one unit. */
        val avalancheSaves: Double?,
        /** The debt snowball would clear first, when it differs from avalanche's first. */
        val snowballFirst: String?,
        val monthlyBudget: Double,
    ) : AdviceFacts

    data class DebtBurden(
        val dbr: Double,
        val critical: Boolean,
        val idleCards: List<String>,
        /** Monthly borrowing room freed by closing the idle cards (5% of their limits). */
        val freedPerMonth: Double,
    ) : AdviceFacts

    data class SavingsRate(val ratePercent: Double, val payYourselfFirst: Double) : AdviceFacts

    /** A card (or loan) balance at its own minimum payment: [months] is null when the minimum never clears it. */
    data class MinimumTrap(
        val debtName: String,
        val owed: Double,
        val months: Int?,
        val interest: Double?,
    ) : AdviceFacts

    /** [utilisation] is owed over the limit, 0..1 and beyond. */
    data class CardUtilisation(val cardName: String, val utilisation: Double) : AdviceFacts

    data class PayLaterStacking(val plans: Int, val dueIn30Days: Double, val shareOfIncome: Double?) : AdviceFacts

    /** Settling [loanName] early: the bank's fee against the interest left to pay. */
    data class EarlySettlement(
        val loanName: String,
        val outstanding: Double,
        val fee: Double,
        val interestSaved: Double,
    ) : AdviceFacts

    /** A big regular bill coming up: [perMonth] set aside from now reaches [amount] by [daysUntil] days. */
    data class SinkingFund(
        val name: String,
        val amount: Double,
        val daysUntil: Long,
        val perMonth: Double,
    ) : AdviceFacts

    /** This month's spending is running above a typical month at the same point. */
    data class AbovePace(
        val dayOfMonth: Int,
        val spentSoFar: Double,
        val typicalSoFar: Double,
        val projectedMonth: Double,
        val typicalMonth: Double,
    ) : AdviceFacts

    /** One payer is [share] (0..1) of income over [months] complete months. */
    data class IncomeConcentration(val source: String, val share: Double, val months: Int, val targetMonths: Int) : AdviceFacts

    /** Last month is complete and not closed yet (see [MonthlyClose]). */
    data class MonthToClose(val month: java.time.YearMonth) : AdviceFacts

    /** A typical [day] costs [extra] more than a typical other day, over [weeks] weeks ([WeekdayPattern]). */
    data class WeekdayCost(
        val day: java.time.DayOfWeek,
        val extra: Double,
        val dayMedian: Double,
        val otherMedian: Double,
        val weeks: Int,
    ) : AdviceFacts

    data class SpendingCreep(
        val categoryName: String,
        val recent: Double,
        val prior: Double,
        val yearlyCost: Double,
    ) : AdviceFacts
}

/** One card on the Advice screen. Lower [tier] shows first; ties by [impact] (bigger first). */
data class Advice(
    /** Stable across runs, so a snooze or dismissal sticks. Never holds `=` or a line break. */
    val key: String,
    val tier: Int,
    /** Money at stake in the base currency, for ranking; null when there is no honest figure. */
    val impact: Double?,
    val action: AdviceAction,
    val facts: AdviceFacts,
)

/** A card statement now due, in the base currency. */
data class CardDueInput(
    val name: String,
    val amountDue: Double,
    val daysUntilDue: Long,
    /** The card's annual rate in percent, when known. */
    val aprPercent: Double?,
)

/** A card with a limit that has not been used lately: a candidate to close for borrowing room. */
data class IdleCard(val name: String, val limit: Double)

/** How much of a card's limit is in use (owed / limit). */
data class CardUse(val name: String, val utilisation: Double)

/** A loan with a stated balance and rate, for the early-settlement check. */
data class LoanInfo(val name: String, val outstanding: Double, val aprPercent: Double, val monthsLeft: Int)

/** A "want" category's spending, recent vs before. */
data class WantTrend(val categoryName: String, val recentMedian: Double, val priorMedian: Double)

/** Everything the rules read, already in the base currency. Built by the app, judged here. */
data class AdviceSnapshot(
    val baselines: MoneyBaselines,
    val confidence: DataConfidence.Result,
    val health: HealthCheck,
    val profile: AdviceProfile,
    val liquidBalance: Double,
    val hasEmergencyGoal: Boolean,
    val cardsDue: List<CardDueInput>,
    /** Everything due before the next payday; null when no payday is known. */
    val dueBeforePayday: Double?,
    val daysToPayday: Int?,
    val debts: List<DebtPayoffSimulator.Debt>,
    val idleCards: List<IdleCard>,
    val monthlyDebtObligation: Double,
    val wantTrends: List<WantTrend>,
    val cardUse: List<CardUse> = emptyList(),
    /** Pay Later plans with something still to pay, and what falls due in the next 30 days. */
    val payLaterPlans: Int = 0,
    val payLaterDue30: Double = 0.0,
    val loans: List<LoanInfo> = emptyList(),
    /** Big bills that come round every few months, soonest first. */
    val lumpyCosts: List<LumpyCost> = emptyList(),
    /** This month against a typical month at the same point; null with too little history. */
    val pace: MonthPace? = null,
    val incomeSources: IncomeSources? = null,
    val learning: LearningAccuracy? = null,
    /** Last month, while the coach should suggest closing it ([MonthlyClose.reminderMonth]); else null. */
    val monthToClose: java.time.YearMonth? = null,
    /** A weekday that costs clearly more than the others, when there is one ([WeekdayPattern.of]). */
    val weekday: WeekdayPattern.Result? = null,
)

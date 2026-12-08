package com.xemmy.mmbank.domain.advice

enum class Pillar(val label: String) {
    SPEND("Spend"),
    SAVE("Save"),
    BORROW("Borrow"),
    PLAN("Plan"),
}

enum class HealthLevel { HEALTHY, COPING, VULNERABLE, UNKNOWN }

enum class IndicatorId(val pillar: Pillar, val label: String) {
    SAVINGS_RATE(Pillar.SPEND, "Spending less than you earn"),
    ON_TIME(Pillar.SPEND, "Paying on time"),
    EMERGENCY_FUND(Pillar.SAVE, "Emergency savings"),
    SURPLUS_MONTHS(Pillar.SAVE, "Saving month after month"),
    DEBT_BURDEN(Pillar.BORROW, "Debt payments vs income"),
    CARDS(Pillar.BORROW, "Cards paid on time"),
    NEXT_30_DAYS(Pillar.PLAN, "Next 30 days covered"),
    GOAL(Pillar.PLAN, "A goal you are working toward"),
}

enum class GoalPace { NONE, BEHIND, ON_TRACK }

/** One indicator with the number behind it ([value]; meaning depends on [id]) and the bar it was held to. */
data class Indicator(val id: IndicatorId, val level: HealthLevel, val value: Double?, val target: Double? = null)

/**
 * Eight indicators in four pillars (Spend, Save, Borrow, Plan), our own, shaped like the pillars of
 * the Financial Health Network's framework. Deliberately no 0-100 score: "5 of 8 healthy" is honest,
 * a score of 63 is false precision. Indicators that cannot be judged (no income, too little history)
 * read [HealthLevel.UNKNOWN] and are left out of the count. Pure and JVM-testable.
 */
data class HealthCheck(val indicators: List<Indicator>) {

    val healthyCount: Int get() = indicators.count { it.level == HealthLevel.HEALTHY }
    val knownCount: Int get() = indicators.count { it.level != HealthLevel.UNKNOWN }

    fun byPillar(): List<Pair<Pillar, List<Indicator>>> =
        Pillar.entries.map { p -> p to indicators.filter { it.id.pillar == p } }

    data class Inputs(
        val baselines: MoneyBaselines,
        /** Cash-like balances (current, savings, cash) in the base currency. */
        val liquidBalance: Double,
        val emergencyTargetMonths: Int,
        /** Any card, bill or Pay Later payment already past its due date. */
        val anyOverdue: Boolean,
        /** Loan instalments + 5% of every card limit + Pay Later due in 30 days, per month. */
        val monthlyDebtObligation: Double,
        /** Card balances carried past their due date. */
        val carriedCardBalance: Double,
        /** Everything due in the next 30 days (bills, subscriptions, card dues, instalments). */
        val committedNext30Days: Double,
        val goal: GoalPace,
    )

    companion object {
        const val SAVINGS_HEALTHY = 0.10
        const val DBR_HEALTHY = 0.30
        const val DBR_LIMIT = 0.50
        const val SURPLUS_HEALTHY_SHARE = 0.66
        const val SURPLUS_COPING_SHARE = 0.33

        fun build(i: Inputs): HealthCheck {
            val b = i.baselines
            val hasIncome = b.medianIncome > 0.0
            val enoughHistory = b.monthsOfHistory >= 2

            val savings = if (hasIncome && enoughHistory) {
                val rate = (b.medianIncome - b.medianSpend) / b.medianIncome
                Indicator(
                    IndicatorId.SAVINGS_RATE,
                    when {
                        rate >= SAVINGS_HEALTHY -> HealthLevel.HEALTHY
                        rate >= 0.0 -> HealthLevel.COPING
                        else -> HealthLevel.VULNERABLE
                    },
                    rate, SAVINGS_HEALTHY,
                )
            } else {
                Indicator(IndicatorId.SAVINGS_RATE, HealthLevel.UNKNOWN, null)
            }

            val onTime = Indicator(
                IndicatorId.ON_TIME,
                if (i.anyOverdue) HealthLevel.VULNERABLE else HealthLevel.HEALTHY,
                null,
            )

            val emergency = if (b.medianNeed > 0.0) {
                val months = i.liquidBalance / b.medianNeed
                Indicator(
                    IndicatorId.EMERGENCY_FUND,
                    when {
                        months >= i.emergencyTargetMonths -> HealthLevel.HEALTHY
                        months >= 1.0 -> HealthLevel.COPING
                        else -> HealthLevel.VULNERABLE
                    },
                    months, i.emergencyTargetMonths.toDouble(),
                )
            } else {
                Indicator(IndicatorId.EMERGENCY_FUND, HealthLevel.UNKNOWN, null)
            }

            val surplus = if (b.months.size >= 3) {
                val share = b.months.count { it.net > 0.0 }.toDouble() / b.months.size
                Indicator(
                    IndicatorId.SURPLUS_MONTHS,
                    when {
                        share >= SURPLUS_HEALTHY_SHARE -> HealthLevel.HEALTHY
                        share >= SURPLUS_COPING_SHARE -> HealthLevel.COPING
                        else -> HealthLevel.VULNERABLE
                    },
                    share,
                )
            } else {
                Indicator(IndicatorId.SURPLUS_MONTHS, HealthLevel.UNKNOWN, null)
            }

            val debt = if (hasIncome) {
                val dbr = i.monthlyDebtObligation / b.medianIncome
                Indicator(
                    IndicatorId.DEBT_BURDEN,
                    when {
                        dbr < DBR_HEALTHY -> HealthLevel.HEALTHY
                        dbr < DBR_LIMIT -> HealthLevel.COPING
                        else -> HealthLevel.VULNERABLE
                    },
                    dbr, DBR_LIMIT,
                )
            } else {
                Indicator(IndicatorId.DEBT_BURDEN, HealthLevel.UNKNOWN, null)
            }

            val cards = Indicator(
                IndicatorId.CARDS,
                when {
                    i.carriedCardBalance <= 0.0 -> HealthLevel.HEALTHY
                    hasIncome && i.carriedCardBalance < b.medianIncome -> HealthLevel.COPING
                    else -> HealthLevel.VULNERABLE
                },
                i.carriedCardBalance,
            )

            val next30 = if (enoughHistory || i.committedNext30Days > 0.0) {
                Indicator(
                    IndicatorId.NEXT_30_DAYS,
                    when {
                        i.liquidBalance >= i.committedNext30Days + b.medianNeed -> HealthLevel.HEALTHY
                        i.liquidBalance >= i.committedNext30Days -> HealthLevel.COPING
                        else -> HealthLevel.VULNERABLE
                    },
                    i.liquidBalance - i.committedNext30Days,
                )
            } else {
                Indicator(IndicatorId.NEXT_30_DAYS, HealthLevel.UNKNOWN, null)
            }

            val goal = Indicator(
                IndicatorId.GOAL,
                when (i.goal) {
                    GoalPace.ON_TRACK -> HealthLevel.HEALTHY
                    GoalPace.BEHIND -> HealthLevel.COPING
                    GoalPace.NONE -> HealthLevel.VULNERABLE
                },
                null,
            )

            return HealthCheck(listOf(savings, onTime, emergency, surplus, debt, cards, next30, goal))
        }
    }
}

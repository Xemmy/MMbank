package com.xemmy.mmbank.domain.advice

import java.util.Locale

/** The words on one advice card. */
data class RenderedAdvice(
    val title: String,
    val why: String,
    val actionLabel: String,
    /** "How we worked this out": the formula and where the thresholds come from. */
    val how: String,
)

/**
 * Sentences for [Advice], with money formatting injected (so the Dirham symbol and the hidden-balances
 * mask stay a UI concern, the same split as [com.xemmy.mmbank.domain.intelligence.WhatChangedWording]).
 * All amounts are in the base currency.
 */
class AdviceWording(private val money: (Double) -> String) {

    fun render(advice: Advice): RenderedAdvice {
        val label = actionLabel(advice.action)
        return when (val f = advice.facts) {
            is AdviceFacts.FixData -> fixData(f, label)
            is AdviceFacts.CardDue -> RenderedAdvice(
                title = "Pay ${f.cardName}'s ${money(f.amountDue)} " + dueText(f.daysUntilDue),
                why = "Paying the whole statement by its due date avoids about ${money(f.interestIfLate)} of interest next month." +
                    if (f.rateIsTypical) " Your card's rate is not set, so a typical UAE rate of about 3% a month was used." else "",
                actionLabel = label,
                how = "Statement still unpaid × the card's monthly rate (annual rate ÷ 12, or a typical 3% a month when unknown).",
            )
            is AdviceFacts.CashShortfall -> RenderedAdvice(
                title = "You may be ${money(f.shortfall)} short before payday",
                why = "What is due in the next ${f.daysToPayday} days is more than the cash you hold now.",
                actionLabel = label,
                how = "Everything due on or before payday (bills, subscriptions, card dues, instalments) minus your cash and savings.",
            )
            is AdviceFacts.EmergencyFund -> emergency(f, label)
            is AdviceFacts.HighInterestDebt -> RenderedAdvice(
                title = "Pay down high-interest debt first",
                why = "${f.debtCount} debt${if (f.debtCount == 1) "" else "s"} at 15% a year or more, ${money(f.totalOwed)} in all." +
                    (f.avalancheSaves?.let { " Putting extra money on the highest rate first saves about ${money(it)} in interest." } ?: "") +
                    (f.snowballFirst?.let { " Starting with the smallest balance clears $it sooner." } ?: ""),
                actionLabel = label,
                how = "Both payoff orders simulated month by month with your minimums plus half of a typical month's surplus (${money(f.monthlyBudget)} a month).",
            )
            is AdviceFacts.DebtBurden -> RenderedAdvice(
                title = if (f.critical) {
                    "Debt payments are ${pct(f.dbr)} of your income, at or above the 50% bank limit"
                } else {
                    "Debt payments take ${pct(f.dbr)} of your income"
                },
                why = "Banks cap lending at 50% of income." +
                    if (f.idleCards.isNotEmpty()) {
                        " Banks also count about 5% of each card's limit even when unused: closing ${f.idleCards.joinToString(", ")} would free about ${money(f.freedPerMonth)} a month of room."
                    } else {
                        ""
                    },
                actionLabel = label,
                how = "(loan instalments + 5% of every card limit + Pay Later due in 30 days) ÷ a typical month's income. The 50% cap is the Central Bank's; the 5% is common bank practice.",
            )
            is AdviceFacts.MinimumTrap -> minimumTrap(f, label)
            is AdviceFacts.CardUtilisation -> RenderedAdvice(
                title = "${f.cardName} is ${pct(f.utilisation)} used",
                why = "A card used this much leaves little room for an emergency and is a common sign of strain. Keeping it under about a third of the limit is a good rule of thumb.",
                actionLabel = label,
                how = "What you owe on the card divided by its limit. The one-third mark is a rule of thumb, not a bank rule.",
            )
            is AdviceFacts.PayLaterStacking -> RenderedAdvice(
                title = "${f.plans} Pay Later plan${if (f.plans == 1) "" else "s"} running, ${money(f.dueIn30Days)} due in 30 days",
                why = "Splits feel small one at a time but add up." +
                    (f.shareOfIncome?.let { " This is ${pct(it)} of a typical month's income." } ?: "") +
                    " They have no interest, so the risk is overlap: pay the oldest first and hold off on new ones.",
                actionLabel = label,
                how = "Plans with an unpaid payment, and everything they ask for in the next 30 days, against a typical month's income. Flagged at 3 or more plans, or 10% of income.",
            )
            is AdviceFacts.EarlySettlement -> RenderedAdvice(
                title = "Settling ${f.loanName} early could save about ${money(f.interestSaved - f.fee)}",
                why = "About ${money(f.interestSaved)} of interest is left to pay, against a fee of about ${money(f.fee)}. You hold enough cash to settle it and still keep three months of needs.",
                actionLabel = label,
                how = "Interest left is estimated as balance × rate × years left ÷ 2. The fee is at most 1% of the balance, capped at AED 10,000, by Central Bank rules; your contract may say otherwise, so check it with the bank first.",
            )
            is AdviceFacts.SavingsRate -> RenderedAdvice(
                title = "Pay yourself first on payday",
                why = "You keep about ${pct(f.ratePercent / 100.0)} of your income. Moving ${money(f.payYourselfFirst)} to savings the day your salary arrives builds the habit before the month's spending starts.",
                actionLabel = label,
                how = "10% of a typical month's income, rounded up to the next 50. Your typical month is the median of your last complete months.",
            )
            is AdviceFacts.SinkingFund -> RenderedAdvice(
                title = "${f.name}: about ${money(f.amount)} due ${if (f.daysUntil <= 0L) "now" else "in ${f.daysUntil} days"}",
                why = "It comes round regularly. Setting aside ${money(f.perMonth)} a month gets you there without a squeeze.",
                actionLabel = label,
                how = "Your own past ${f.name} payments: charges within 10 days count as one, and the next date is the last one plus your usual gap. Shown when it is due within 5 months and your cash does not already cover it plus 3 months of needs.",
            )
            is AdviceFacts.AbovePace -> RenderedAdvice(
                title = "You are ${money(f.spentSoFar - f.typicalSoFar)} above your usual pace this month",
                why = "By day ${f.dayOfMonth} you have spent ${money(f.spentSoFar)}; a typical month is at ${money(f.typicalSoFar)} by now. " +
                    "If the rest of the month is typical you would finish near ${money(f.projectedMonth)}, against a usual ${money(f.typicalMonth)}.",
                actionLabel = label,
                how = "Your spending through the same day of the month in each of the last 6 complete months (median), against this month so far. Shown from day ${AdviceRules.PACE_MIN_DAY} when you are over by 15% and at least ${money(AdviceRules.PACE_MIN_EXCESS)}.",
            )
            is AdviceFacts.IncomeConcentration -> RenderedAdvice(
                title = "${f.source} is ${pct(f.share)} of your income",
                why = "If it stopped, almost everything would stop with it. A cushion of ${f.targetMonths} months of essential spending is what covers that gap, so it is worth keeping the emergency fund on track.",
                actionLabel = label,
                how = "Credits over the last ${f.months} months with income, grouped by who paid. Shown when one payer is 85% or more of the total.",
            )
            is AdviceFacts.MonthToClose -> RenderedAdvice(
                title = "Close ${monthName(f.month)}",
                why = "Four quick steps: review its transactions, check your balances, confirm its bills and subscriptions, then read the report. A closed month is one you can trust.",
                actionLabel = label,
                how = "Suggested from the 1st to the ${MonthlyClose.REMIND_UNTIL_DAY}th of the month while last month is still open and had transactions.",
            )
            is AdviceFacts.SpendingCreep -> RenderedAdvice(
                title = "${f.categoryName} is up ${money(f.recent - f.prior)} a month",
                why = "It is costing ${money(f.yearlyCost)} a year more than before. A monthly cap of ${money(f.prior)} brings it back.",
                actionLabel = label,
                how = "The median of the last 3 months compared with the 6 months before: flagged when it is up by 25% and by more than ${money(AdviceRules.CREEP_MIN_EXCESS)} a month.",
            )
            is AdviceFacts.WeekdayCost -> {
                val days = dayName(f.day) + "s"
                RenderedAdvice(
                    title = "$days cost you about ${money(f.extra)} more",
                    why = "A typical ${dayName(f.day)} is ${money(f.dayMedian)}, against ${money(f.otherMedian)} on other days, over the last ${f.weeks} weeks. " +
                        "That is about ${money(f.extra * 52.0)} a year. Planning $days ahead, or a weekly cap, keeps it in check.",
                    actionLabel = label,
                    how = "The median spend of each weekday over the last ${WeekdayPattern.WINDOW_DAYS / 7} weeks, days with no spending counted as zero. " +
                        "Flagged when one weekday is at least 1.5 times the other days and ${money(WeekdayPattern.MIN_EXTRA)} more, with at least ${WeekdayPattern.MIN_WEEKS} weeks of history.",
                )
            }
        }
    }

    private fun dayName(day: java.time.DayOfWeek): String =
        day.getDisplayName(java.time.format.TextStyle.FULL, Locale.US)

    private fun minimumTrap(f: AdviceFacts.MinimumTrap, label: String): RenderedAdvice {
        val months = f.months
        val interest = f.interest
        val title = if (months != null) {
            "Paying only the minimum on ${f.debtName} takes ${years(months)}"
        } else {
            "The minimum payment on ${f.debtName} never clears it"
        }
        val cost = if (months != null && interest != null) {
            "${money(f.owed)} at the current minimum costs about ${money(interest)} in interest before it is gone."
        } else {
            "${money(f.owed)} grows faster than the minimum pays it down."
        }
        return RenderedAdvice(
            title = title,
            why = "$cost Paying more than the minimum, even a little, shortens it a lot.",
            actionLabel = label,
            how = "Month-by-month simulation at the card's yearly rate (or a typical 36% when it is not set) with the minimum payment held at today's figure. A bank's minimum usually shrinks with the balance, so the real time can be longer.",
        )
    }

    private fun fixData(f: AdviceFacts.FixData, label: String): RenderedAdvice {
        val (title, why) = when (f.fix) {
            FixKind.HISTORY -> "Give MMbank a little more history" to
                "Advice needs at least 2 complete months of transactions; there ${if (f.count == 1) "is" else "are"} ${f.count} so far."
            FixKind.NO_INCOME -> "No income found yet" to
                "Without income MMbank cannot judge saving or debt. Check that salary messages are captured and filed as income."
            FixKind.UNCATEGORISED -> "${f.count}% of recent spending has no category" to
                "Advice splits your spending into needs and wants. Review the uncategorised rows first."
            FixKind.NO_ACCOUNT -> "${f.count} transactions belong to no account" to
                "Money in no account is in no balance, so cash and savings read too low."
            FixKind.CAPTURE -> "Bank messages may have stopped arriving" to
                "Check that notification access or SMS is still allowed and the app is not being put to sleep."
            FixKind.UNCLASSIFIED_KIND -> "${f.count}% of spending is not marked need or want" to
                "Open your categories and mark each one; the suggested kind is shown."
            FixKind.UNCONVERTED -> "${f.count} transactions could not be converted to your currency" to
                "They are left out of every total until an exchange rate is available."
            FixKind.BACKUP -> "Back up your data" to
                "A recent encrypted backup protects your history and your answers here."
        }
        return RenderedAdvice(
            title = title,
            why = why,
            actionLabel = label,
            how = "Advice is only as good as the data under it, so this comes first when the data looks thin.",
        )
    }

    private fun emergency(f: AdviceFacts.EmergencyFund, label: String): RenderedAdvice {
        val held = String.format(Locale.US, "%.1f", f.monthsCovered.coerceAtLeast(0.0))
        return if (f.stage == 1) {
            RenderedAdvice(
                title = "Build your first month of essentials: ${money(f.goalAmount)}",
                why = "Your cash covers about $held months of needs. Setting aside ${money(f.perMonth)} a month gets you there.",
                actionLabel = label,
                how = "A typical month of needs (groceries, rent, bills, transport, health, loans) from your last complete months; the monthly amount is the larger of a quarter of your usual surplus and the gap spread over 12 months.",
            )
        } else {
            RenderedAdvice(
                title = "Grow your emergency fund to ${f.targetMonths} months",
                why = "Your cash covers about $held months of needs; ${f.targetMonths} is the target. ${money(f.perMonth)} a month closes the ${money(f.gap)} gap. " +
                    if (f.fromProfile) "The target comes from your Money profile." else "Answer a few questions in your Money profile to fit the target to you.",
                actionLabel = label,
                how = "Target months × a typical month of needs. The target comes from your Money profile (visa tied to your job, dependents, income that varies), or your own number.",
            )
        }
    }

    fun actionLabel(action: AdviceAction): String = when (action) {
        AdviceAction.REVIEW_TRANSACTIONS -> "Review transactions"
        AdviceAction.CATEGORIES -> "Open categories"
        AdviceAction.UNASSIGNED_ACTIVITY -> "See these rows"
        AdviceAction.CAPTURE_SETTINGS -> "Fix capture"
        AdviceAction.BACKUP -> "Back up now"
        AdviceAction.UPCOMING_PAYMENTS -> "See upcoming payments"
        AdviceAction.ACCOUNTS -> "Open accounts"
        AdviceAction.DEBT_PLANNER -> "Open debt planner"
        AdviceAction.GOALS -> "Open goals"
        AdviceAction.CREATE_EMERGENCY_GOAL -> "Create the goal"
        AdviceAction.BUDGETS -> "Open budgets"
        AdviceAction.PAY_LATER -> "Open Pay Later"
        AdviceAction.MONEY_PROFILE -> "Tell us about you"
        AdviceAction.DUPLICATES -> "Review duplicates"
        AdviceAction.BILLS -> "Open bills"
        AdviceAction.SUBSCRIPTIONS -> "Open subscriptions"
        AdviceAction.INTEGRITY -> "Check balances"
        AdviceAction.MONTHLY_REPORT -> "Open the report"
        AdviceAction.MONTHLY_CLOSE -> "Close the month"
        AdviceAction.DATA_HEALTH -> "Open data health"
        AdviceAction.NONE -> ""
    }

    private fun dueText(days: Long): String = when {
        days < -1L -> "(was due ${-days} days ago)"
        days == -1L -> "(was due yesterday)"
        days == 0L -> "today"
        days == 1L -> "by tomorrow"
        else -> "by its due date in $days days"
    }

    private fun years(months: Int): String {
        val y = months / 12
        val m = months % 12
        return when {
            y == 0 -> "$m months"
            m == 0 -> if (y == 1) "1 year" else "$y years"
            else -> "${if (y == 1) "1 year" else "$y years"} $m months"
        }
    }

    private fun monthName(month: java.time.YearMonth): String =
        month.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.US)

    private fun pct(share: Double): String = "${Math.round(share * 100.0)}%"
}

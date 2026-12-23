package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.util.BidiText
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
class AdviceWording(
    private val locale: Locale = Locale.US,
    /** The app's translation of an `advice_<key>` string, or null to use the English text kept here. */
    private val lookup: (String) -> String? = { null },
    private val money: (Double) -> String,
) {

    /** One sentence: the translation for [key] when there is one, else the English [en]; both are format strings. */
    private fun t(key: String, en: String, vararg args: Any?): String {
        // Android strips a resource's leading space, so a sentence that continues another keeps it here.
        val lead = if (en.startsWith(" ")) " " else ""
        val template = lookup(key)?.trim() ?: en.trim()
        val values = args.map { it?.toString() ?: "" }.toTypedArray()
        return lead + BidiText.sentence(template, values)
    }

    fun render(advice: Advice): RenderedAdvice {
        val label = actionLabel(advice.action)
        return when (val f = advice.facts) {
            is AdviceFacts.FixData -> fixData(f, label)
            is AdviceFacts.CardDue -> RenderedAdvice(
                title = t("card_due_title", "Pay %1\$s's %2\$s %3\$s", f.cardName, money(f.amountDue), dueText(f.daysUntilDue)),
                why = t("card_due_why", "Paying the whole statement by its due date avoids about %1\$s of interest next month.", money(f.interestIfLate)) +
                    if (f.rateIsTypical) t("card_due_why_typical", " Your card's rate is not set, so a typical UAE rate of about 3%% a month was used.") else "",
                actionLabel = label,
                how = t("card_due_how", "Statement still unpaid × the card's monthly rate (annual rate ÷ 12, or a typical 3%% a month when unknown)."),
            )
            is AdviceFacts.CashShortfall -> RenderedAdvice(
                title = t("shortfall_title", "You may be %1\$s short before payday", money(f.shortfall)),
                why = t("shortfall_why", "What is due in the next %1\$s days is more than the cash you hold now.", f.daysToPayday),
                actionLabel = label,
                how = t("shortfall_how", "Everything due on or before payday (bills, subscriptions, card dues, instalments) minus your cash and savings."),
            )
            is AdviceFacts.EmergencyFund -> emergency(f, label)
            is AdviceFacts.HighInterestDebt -> RenderedAdvice(
                title = t("hi_debt_title", "Pay down high-interest debt first"),
                why = (if (f.debtCount == 1) {
                    t("hi_debt_why_one", "%1\$s debt at 15%% a year or more, %2\$s in all.", f.debtCount, money(f.totalOwed))
                } else {
                    t("hi_debt_why_many", "%1\$s debts at 15%% a year or more, %2\$s in all.", f.debtCount, money(f.totalOwed))
                }) +
                    (f.avalancheSaves?.let { t("hi_debt_avalanche", " Putting extra money on the highest rate first saves about %1\$s in interest.", money(it)) } ?: "") +
                    (f.snowballFirst?.let { t("hi_debt_snowball", " Starting with the smallest balance clears %1\$s sooner.", it) } ?: ""),
                actionLabel = label,
                how = t("hi_debt_how", "Both payoff orders simulated month by month with your minimums plus half of a typical month's surplus (%1\$s a month).", money(f.monthlyBudget)),
            )
            is AdviceFacts.DebtBurden -> RenderedAdvice(
                title = if (f.critical) {
                    t("dbr_title_critical", "Debt payments are %1\$s of your income, at or above the 50%% bank limit", pct(f.dbr))
                } else {
                    t("dbr_title", "Debt payments take %1\$s of your income", pct(f.dbr))
                },
                why = t("dbr_why", "Banks cap lending at 50%% of income.") +
                    if (f.idleCards.isNotEmpty()) {
                        t("dbr_why_idle", " Banks also count about 5%% of each card's limit even when unused: closing %1\$s would free about %2\$s a month of room.", f.idleCards.joinToString(", "), money(f.freedPerMonth))
                    } else {
                        ""
                    },
                actionLabel = label,
                how = t("dbr_how", "(loan instalments + 5%% of every card limit + Pay Later due in 30 days) ÷ a typical month's income. The 50%% cap is the Central Bank's; the 5%% is common bank practice."),
            )
            is AdviceFacts.MinimumTrap -> minimumTrap(f, label)
            is AdviceFacts.CardUtilisation -> RenderedAdvice(
                title = t("util_title", "%1\$s is %2\$s used", f.cardName, pct(f.utilisation)),
                why = t("util_why", "A card used this much leaves little room for an emergency and is a common sign of strain. Keeping it under about a third of the limit is a good rule of thumb."),
                actionLabel = label,
                how = t("util_how", "What you owe on the card divided by its limit. The one-third mark is a rule of thumb, not a bank rule."),
            )
            is AdviceFacts.PayLaterStacking -> RenderedAdvice(
                title = if (f.plans == 1) {
                    t("pl_title_one", "%1\$s Pay Later plan running, %2\$s due in 30 days", f.plans, money(f.dueIn30Days))
                } else {
                    t("pl_title_many", "%1\$s Pay Later plans running, %2\$s due in 30 days", f.plans, money(f.dueIn30Days))
                },
                why = t("pl_why", "Splits feel small one at a time but add up.") +
                    (f.shareOfIncome?.let { t("pl_why_share", " This is %1\$s of a typical month's income.", pct(it)) } ?: "") +
                    t("pl_why_tail", " They have no interest, so the risk is overlap: pay the oldest first and hold off on new ones."),
                actionLabel = label,
                how = t("pl_how", "Plans with an unpaid payment, and everything they ask for in the next 30 days, against a typical month's income. Flagged at 3 or more plans, or 10%% of income."),
            )
            is AdviceFacts.EarlySettlement -> RenderedAdvice(
                title = t("early_title", "Settling %1\$s early could save about %2\$s", f.loanName, money(f.interestSaved - f.fee)),
                why = t("early_why", "About %1\$s of interest is left to pay, against a fee of about %2\$s. You hold enough cash to settle it and still keep three months of needs.", money(f.interestSaved), money(f.fee)),
                actionLabel = label,
                how = t("early_how", "Interest left is estimated as balance × rate × years left ÷ 2. The fee is at most 1%% of the balance, capped at AED 10,000, by Central Bank rules; your contract may say otherwise, so check it with the bank first."),
            )
            is AdviceFacts.SavingsRate -> RenderedAdvice(
                title = t("save_title", "Pay yourself first on payday"),
                why = t("save_why", "You keep about %1\$s of your income. Moving %2\$s to savings the day your salary arrives builds the habit before the month's spending starts.", pct(f.ratePercent / 100.0), money(f.payYourselfFirst)),
                actionLabel = label,
                how = t("save_how", "10%% of a typical month's income, rounded up to the next 50. Your typical month is the median of your last complete months."),
            )
            is AdviceFacts.SinkingFund -> RenderedAdvice(
                title = if (f.daysUntil <= 0L) {
                    t("sink_title_now", "%1\$s: about %2\$s due now", f.name, money(f.amount))
                } else {
                    t("sink_title_days", "%1\$s: about %2\$s due in %3\$s days", f.name, money(f.amount), f.daysUntil)
                },
                why = t("sink_why", "It comes round regularly. Setting aside %1\$s a month gets you there without a squeeze.", money(f.perMonth)),
                actionLabel = label,
                how = t("sink_how", "Your own past %1\$s payments: charges within 10 days count as one, and the next date is the last one plus your usual gap. Shown when it is due within 5 months and your cash does not already cover it plus 3 months of needs.", f.name),
            )
            is AdviceFacts.AbovePace -> RenderedAdvice(
                title = t("pace_title", "You are %1\$s above your usual pace this month", money(f.spentSoFar - f.typicalSoFar)),
                why = t("pace_why", "By day %1\$s you have spent %2\$s; a typical month is at %3\$s by now. If the rest of the month is typical you would finish near %4\$s, against a usual %5\$s.", f.dayOfMonth, money(f.spentSoFar), money(f.typicalSoFar), money(f.projectedMonth), money(f.typicalMonth)),
                actionLabel = label,
                how = t("pace_how", "Your spending through the same day of the month in each of the last 6 complete months (median), against this month so far. Shown from day %1\$s when you are over by 15%% and at least %2\$s.", AdviceRules.PACE_MIN_DAY, money(AdviceRules.PACE_MIN_EXCESS)),
            )
            is AdviceFacts.IncomeConcentration -> RenderedAdvice(
                title = t("income_title", "%1\$s is %2\$s of your income", f.source, pct(f.share)),
                why = t("income_why", "If it stopped, almost everything would stop with it. A cushion of %1\$s months of essential spending is what covers that gap, so it is worth keeping the emergency fund on track.", f.targetMonths),
                actionLabel = label,
                how = t("income_how", "Credits over the last %1\$s months with income, grouped by who paid. Shown when one payer is 85%% or more of the total.", f.months),
            )
            is AdviceFacts.MonthToClose -> RenderedAdvice(
                title = t("close_title", "Close %1\$s", monthName(f.month)),
                why = t("close_why", "Four quick steps: review its transactions, check your balances, confirm its bills and subscriptions, then read the report. A closed month is one you can trust."),
                actionLabel = label,
                how = t("close_how", "Suggested from the 1st to the %1\$sth of the month while last month is still open and had transactions.", MonthlyClose.REMIND_UNTIL_DAY),
            )
            is AdviceFacts.SpendingCreep -> RenderedAdvice(
                title = t("creep_title", "%1\$s is up %2\$s a month", f.categoryName, money(f.recent - f.prior)),
                why = t("creep_why", "It is costing %1\$s a year more than before. A monthly cap of %2\$s brings it back.", money(f.yearlyCost), money(f.prior)),
                actionLabel = label,
                how = t("creep_how", "The median of the last 3 months compared with the 6 months before: flagged when it is up by 25%% and by more than %1\$s a month.", money(AdviceRules.CREEP_MIN_EXCESS)),
            )
            is AdviceFacts.WeekdayCost -> {
                val day = dayName(f.day)
                RenderedAdvice(
                    title = t("weekday_title", "%1\$ss cost you about %2\$s more", day, money(f.extra)),
                    why = t("weekday_why", "A typical %1\$s is %2\$s, against %3\$s on other days, over the last %4\$s weeks. That is about %5\$s a year. Planning %1\$ss ahead, or a weekly cap, keeps it in check.", day, money(f.dayMedian), money(f.otherMedian), f.weeks, money(f.extra * 52.0)),
                    actionLabel = label,
                    how = t("weekday_how", "The median spend of each weekday over the last %1\$s weeks, days with no spending counted as zero. Flagged when one weekday is at least 1.5 times the other days and %2\$s more, with at least %3\$s weeks of history.", WeekdayPattern.WINDOW_DAYS / 7, money(WeekdayPattern.MIN_EXTRA), WeekdayPattern.MIN_WEEKS),
                )
            }
        }
    }

    private fun dayName(day: java.time.DayOfWeek): String =
        day.getDisplayName(java.time.format.TextStyle.FULL, locale)

    private fun minimumTrap(f: AdviceFacts.MinimumTrap, label: String): RenderedAdvice {
        val months = f.months
        val interest = f.interest
        val title = if (months != null) {
            t("trap_title", "Paying only the minimum on %1\$s takes %2\$s", f.debtName, years(months))
        } else {
            t("trap_title_never", "The minimum payment on %1\$s never clears it", f.debtName)
        }
        val cost = if (months != null && interest != null) {
            t("trap_cost", "%1\$s at the current minimum costs about %2\$s in interest before it is gone.", money(f.owed), money(interest))
        } else {
            t("trap_cost_never", "%1\$s grows faster than the minimum pays it down.", money(f.owed))
        }
        return RenderedAdvice(
            title = title,
            why = t("trap_why", "%1\$s Paying more than the minimum, even a little, shortens it a lot.", cost),
            actionLabel = label,
            how = t("trap_how", "Month-by-month simulation at the card's yearly rate (or a typical 36%% when it is not set) with the minimum payment held at today's figure. A bank's minimum usually shrinks with the balance, so the real time can be longer."),
        )
    }

    private fun fixData(f: AdviceFacts.FixData, label: String): RenderedAdvice {
        val (title, why) = when (f.fix) {
            FixKind.HISTORY -> t("fix_history_title", "Give MMbank a little more history") to
                if (f.count == 1) {
                    t("fix_history_why_one", "Advice needs at least 2 complete months of transactions; there is %1\$s so far.", f.count)
                } else {
                    t("fix_history_why_many", "Advice needs at least 2 complete months of transactions; there are %1\$s so far.", f.count)
                }
            FixKind.NO_INCOME -> t("fix_income_title", "No income found yet") to
                t("fix_income_why", "Without income MMbank cannot judge saving or debt. Check that salary messages are captured and filed as income.")
            FixKind.UNCATEGORISED -> t("fix_uncat_title", "%1\$s%% of recent spending has no category", f.count) to
                t("fix_uncat_why", "Advice splits your spending into needs and wants. Review the uncategorised rows first.")
            FixKind.NO_ACCOUNT -> (
                if (f.count == 1) t("fix_noacct_title_one", "1 transaction belongs to no account")
                else t("fix_noacct_title", "%1\$s transactions belong to no account", f.count)
                ) to
                t("fix_noacct_why", "Money in no account is in no balance, so cash and savings read too low.")
            FixKind.CAPTURE -> t("fix_capture_title", "Bank messages may have stopped arriving") to
                t("fix_capture_why", "Check that notification access or SMS is still allowed and the app is not being put to sleep.")
            FixKind.UNCLASSIFIED_KIND -> t("fix_kind_title", "%1\$s%% of spending is not marked need or want", f.count) to
                t("fix_kind_why", "Open your categories and mark each one; the suggested kind is shown.")
            FixKind.UNCONVERTED -> (
                if (f.count == 1) t("fix_fx_title_one", "1 transaction could not be converted to your currency")
                else t("fix_fx_title", "%1\$s transactions could not be converted to your currency", f.count)
                ) to
                t("fix_fx_why", "They are left out of every total until an exchange rate is available.")
            FixKind.BACKUP -> t("fix_backup_title", "Back up your data") to
                t("fix_backup_why", "A recent encrypted backup protects your history and your answers here.")
        }
        return RenderedAdvice(
            title = title,
            why = why,
            actionLabel = label,
            how = t("fix_how", "Advice is only as good as the data under it, so this comes first when the data looks thin."),
        )
    }

    private fun emergency(f: AdviceFacts.EmergencyFund, label: String): RenderedAdvice {
        val held = String.format(Locale.US, "%.1f", f.monthsCovered.coerceAtLeast(0.0))
        return if (f.stage == 1) {
            RenderedAdvice(
                title = t("em1_title", "Build your first month of essentials: %1\$s", money(f.goalAmount)),
                why = t("em1_why", "Your cash covers about %1\$s months of needs. Setting aside %2\$s a month gets you there.", held, money(f.perMonth)),
                actionLabel = label,
                how = t("em1_how", "A typical month of needs (groceries, rent, bills, transport, health, loans) from your last complete months; the monthly amount is the larger of a quarter of your usual surplus and the gap spread over 12 months."),
            )
        } else {
            RenderedAdvice(
                title = t("em2_title", "Grow your emergency fund to %1\$s months", f.targetMonths),
                why = t("em2_why", "Your cash covers about %1\$s months of needs; %2\$s is the target. %3\$s a month closes the %4\$s gap.", held, f.targetMonths, money(f.perMonth), money(f.gap)) +
                    if (f.fromProfile) {
                        t("em2_why_profile", " The target comes from your Money profile.")
                    } else {
                        t("em2_why_ask", " Answer a few questions in your Money profile to fit the target to you.")
                    },
                actionLabel = label,
                how = t("em2_how", "Target months × a typical month of needs. The target comes from your Money profile (visa tied to your job, dependents, income that varies), or your own number."),
            )
        }
    }

    fun actionLabel(action: AdviceAction): String = when (action) {
        AdviceAction.REVIEW_TRANSACTIONS -> t("act_review", "Review transactions")
        AdviceAction.CATEGORIES -> t("act_categories", "Open categories")
        AdviceAction.UNASSIGNED_ACTIVITY -> t("act_unassigned", "See these rows")
        AdviceAction.CAPTURE_SETTINGS -> t("act_capture", "Fix capture")
        AdviceAction.BACKUP -> t("act_backup", "Back up now")
        AdviceAction.UPCOMING_PAYMENTS -> t("act_upcoming", "See upcoming payments")
        AdviceAction.ACCOUNTS -> t("act_accounts", "Open accounts")
        AdviceAction.DEBT_PLANNER -> t("act_debt", "Open debt planner")
        AdviceAction.GOALS -> t("act_goals", "Open goals")
        AdviceAction.CREATE_EMERGENCY_GOAL -> t("act_create_goal", "Create the goal")
        AdviceAction.BUDGETS -> t("act_budgets", "Open budgets")
        AdviceAction.PAY_LATER -> t("act_pay_later", "Open Pay Later")
        AdviceAction.MONEY_PROFILE -> t("act_profile", "Tell us about you")
        AdviceAction.DUPLICATES -> t("act_duplicates", "Review duplicates")
        AdviceAction.BILLS -> t("act_bills", "Open bills")
        AdviceAction.SUBSCRIPTIONS -> t("act_subs", "Open subscriptions")
        AdviceAction.INTEGRITY -> t("act_integrity", "Check balances")
        AdviceAction.MONTHLY_REPORT -> t("act_report", "Open the report")
        AdviceAction.MONTHLY_CLOSE -> t("act_close", "Close the month")
        AdviceAction.DATA_HEALTH -> t("act_data_health", "Open data health")
        AdviceAction.NONE -> ""
    }

    private fun dueText(days: Long): String = when {
        days < -1L -> t("due_past", "(was due %1\$s days ago)", -days)
        days == -1L -> t("due_yesterday", "(was due yesterday)")
        days == 0L -> t("due_today", "today")
        days == 1L -> t("due_tomorrow", "by tomorrow")
        else -> t("due_later", "by its due date in %1\$s days", days)
    }

    private fun years(months: Int): String {
        val y = months / 12
        val m = months % 12
        val yearsPart = if (y == 1) t("span_year", "1 year") else t("span_years", "%1\$s years", y)
        return when {
            y == 0 -> if (m == 1) t("span_month", "1 month") else t("span_months", "%1\$s months", m)
            m == 0 -> yearsPart
            m == 1 -> t("span_both_one", "%1\$s 1 month", yearsPart)
            else -> t("span_both", "%1\$s %2\$s months", yearsPart, m)
        }
    }

    private fun monthName(month: java.time.YearMonth): String =
        month.month.getDisplayName(java.time.format.TextStyle.FULL, locale)

    private fun pct(share: Double): String = "${Math.round(share * 100.0)}%"
}

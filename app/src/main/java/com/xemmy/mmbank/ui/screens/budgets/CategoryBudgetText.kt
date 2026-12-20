package com.xemmy.mmbank.ui.screens.budgets

import com.xemmy.mmbank.domain.budget.CategoryBudgetCalculator.BudgetState
import com.xemmy.mmbank.domain.budget.CategoryBudgetCalculator.CategoryBudgetStatus
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.util.AMOUNT_MASK

/**
 * What one capped category says about its numbers on "Edit categories" and on the Insights budget
 * card. Pure, so the masking is tested without Compose. While Hide balances is on no amount is
 * printed, the bar draws no fill and the colour stays quiet: the bar's length and its amber or red
 * would give the amounts away on their own (the same rule as [budgetLineText] and `PacingGauge`).
 */
internal data class CategoryBudgetText(
    val spent: String,
    val cap: String,
    /** "38.00 AED left" or "over budget"; only the mask while hidden (over vs left would leak too). */
    val status: String,
    /** "Includes 40.00 AED carried over from earlier months"; null with nothing carried over. */
    val carriedOver: String?,
    /** Bar length 0..1 (above 1 once over); always 0 while hidden. */
    val barFraction: Float,
    /** Drives the bar tone and the text colour; UNDER (quiet) while hidden. */
    val state: BudgetState,
)

internal fun categoryBudgetText(status: CategoryBudgetStatus, currency: String, hidden: Boolean): CategoryBudgetText =
    CategoryBudgetText(
        spent = moneyLabel(status.spent, currency, hidden),
        cap = moneyLabel(status.cap, currency, hidden),
        status = when {
            hidden -> AMOUNT_MASK
            status.state == BudgetState.OVER -> "over budget"
            else -> "${moneyLabel(status.remaining, currency, hidden)} left"
        },
        carriedOver = status.carriedOver.takeIf { it.signum() > 0 }?.let {
            "Includes ${moneyLabel(it, currency, hidden)} carried over from earlier months"
        },
        barFraction = if (hidden) 0f else status.fraction.toFloat(),
        state = if (hidden) BudgetState.UNDER else status.state,
    )

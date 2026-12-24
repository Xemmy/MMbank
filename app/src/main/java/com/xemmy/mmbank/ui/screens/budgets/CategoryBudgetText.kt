package com.xemmy.mmbank.ui.screens.budgets

import com.xemmy.mmbank.domain.budget.CategoryBudgetCalculator.BudgetState
import com.xemmy.mmbank.domain.budget.CategoryBudgetCalculator.CategoryBudgetStatus
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.util.AMOUNT_MASK
import com.xemmy.mmbank.ui.util.Say
import java.math.BigDecimal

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

internal fun categoryBudgetText(
    status: CategoryBudgetStatus,
    currency: String,
    hidden: Boolean,
    say: Say = Say.English,
): CategoryBudgetText =
    CategoryBudgetText(
        spent = moneyLabel(status.spent, currency, hidden),
        cap = moneyLabel(status.cap, currency, hidden),
        status = when {
            hidden -> AMOUNT_MASK
            status.state == BudgetState.OVER -> say("category_over_budget", "over budget")
            else -> say("category_budget_left", "%1\$s left", moneyLabel(status.remaining, currency, hidden))
        },
        carriedOver = status.carriedOver.takeIf { it.signum() > 0 }?.let {
            say("category_carried_over", "Includes %1\$s carried over from earlier months", moneyLabel(it, currency, hidden))
        },
        barFraction = if (hidden) 0f else status.fraction.toFloat(),
        state = if (hidden) BudgetState.UNDER else status.state,
    )

/**
 * "Not counted toward caps: 12.50 EUR, 45.00 USD (no exchange rate)", or null when every currency
 * was converted. Currencies are listed alphabetically so the line doesn't reorder between refreshes.
 * While Hide balances is on the codes stay: they name what was left out, not how much.
 */
internal fun uncountedNotice(uncountedByCurrency: Map<String, BigDecimal>, hidden: Boolean, say: Say = Say.English): String? {
    if (uncountedByCurrency.isEmpty()) return null
    val amounts = uncountedByCurrency.toSortedMap().entries.joinToString(", ") { (code, amount) ->
        if (hidden) "$AMOUNT_MASK $code" else moneyLabel(amount, code, hidden)
    }
    return say("category_not_counted", "Not counted toward caps: %1\$s (no exchange rate)", amounts)
}

package com.xemmy.mmbank.ui.screens.budgets

import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.designsystem.moneyLabelWhole
import com.xemmy.mmbank.ui.util.AMOUNT_MASK
import java.math.BigDecimal

/**
 * What one line on the Budgets screen says about its numbers. Pure, so the masking can be tested:
 * while Hide balances is on, no amount is printed and the bar draws no fill, because its length
 * and its warning colour would give the amounts away (the same rule as `PacingGauge`).
 */
internal data class BudgetLineText(
    /** "Spent AED 120.00 this month". */
    val spentSubtitle: String,
    /** The cap; null while none is set, when the row offers "Set" instead. */
    val capLabel: String?,
    /** "AED 30.00 left" / "AED 12.00 over"; only the mask while hidden (over vs left would leak too). Null with no cap. */
    val statusLabel: String?,
    /** Bar length 0..1, always 0 while hidden; null with no cap, so no bar is drawn. */
    val barFraction: Float?,
)

internal fun budgetLineText(spent: Double, cap: Double?, currency: String, hidden: Boolean, say: Say = Say.English): BudgetLineText {
    val barCap = cap?.takeIf { it > 0.0 }
    return BudgetLineText(
        spentSubtitle = say("budgets_spent_this_month", "Spent %1\$s this month", moneyLabel(spent, currency, hidden)),
        capLabel = cap?.let { moneyLabel(it, currency, hidden) },
        statusLabel = when {
            barCap == null -> null
            hidden -> AMOUNT_MASK
            spent > barCap -> say("budgets_over", "%1\$s over", moneyLabel(spent - barCap, currency, hidden))
            else -> say("budgets_left", "%1\$s left", moneyLabel(barCap - spent, currency, hidden))
        },
        barFraction = when {
            barCap == null -> null
            hidden -> 0f
            else -> (spent / barCap).toFloat()
        },
    )
}

/** The cap sheet's "you spend about X a month" line and the button that fills in the suggestion. */
internal data class CapHint(val message: String, val buttonLabel: String, val suggestion: BigDecimal)

/**
 * [basis] is what the category usually costs a month, [suggestion] the cap to offer. While hidden
 * neither number is printed (the button says "Use suggestion"; tapping it still fills the field).
 */
internal fun capHint(basis: BigDecimal, suggestion: BigDecimal, currency: String, hidden: Boolean, say: Say = Say.English): CapHint = CapHint(
    message = say("budgets_cap_basis", "You spend about %1\$s a month", moneyLabel(basis, currency, hidden)),
    buttonLabel = if (hidden) say("budgets_use_suggestion", "Use suggestion") else say("budgets_use_amount", "Use %1\$s", moneyLabelWhole(suggestion.toDouble(), currency, hidden)),
    suggestion = suggestion,
)

package com.xemmy.mmbank.ui.screens.transactions

import com.xemmy.mmbank.ui.util.Say

import com.xemmy.mmbank.ui.util.rememberSay

import com.xemmy.mmbank.R

import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMProgressBar
import com.xemmy.mmbank.ui.designsystem.MMTone
import com.xemmy.mmbank.ui.designsystem.MoneyText
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.theme.MetaLabel
import com.xemmy.mmbank.ui.util.stringResource
import kotlin.math.roundToInt

/**
 * Summary above [TransactionFilterBar]: what the shown rows add up to (spent, received, net) for
 * the time filter named by [rangeLabel], and how much of the monthly budget this calendar month
 * has used. The budget line never follows the filters: it is a monthly figure, so it compares the
 * month, not the view. Hidden in bulk mode by [TransactionsScreen].
 */
@Composable
internal fun HeroSpendSummaryCard(
    state: SpendSummaryState,
    /** The time filter in words ("All time", "Past 7 days"). */
    rangeLabel: String,
    /** Opens Budgets from the "Set a monthly budget" line. */
    onSetBudget: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hidden = LocalHideBalances.current
    val colors = MMTheme.colors
    val overBudget = state.hasBudget && state.budgetConsumedPercent > 100.0
    val progress = (state.budgetConsumedPercent / 100.0).toFloat().coerceIn(0f, 1f)

    MMCard(
        modifier
            .fillMaxWidth()
            .padding(horizontal = MMSpacing.md, vertical = MMSpacing.xs),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                MetaLabel(rangeLabel, modifier = Modifier.weight(1f))
                heroComparisonCaption(state.totalSpent, state.previousSpent, state.comparisonDays, rememberSay())?.let { caption ->
                    Text(caption, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MMSpacing.md)) {
                HeroFigure(stringResource(R.string.year_in_review_spent), state.totalSpent, state.currencyCode, TransactionKind.TRANSFER, colors.textPrimary, Modifier.weight(1f))
                HeroFigure(
                    stringResource(R.string.activity_received),
                    state.totalReceived,
                    state.currencyCode,
                    TransactionKind.TRANSFER,
                    if (state.totalReceived > 0.0) colors.moneyIn else colors.textPrimary,
                    Modifier.weight(1f),
                )
                // ADJUSTMENT takes its sign from the amount: "+" when in, "−" when out. Nothing either way: no sign.
                val netCents = Math.round(state.netAmount * 100)
                HeroFigure(
                    stringResource(R.string.insights_net),
                    state.netAmount,
                    state.currencyCode,
                    if (netCents == 0L) TransactionKind.TRANSFER else TransactionKind.ADJUSTMENT,
                    when {
                        netCents > 0L -> colors.moneyIn
                        netCents < 0L -> colors.danger
                        else -> colors.textPrimary
                    },
                    Modifier.weight(1f),
                )
            }
            if (state.hasBudget) {
                Spacer(Modifier.height(MMSpacing.xxs))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                    Text(
                        stringResource(R.string.activity_this_months_budget),
                        color = colors.textSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${state.budgetConsumedPercent.roundToInt()}%",
                        color = if (overBudget) colors.danger else colors.textPrimary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                MMProgressBar(
                    fraction = progress,
                    tone = if (overBudget) MMTone.DANGER else null,
                    modifier = Modifier.height(6.dp),
                )
                Text(
                    stringResource(
                        R.string.activity_budget_used_of,
                        moneyLabel(state.monthSpent, state.currencyCode, hidden),
                        moneyLabel(state.budgetAmount, state.currencyCode, hidden),
                    ),
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                Text(
                    stringResource(R.string.activity_set_a_monthly_budget),
                    color = colors.accent,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClick = onSetBudget)
                        .padding(vertical = MMSpacing.sm),
                )
            }
        }
    }
}

/** One labelled total; the amount shrinks to its third of the card instead of being cut. */
@Composable
private fun HeroFigure(
    label: String,
    amount: Double,
    currencyCode: String,
    kind: TransactionKind,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(MMSpacing.xxs)) {
        Text(label, color = MMTheme.colors.textSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        MoneyText(
            amount = amount,
            currencyCode = currencyCode,
            kind = kind,
            style = MaterialTheme.typography.titleMedium,
            color = color,
            fitWidth = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * "↑12% vs the 7 days before" under the hero card's Spent figure; null when
 * there's nothing to compare with (unbounded filter, or no spend before).
 */
internal fun heroComparisonCaption(current: Double, previous: Double?, days: Int?, say: Say = Say.English): String? {
    if (previous == null || days == null || previous <= 0.0) return null
    val change = (current - previous) / previous * 100.0
    val period = when (days) {
        1 -> say("activity_hero_the_day_before", "the day before")
        else -> say("activity_hero_the_days_before", "the %1\$s days before", days)
    }
    val rounded = kotlin.math.abs(change).let { Math.round(it) }
    return when {
        rounded == 0L -> say("activity_hero_same_as", "≈ same as %1\$s", period)
        change > 0 -> say("activity_hero_up_vs", "↑%1\$s%% vs %2\$s", rounded, period)
        else -> say("activity_hero_down_vs", "↓%1\$s%% vs %2\$s", rounded, period)
    }
}

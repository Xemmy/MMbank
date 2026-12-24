package com.xemmy.mmbank.ui.screens.transactions

import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.R

import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMProgressBar
import com.xemmy.mmbank.ui.designsystem.MMTone
import com.xemmy.mmbank.ui.designsystem.MoneySentenceText
import com.xemmy.mmbank.ui.designsystem.SideOrBelow
import com.xemmy.mmbank.ui.designsystem.MoneyText
import com.xemmy.mmbank.ui.designsystem.money
import com.xemmy.mmbank.ui.designsystem.moneySlot
import com.xemmy.mmbank.ui.designsystem.withMoney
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
            // The comparison is long: it goes under the period's name when the two don't fit, instead of
            // squeezing the name until it is cut.
            SideOrBelow(
                start = { MetaLabel(rangeLabel, maxLines = 2) },
                end = {
                    heroComparisonCaption(state.totalSpent, state.previousSpent, state.comparedWith, rememberSay())?.let { caption ->
                        Text(caption, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                },
            )
            // ADJUSTMENT takes its sign from the amount: "+" when in, "−" when out. Nothing either way: no sign.
            val netCents = Math.round(state.netAmount * 100)
            val figures = listOf(
                HeroTotal(stringResource(R.string.year_in_review_spent), state.totalSpent, TransactionKind.TRANSFER, colors.textPrimary),
                HeroTotal(
                    stringResource(R.string.activity_received),
                    state.totalReceived,
                    TransactionKind.TRANSFER,
                    if (state.totalReceived > 0.0) colors.moneyIn else colors.textPrimary,
                ),
                HeroTotal(
                    stringResource(R.string.insights_net),
                    state.netAmount,
                    if (netCents == 0L) TransactionKind.TRANSFER else TransactionKind.ADJUSTMENT,
                    when {
                        netCents > 0L -> colors.moneyIn
                        netCents < 0L -> colors.danger
                        else -> colors.textPrimary
                    },
                ),
            )
            val fontScale = LocalDensity.current.fontScale
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (heroFitsColumns(maxWidth.value, MMSpacing.md.value, fontScale)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(MMSpacing.md)) {
                        figures.forEach { HeroColumn(it, state.currencyCode, Modifier.weight(1f)) }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.xxs)) {
                        figures.forEach { HeroLine(it, state.currencyCode) }
                    }
                }
            }
            if (state.hasBudget) {
                Spacer(Modifier.height(MMSpacing.xxs))
                MMProgressBar(
                    fraction = progress,
                    tone = if (overBudget) MMTone.DANGER else null,
                    modifier = Modifier.height(6.dp),
                )
                MoneySentenceText(
                    withMoney(
                        stringResource(R.string.activity_budget_line, moneySlot(0), moneySlot(1), "${state.budgetConsumedPercent.roundToInt()}%"),
                        money(state.monthSpent, state.currencyCode),
                        money(state.budgetAmount, state.currencyCode),
                    ),
                    color = if (overBudget) colors.danger else colors.textSecondary,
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

/** One total of the summary: what it is, how much, and how it is signed and coloured. */
private class HeroTotal(val label: String, val amount: Double, val kind: TransactionKind, val color: Color)

/** Narrowest column, at normal text size, that still shows "12,345.67" whole. */
private const val MIN_HERO_COLUMN_DP = 88f

/**
 * Whether the three totals fit side by side in [widthDp] with [gapDp] between them. With large
 * text or on a narrow phone they don't, and are listed one per line instead of being cut.
 */
internal fun heroFitsColumns(widthDp: Float, gapDp: Float, fontScale: Float): Boolean =
    (widthDp - 2 * gapDp) / 3f >= MIN_HERO_COLUMN_DP * fontScale

/** A total in its third of the card; a very long amount shrinks to fit. */
@Composable
private fun HeroColumn(total: HeroTotal, currencyCode: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(MMSpacing.xxs)) {
        Text(total.label, color = MMTheme.colors.textSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        MoneyText(
            amount = total.amount,
            currencyCode = currencyCode,
            kind = total.kind,
            style = MaterialTheme.typography.titleMedium,
            color = total.color,
            fitWidth = true,
            figure = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** A total on its own line, label first and the amount at the end. */
@Composable
private fun HeroLine(total: HeroTotal, currencyCode: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            total.label,
            color = MMTheme.colors.textSecondary,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(end = MMSpacing.sm),
        )
        MoneyText(
            amount = total.amount, currencyCode = currencyCode, kind = total.kind,
            style = MaterialTheme.typography.titleMedium, color = total.color, figure = true,
        )
    }
}

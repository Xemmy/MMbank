package com.xemmy.mmbank.ui.screens.insights

import com.xemmy.mmbank.domain.parser.MerchantNormalizer
import com.xemmy.mmbank.ui.designsystem.MoneySegment
import com.xemmy.mmbank.ui.designsystem.MoneyTone
import com.xemmy.mmbank.ui.designsystem.money
import com.xemmy.mmbank.ui.designsystem.text
import com.xemmy.mmbank.ui.screens.dashboard.SmartInsight
import com.xemmy.mmbank.ui.util.Say
import kotlin.math.abs
import kotlin.math.roundToInt

/** A bank-shouted merchant ("AL FUTTAIM TRADING LLC, ABU DHABI-AE") as a readable name. */
internal fun cleanMerchant(raw: String): String = MerchantNormalizer.displayName(raw) ?: raw

/** Where the n-th amount sits in a sentence worded by [Say]; [withMoney] turns it back into money. */
internal fun moneySlot(n: Int): String = "\u0001$n\u0001"

/**
 * A whole worded sentence (so a translation can move the amounts) split back into words and
 * [amounts], each found where [moneySlot] marked it.
 */
internal fun withMoney(sentence: String, vararg amounts: MoneySegment): List<MoneySegment> =
    sentence.split('\u0001').mapIndexedNotNull { i, piece ->
        when {
            i % 2 == 1 -> piece.toIntOrNull()?.let { amounts.getOrNull(it) } ?: text(piece)
            piece.isEmpty() -> null
            else -> text(piece)
        }
    }

/** One [SmartInsight] as words and amounts, so amounts can draw the Dirham symbol and mask when hidden. */
internal fun insightSegments(insight: SmartInsight, currency: String, say: Say = Say.English): List<MoneySegment> = when (insight) {
    is SmartInsight.SpendTrend -> {
        val pct = abs(insight.percentChange).roundToInt().toString()
        listOf(
            text(
                if (insight.percentChange > 0) {
                    say("insights_spend_trend_up", "Spending is %1\$s%% up vs. the previous period", pct)
                } else {
                    say("insights_spend_trend_down", "Spending is %1\$s%% down vs. the previous period", pct)
                },
            ),
        )
    }
    is SmartInsight.SavingsRate -> listOf(
        text(
            if (insight.ratePercent >= 0) {
                say("insights_saved_share", "You saved %1\$s%% of your income this period", insight.ratePercent.roundToInt().toString())
            } else {
                say("insights_overspent_share", "You spent %1\$s%% more than you earned this period", (-insight.ratePercent).roundToInt().toString())
            },
        ),
    )
    is SmartInsight.TopCategory -> withMoney(
        say("insights_top_category", "%1\$s is your biggest expense at %2\$s%% (%3\$s)", insight.category.name, insight.sharePercent.roundToInt().toString(), moneySlot(0)),
        money(insight.amount, currency),
    )
    is SmartInsight.CategorySpike -> withMoney(
        say("insights_category_spike", "%1\$s spending jumped %2\$s%% to %3\$s", insight.category.name, insight.percentChange.roundToInt().toString(), moneySlot(0)),
        money(insight.amount, currency),
    )
    is SmartInsight.NoIncomeSpend -> withMoney(
        say("insights_no_income_spend", "No income recorded this period — %1\$s went out", moneySlot(0)),
        money(insight.spend, currency),
    )
    is SmartInsight.BiggestExpense -> withMoney(
        say("insights_biggest_expense", "Your biggest expense was %1\$s at %2\$s", moneySlot(0), cleanMerchant(insight.merchant)),
        money(insight.amount, currency),
    )
    is SmartInsight.UnusualCharge -> withMoney(
        say("insights_unusual_charge", "Unusual: %1\$s at %2\$s is %3\$s× your usual (about %4\$s)", moneySlot(0), cleanMerchant(insight.merchant), String.format(java.util.Locale.US, "%.1f", insight.ratio), moneySlot(1)),
        money(insight.amount, insight.currencyCode),
        money(insight.usual, insight.currencyCode),
    )
}

/** "▲ Đ1,200.00 vs a year ago": arrow by direction, magnitude as money. */
internal fun deltaSegments(value: Double, currency: String, suffix: String): List<MoneySegment> = listOf(
    text(if (value >= 0) "▲ " else "▼ "),
    money(abs(value), currency),
    text(" $suffix"),
)

/** Segments of several lines joined with a middle-dot separator. */
internal fun joinSegments(lines: List<List<MoneySegment>>): List<MoneySegment> =
    lines.flatMapIndexed { i, l -> if (i == 0) l else listOf(text("  ·  ")) + l }

/** Colour of the spend-change line under the period tiles; spending down is good. */
internal fun spendChangeLine(percent: Double?, previousLabel: String?, say: Say = Say.English): Pair<String, MoneyTone>? {
    if (percent == null || previousLabel == null) return null
    val rounded = abs(percent).roundToInt()
    return when {
        rounded == 0 -> say("insights_spend_about_same", "≈ About the same spending as %1\$s", previousLabel) to MoneyTone.NEUTRAL
        percent < 0 -> say("insights_spend_less_than", "↓ %1\$s%% less spending than %2\$s", rounded.toString(), previousLabel) to MoneyTone.IN
        else -> say("insights_spend_more_than", "↑ %1\$s%% more spending than %2\$s", rounded.toString(), previousLabel) to MoneyTone.OUT
    }
}

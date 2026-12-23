package com.xemmy.mmbank.ui.designsystem

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.xemmy.mmbank.R
import com.xemmy.mmbank.util.countedSentence
import com.xemmy.mmbank.util.sentence

/**
 * The words a chart's spoken summary is made of. [EN] is the reference (and what the pure summary
 * functions default to, so their tests read plain English); [rememberChartWords] builds the same
 * set from string resources, so TalkBack speaks the app language.
 */
class ChartWords(
    val noData: (title: String) -> String,
    val valuesHidden: (title: String) -> String,
    val highest: (label: String) -> String,
    val total: (amount: String) -> String,
    val trendUp: String,
    val trendDown: String,
    val trendFlat: String,
    val sparkRange: (title: String, trend: String, from: String, to: String, low: String, high: String) -> String,
    val heatNoActivity: (title: String, cells: Int) -> String,
    val heatBusiest: (title: String, label: String, amount: String, quiet: Int, cells: Int) -> String,
    val noBudget: String,
    val onPace: String,
    val ahead: String,
    val over: String,
    val left: (amount: String) -> String,
    val overBy: (amount: String) -> String,
    val pacingDetail: (title: String, status: String, spent: String, budget: String, elapsedPercent: Int, remaining: String) -> String,
    val usedUp: String,
    val spent: (amount: String) -> String,
    val spentOf: (spent: String, budget: String) -> String,
    val showInCentre: (label: String) -> String,
) {
    companion object {
        val EN = ChartWords(
            noData = { "$it: no data" },
            valuesHidden = { "$it: values hidden" },
            highest = { ". Highest: $it" },
            total = { ". Total $it" },
            trendUp = "trending up",
            trendDown = "trending down",
            trendFlat = "flat",
            sparkRange = { t, trend, from, to, low, high -> "$t: $trend, from $from to $to, low $low, high $high" },
            heatNoActivity = { t, n -> "$t: no activity in $n ${if (n == 1) "cell" else "cells"}" },
            heatBusiest = { t, label, amount, quiet, n ->
                "$t: busiest $label $amount. $quiet of $n ${if (n == 1) "cell has" else "cells have"} no activity"
            },
            noBudget = "No budget set",
            onPace = "On pace",
            ahead = "Ahead of pace",
            over = "Over budget",
            left = { "$it left" },
            overBy = { "$it over" },
            pacingDetail = { t, status, spent, budget, pct, remaining ->
                "$t: $status. Spent $spent of $budget, $pct% of the period elapsed, $remaining"
            },
            usedUp = "Budget used up",
            spent = { "Spent $it" },
            spentOf = { spent, budget -> "Spent $spent of $budget" },
            showInCentre = { "Show $it in the centre" },
        )
    }
}

fun chartWordsFrom(res: Resources): ChartWords = ChartWords(
    noData = { res.sentence(R.string.chart_no_data, it) },
    valuesHidden = { res.sentence(R.string.chart_values_hidden, it) },
    highest = { res.sentence(R.string.chart_highest, it) },
    total = { res.sentence(R.string.chart_total, it) },
    trendUp = res.getString(R.string.chart_trend_up),
    trendDown = res.getString(R.string.chart_trend_down),
    trendFlat = res.getString(R.string.chart_trend_flat),
    sparkRange = { t, trend, from, to, low, high -> res.sentence(R.string.chart_spark_range, t, trend, from, to, low, high) },
    heatNoActivity = { t, n -> res.sentence(R.string.chart_heat_no_activity, t, res.countedSentence(R.plurals.chart_cells, n, n)) },
    heatBusiest = { t, label, amount, quiet, n ->
        res.sentence(R.string.chart_heat_busiest, t, label, amount, res.countedSentence(R.plurals.chart_heat_quiet, n, quiet, n))
    },
    noBudget = res.getString(R.string.chart_no_budget),
    onPace = res.getString(R.string.chart_on_pace),
    ahead = res.getString(R.string.chart_ahead),
    over = res.getString(R.string.chart_over_budget),
    left = { res.sentence(R.string.chart_left, it) },
    overBy = { res.sentence(R.string.chart_over_by, it) },
    pacingDetail = { t, status, spent, budget, pct, remaining ->
        res.sentence(R.string.chart_pacing_detail, t, status, spent, budget, pct, remaining)
    },
    usedUp = res.getString(R.string.chart_used_up),
    spent = { res.sentence(R.string.chart_spent, it) },
    spentOf = { spent, budget -> res.sentence(R.string.chart_spent_of, spent, budget) },
    showInCentre = { res.sentence(R.string.chart_show_in_centre, it) },
)

@Composable
fun rememberChartWords(): ChartWords {
    val res = LocalContext.current.resources
    val config = LocalConfiguration.current
    return remember(res, config) { chartWordsFrom(res) }
}

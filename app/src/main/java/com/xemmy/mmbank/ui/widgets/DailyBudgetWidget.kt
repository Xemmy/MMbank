package com.xemmy.mmbank.ui.widgets

import android.content.Context
import android.content.Intent
import com.xemmy.mmbank.R
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.budget.DailyBudgetPacing
import com.xemmy.mmbank.domain.widget.WidgetGate
import com.xemmy.mmbank.domain.widget.WidgetState
import com.xemmy.mmbank.ui.MainActivity
import com.xemmy.mmbank.ui.util.asMoney
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.flow.first

/** Today's safe-to-spend figure, computed standalone for the widget's own refresh cycle. */
private data class WidgetPacing(
    val currencyCode: String,
    val allowance: Double = 0.0,
    val spentToday: Double = 0.0,
) {
    val remaining: Double get() = (allowance - spentToday).coerceAtLeast(0.0)
}

/**
 * Reuses [DailyBudgetPacing] (the same math behind the in-app overspend
 * notification) rather than a widget-specific approximation. Only
 * same-currency debits count, mirroring [com.xemmy.mmbank.di.AppContainer.checkDailyBudgetPacing].
 */
private suspend fun loadWidgetPacing(container: AppContainer): WidgetState<WidgetPacing> {
    val locked = isLocked(container)
    val hidden = container.hideBalances.value
    // Never read the ledger for a widget that will not show it.
    if (locked || hidden) return WidgetGate.decide<WidgetPacing>(locked, hidden, null)
    val base = container.preferences.defaultCurrency
    val monthlyBudget = container.preferences.monthlySpendBudget
    if (monthlyBudget <= 0.0) return WidgetGate.decide<WidgetPacing>(false, false, null)

    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val monthStartMillis = YearMonth.from(today).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val todayStartMillis = today.atStartOfDay(zone).toInstant().toEpochMilli()

    val transactions = container.transactionRepository.observeTransactions().first()
    val monthDebits = transactions.filter { tx ->
        LedgerMath.affectsSpend(tx) &&
            tx.currencyCode.equals(base, ignoreCase = true) && tx.timestampMillis >= monthStartMillis
    }
    val spentBeforeToday = LedgerMath.netSpendExact(monthDebits.filter { it.timestampMillis < todayStartMillis }).toDouble()
    val spentToday = LedgerMath.netSpendExact(monthDebits.filter { it.timestampMillis >= todayStartMillis }).toDouble()

    val allowance = DailyBudgetPacing.dailyAllowance(
        monthlyBudget = BigDecimal.valueOf(monthlyBudget),
        fixedExpenses = BigDecimal.valueOf(container.preferences.fixedMonthlyExpenses),
        spentSoFar = BigDecimal.valueOf(spentBeforeToday),
        remainingDaysInMonth = DailyBudgetPacing.remainingDaysInMonth(today),
    ).toDouble()

    return WidgetGate.decide(false, false, WidgetPacing(currencyCode = base, allowance = allowance, spentToday = spentToday))
}

/**
 * Home screen widget: today's remaining safe-to-spend allowance plus a
 * shortcut into [com.xemmy.mmbank.ui.screens.review.ReviewTransactionsScreen].
 * Recomputed from the live ledger every time the OS refreshes the widget
 * (see `updatePeriodMillis` in daily_budget_widget_info.xml) — there is no
 * separate widget-only cache to go stale.
 */
class DailyBudgetWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideGated(context, ::loadWidgetPacing) { state -> DailyBudgetWidgetContent(state) }
    }
}

class DailyBudgetWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DailyBudgetWidget()
}

@Composable
private fun DailyBudgetWidgetContent(state: WidgetState<WidgetPacing>) {
    val context = LocalContext.current
    // Colours come from the user's colour theme, day and night, like the other widgets.
    val colors = widgetColors(context)
    val WIDGET_BACKGROUND = colors.background
    val WIDGET_TEXT = colors.text
    val WIDGET_TEXT_MUTED = colors.muted
    val WIDGET_ACCENT = colors.accent

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(WIDGET_BACKGROUND)
            .padding(12.dp)
            .clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
    ) {
        Text(wstr(R.string.widget_title_daily), style = TextStyle(color = WIDGET_TEXT, fontWeight = FontWeight.Medium))
        StateBody(state, wstr(R.string.widget_empty_daily)) { pacing ->
            Text(
                wstr(R.string.widget_left_today, pacing.remaining.asMoney(pacing.currencyCode)),
                style = TextStyle(color = WIDGET_TEXT, fontWeight = FontWeight.Bold),
            )
            Text(
                wstr(
                    R.string.widget_spent_of,
                    pacing.spentToday.asMoney(pacing.currencyCode),
                    pacing.allowance.asMoney(pacing.currencyCode),
                ),
                style = TextStyle(color = WIDGET_TEXT_MUTED),
            )
        }
        Text(
            wstr(R.string.widget_review_uncategorized),
            style = TextStyle(color = WIDGET_ACCENT, fontWeight = FontWeight.Medium),
            modifier = GlanceModifier.clickable(
                actionStartActivity(
                    Intent(context, MainActivity::class.java)
                        .putExtra(MainActivity.EXTRA_OPEN_UNCATEGORIZED, true),
                ),
            ),
        )
    }
}

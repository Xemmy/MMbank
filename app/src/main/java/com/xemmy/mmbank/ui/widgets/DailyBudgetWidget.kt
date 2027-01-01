package com.xemmy.mmbank.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import com.xemmy.mmbank.R
import com.xemmy.mmbank.domain.budget.DailyBudget
import com.xemmy.mmbank.domain.widget.DailyWidgetData
import com.xemmy.mmbank.domain.widget.WidgetFit
import com.xemmy.mmbank.ui.navigation.WidgetTap
import com.xemmy.mmbank.ui.util.moneyTexts
import com.xemmy.mmbank.ui.util.splitMoneyDisplay
import com.xemmy.mmbank.util.countedSentence

/**
 * What is left to spend today, or how far over the day or the month is ([DailyBudget], the same
 * figure as Insights and the overspend alert), and a way to the payments without a category.
 */
class DailyBudgetWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideGated(context, ::loadDailyWidget) { state ->
            WidgetFrame(state, WidgetTap.BUDGETS, wstr(R.string.widget_title_daily), listOf(wstr(R.string.widget_empty_daily), wstr(R.string.widget_empty_daily_short))) { sheet, data ->
                DailyBody(sheet, data)
            }
        }
    }
}

class DailyBudgetWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DailyBudgetWidget()
}

private data class DailyParts(val title: Boolean, val bar: Boolean = false, val detail: Boolean = false, val review: Boolean = false)

@Composable
private fun DailyBody(sheet: WidgetSheet, d: DailyWidgetData) {
    val context = LocalContext.current
    val c = LocalWidgetColors.current
    val title = sheet.title(
        when (d.standing) {
            DailyBudget.Standing.LEFT -> listOf(wstr(R.string.widget_daily_left), wstr(R.string.widget_daily_left_short))
            DailyBudget.Standing.TODAY_OVER -> listOf(wstr(R.string.widget_daily_over), wstr(R.string.widget_daily_over_short))
            DailyBudget.Standing.MONTH_OVER -> listOf(wstr(R.string.widget_month_over), wstr(R.string.widget_month_over_short))
        },
    )
    val spentOf = if (d.wholeMonth) R.string.widget_month_spent_of else R.string.widget_spent_of
    val details = moneyTexts(d.spent, d.currency).zip(moneyTexts(d.limit, d.currency)) { spent, limit ->
        wstr(spentOf, splitMoneyDisplay(spent).numeral, limit)
    }
    val detail = sheet.fits(details, sheet.smallSp)
    val review = if (d.toCategorize == 0) null else sheet.fits(
        listOf(
            context.resources.countedSentence(R.plurals.widget_to_categorize, d.toCategorize, d.toCategorize.toString()),
            wstr(R.string.widget_to_categorize_short, d.toCategorize.toString()),
        ),
        sheet.smallSp,
        strong = true,
    )

    val titleHeight = sheet.height(title, sheet.smallSp, strong = true) + TITLE_GAP
    val barHeight = BAR_SPACE + BAR_HEIGHT
    val detailHeight = detail?.let { DETAIL_GAP + sheet.height(it, sheet.smallSp) } ?: 0f
    val reviewHeight = review?.let { sheet.height(it, sheet.smallSp, strong = true) + 2 * REVIEW_PADDING } ?: 0f
    val fit = WidgetFit.pick(
        layouts = listOfNotNull(
            DailyParts(title = true, bar = true, detail = true, review = true).takeIf { detail != null && review != null },
            // On a short widget something to do beats a figure the bar already shows.
            DailyParts(title = true, bar = true, review = true).takeIf { review != null },
            DailyParts(title = true, bar = true, detail = true).takeIf { detail != null },
            DailyParts(title = true, bar = true),
        ).map {
            WidgetFit.Layout(
                it,
                titleHeight + barHeight + (if (it.detail) detailHeight else 0f) + (if (it.review) reviewHeight else 0f),
                smallest = 18,
            )
        } + WidgetFit.Layout(DailyParts(title = true), titleHeight, smallest = 14) +
            WidgetFit.Layout(DailyParts(title = false), 0f, smallest = 12),
        headlines = moneyTexts(d.amount, d.currency),
        space = sheet.space,
        ruler = sheet.ruler,
    )

    if (fit.parts.title) Title(sheet, title)
    Headline(fit.headline, fit.sp, if (d.over) c.danger else c.text)
    if (fit.parts.bar) {
        Gap(BAR_SPACE)
        Bar(sheet, d.fraction, d.over)
    }
    if (fit.parts.detail && detail != null) {
        Gap(DETAIL_GAP)
        Detail(detail, sheet.smallSp)
    }
    if (fit.parts.review && review != null) {
        Text(
            review,
            modifier = GlanceModifier.padding(vertical = REVIEW_PADDING.dp).clickable(openApp(context, WidgetTap.UNCATEGORIZED)),
            style = widgetText(c.accent, sheet.smallSp, FontWeight.Medium),
            maxLines = 1,
        )
    }
}

private const val BAR_SPACE = 6f
private const val DETAIL_GAP = 4f
private const val REVIEW_PADDING = 6f

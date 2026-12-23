package com.xemmy.mmbank.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.Text
import androidx.glance.unit.ColorProvider
import com.xemmy.mmbank.MMBankApp
import com.xemmy.mmbank.R
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.widget.BalanceWidgetData
import com.xemmy.mmbank.domain.widget.BudgetsWidgetData
import com.xemmy.mmbank.domain.widget.SpendingWidgetData
import com.xemmy.mmbank.domain.widget.WidgetData
import com.xemmy.mmbank.domain.widget.WidgetFit
import com.xemmy.mmbank.domain.widget.WidgetGate
import com.xemmy.mmbank.domain.widget.WidgetState
import com.xemmy.mmbank.ui.navigation.WidgetTap
import com.xemmy.mmbank.ui.util.asMoneyWhole
import com.xemmy.mmbank.ui.util.moneyTexts
import com.xemmy.mmbank.ui.util.splitMoneyDisplay
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun container(context: Context) = (context.applicationContext as MMBankApp).container

/** Everything a loaded widget state depends on; any change means loading again. */
private data class WidgetTrigger(val locked: Boolean, val hidden: Boolean, val refresh: Int)

private class WidgetLoad<T>(val trigger: WidgetTrigger, val state: WidgetState<T>)

/**
 * Shows what [load] returns, kept current. While a Glance session is alive (about 45 s after an
 * update) `updateAll` only recomposes and never runs `provideGlance` again, so the lock, "hide
 * balances", the theme and refreshes are observed inside the content: hiding applies at once,
 * figures reload.
 */
internal suspend fun <T> GlanceAppWidget.provideGated(
    context: Context,
    load: suspend (AppContainer) -> WidgetState<T>,
    content: @Composable (WidgetState<T>) -> Unit,
) {
    val app = container(context)
    suspend fun loadFor(trigger: WidgetTrigger) = WidgetLoad(trigger, withContext(Dispatchers.Default) { load(app) })
    val first = loadFor(WidgetTrigger(app.appLock.locked.value, app.hideBalances.value, WidgetRefresher.refreshes.value))
    provideContent {
        val locked by app.appLock.locked.collectAsState()
        val hidden by app.hideBalances.collectAsState()
        val refresh by WidgetRefresher.refreshes.collectAsState()
        val palette by app.colorPalette.collectAsState()
        val themeMode by app.themeMode.collectAsState()
        val trigger = WidgetTrigger(locked, hidden, refresh)
        var loaded by remember { mutableStateOf(first) }
        LaunchedEffect(trigger) { if (loaded.trigger != trigger) loaded = loadFor(trigger) }
        CompositionLocalProvider(LocalWidgetColors provides remember(palette, themeMode) { widgetColors(palette, themeMode) }) {
            content(WidgetGate.show(locked, hidden, loaded.state))
        }
    }
}

/** Net worth and its 30-day change. */
class BalanceWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideGated(context, ::loadBalanceWidget) { state ->
            WidgetFrame(state, WidgetTap.HOME, wstr(R.string.widget_title_net_worth), listOf(wstr(R.string.widget_empty_net_worth), wstr(R.string.widget_empty_net_worth_short))) { sheet, data ->
                BalanceBody(sheet, data)
            }
        }
    }
}

/** This month's spending and its biggest categories. */
class SpendingWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideGated(context, ::loadSpendingWidget) { state ->
            WidgetFrame(state, WidgetTap.SPENDING, wstr(R.string.widget_title_spent_month), listOf(wstr(R.string.widget_empty_spending))) { sheet, data ->
                SpendingBody(sheet, data)
            }
        }
    }
}

/** The fullest budgets, a bar each. */
class BudgetsWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideGated(context, ::loadBudgetsWidget) { state ->
            WidgetFrame(state, WidgetTap.BUDGETS, wstr(R.string.widget_title_budgets), listOf(wstr(R.string.widget_empty_budgets), wstr(R.string.widget_empty_budgets_short))) { sheet, data ->
                BudgetsBody(sheet, data)
            }
        }
    }
}

class BalanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BalanceWidget()
}

class SpendingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SpendingWidget()
}

class BudgetsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BudgetsWidget()
}

private data class BalanceParts(val title: Boolean, val change: Boolean)

@Composable
private fun BalanceBody(sheet: WidgetSheet, d: BalanceWidgetData) {
    val c = LocalWidgetColors.current
    val title = sheet.title(listOf(wstr(R.string.widget_title_net_worth)))
    val sign = d.change30d?.let(WidgetData::changeSign) ?: 0
    val changes = d.change30d?.let { change ->
        val mark = when (sign) { 1 -> "+"; -1 -> "−"; else -> "" }
        moneyTexts(abs(change), d.currency).map { wstr(R.string.widget_change_30d, "$mark$it") }
    }.orEmpty()
    val change = sheet.fits(changes, sheet.smallSp)
    val titleHeight = sheet.height(title, sheet.smallSp, strong = true) + TITLE_GAP
    val fit = WidgetFit.pick(
        layouts = listOfNotNull(
            change?.let { WidgetFit.Layout(BalanceParts(title = true, change = true), titleHeight + TITLE_GAP + sheet.height(it, sheet.smallSp), smallest = 18) },
            WidgetFit.Layout(BalanceParts(title = true, change = false), titleHeight, smallest = 14),
            WidgetFit.Layout(BalanceParts(title = false, change = false), 0f, smallest = 12),
        ),
        headlines = moneyTexts(d.netWorth, d.currency).map { if (d.approximate) "≈ $it" else it },
        space = sheet.space,
        ruler = sheet.ruler,
    )
    if (fit.parts.title) Title(sheet, title)
    Headline(fit.headline, fit.sp)
    if (fit.parts.change && change != null) {
        Gap(TITLE_GAP)
        Detail(change, sheet.smallSp, if (sign > 0) c.moneyIn else c.muted)
    }
}

@Composable
private fun SpendingBody(sheet: WidgetSheet, d: SpendingWidgetData) {
    val title = sheet.title(listOf(wstr(R.string.widget_title_spent_month), wstr(R.string.widget_title_spent_short)))
    val titleHeight = sheet.height(title, sheet.smallSp, strong = true) + TITLE_GAP
    val lineHeights = d.top.map { sheet.rowHeight(it.name, moneyTexts(it.amount, d.currency).first()) }
    val withRows = (d.top.size downTo 1).map { n ->
        WidgetFit.Layout(n, titleHeight + SECTION_GAP + WidgetFit.rowsHeight(lineHeights.take(n), ROW_GAP), smallest = 20)
    }
    val fit = WidgetFit.pick(
        layouts = withRows + WidgetFit.Layout(0, titleHeight, smallest = 14) + WidgetFit.Layout(-1, 0f, smallest = 12),
        headlines = moneyTexts(d.spentThisMonth, d.currency),
        space = sheet.space,
        ruler = sheet.ruler,
    )
    if (fit.parts >= 0) Title(sheet, title)
    Headline(fit.headline, fit.sp)
    if (fit.parts > 0) {
        val rows = d.top.take(fit.parts)
        val texts = sheet.rowEnds(rows.map { moneyTexts(it.amount, d.currency) })
        Gap(SECTION_GAP)
        rows.forEachIndexed { i, row -> ItemRow(sheet, null, row.name, texts[i], last = i == rows.lastIndex) }
    }
}

@Composable
private fun BudgetsBody(sheet: WidgetSheet, d: BudgetsWidgetData) {
    val c = LocalWidgetColors.current
    val title = sheet.title(listOf(wstr(R.string.widget_title_budgets)))
    val titleHeight = sheet.height(title, sheet.smallSp, strong = true) + TITLE_GAP + ROW_GAP
    val ways = d.lines.map { line ->
        listOf(
            wstr(R.string.widget_amount_of, splitMoneyDisplay(line.spent.asMoneyWhole(d.currency)).numeral, line.cap.asMoneyWhole(d.currency)),
            "${(line.fraction * 100).roundToInt()}%",
        )
    }
    val lineHeights = d.lines.mapIndexed { i, line ->
        sheet.rowHeight("${line.icon} ${line.name}", ways[i].first()) + BAR_GAP + BAR_HEIGHT
    }
    fun rowsIn(height: Float) = WidgetFit.rows(lineHeights, BUDGET_GAP, height)
    val underTitle = rowsIn(sheet.space.height - titleHeight)
    // A short widget gives the title's place to a budget: the bars say what it is about.
    val withTitle = underTitle == d.lines.size || underTitle >= 2
    val shown = d.lines.take(if (withTitle) underTitle else rowsIn(sheet.space.height).coerceAtLeast(1))
    if (withTitle) {
        Title(sheet, title)
        Gap(ROW_GAP)
    }
    val ends = sheet.rowEnds(ways.take(shown.size))
    // One child per budget: Glance draws at most ten in a column.
    shown.forEachIndexed { i, line ->
        Column(GlanceModifier.fillMaxWidth().padding(bottom = if (i == shown.lastIndex) 0.dp else BUDGET_GAP.dp)) {
            ItemRow(sheet, line.icon, line.name, ends[i], last = true, nameColor = c.text, amount = if (line.over) c.danger else c.muted)
            Gap(BAR_GAP)
            Bar(sheet, line.fraction, line.over)
        }
    }
}

/**
 * What stands at the end of each row, written the same way in every row: the first way that leaves
 * all the names room, else the shortest. [options] are each row's ways to write it, longest first.
 */
private fun WidgetSheet.rowEnds(options: List<List<String>>): List<String> {
    val ways = options.minOfOrNull { it.size } ?: return emptyList()
    val way = (0 until ways).firstOrNull { way -> options.all { width(it[way], smallSp) <= space.width * ROW_END_SHARE } } ?: (ways - 1)
    return options.map { it[way] }
}

/** A name with its figure at the end of the line; the name is cut before the figure ever is. */
@Composable
private fun ItemRow(
    sheet: WidgetSheet,
    icon: String?,
    title: String,
    end: String,
    last: Boolean,
    nameColor: ColorProvider = LocalWidgetColors.current.muted,
    amount: ColorProvider = LocalWidgetColors.current.text,
) {
    val room = sheet.space.width - sheet.width(end, sheet.smallSp) - NAME_GAP
    fun cutTo(width: Float) = WidgetFit.oneLine(title, sheet.smallSp, false, width, sheet.ruler)
    val name = if (icon.isNullOrBlank()) {
        inOrder(cutTo(room))
    } else {
        val beside = cutTo(room - sheet.width("$icon ", sheet.smallSp))
        // Where a cut name would leave nothing to read, its icon says more.
        if (beside == title || beside.length > SHORTEST_NAME) "$icon ${inOrder(beside)}" else icon
    }
    Row(GlanceModifier.fillMaxWidth().padding(bottom = if (last) 0.dp else ROW_GAP.dp)) {
        Text(
            name,
            modifier = GlanceModifier.defaultWeight(),
            style = widgetText(nameColor, sheet.smallSp),
            maxLines = 1,
        )
        Text(inOrder(end), style = widgetText(amount, sheet.smallSp), maxLines = 1)
    }
}

private const val SECTION_GAP = 6f
private const val ROW_GAP = 4f
private const val BAR_GAP = 3f
private const val BUDGET_GAP = 8f
private const val NAME_GAP = 8f

/** A name cut to this many letters or fewer, dots included, says nothing. */
private const val SHORTEST_NAME = 4

/** The most of a row its figure may take before a shorter way to write it is used. */
private const val ROW_END_SHARE = 0.6f

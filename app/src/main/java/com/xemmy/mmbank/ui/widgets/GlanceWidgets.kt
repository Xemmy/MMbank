package com.xemmy.mmbank.ui.widgets

import android.content.Context
import android.content.Intent
import com.xemmy.mmbank.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.xemmy.mmbank.MMBankApp
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.widget.BalanceWidgetData
import com.xemmy.mmbank.domain.widget.BudgetsWidgetData
import com.xemmy.mmbank.domain.widget.SpendingWidgetData
import com.xemmy.mmbank.domain.widget.WidgetData
import com.xemmy.mmbank.domain.widget.WidgetGate
import com.xemmy.mmbank.domain.widget.WidgetState
import com.xemmy.mmbank.ui.MainActivity
import com.xemmy.mmbank.ui.theme.mmColors
import com.xemmy.mmbank.ui.util.asMoney
import com.xemmy.mmbank.util.sentence
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Token colours for a widget, day and night, from the user's chosen colour theme (never raw hex). */
internal class WidgetColors(
    val background: ColorProvider,
    val text: ColorProvider,
    val muted: ColorProvider,
    val accent: ColorProvider,
    val track: ColorProvider,
    val danger: ColorProvider,
)

internal fun widgetColors(context: Context): WidgetColors {
    val palette = (context.applicationContext as MMBankApp).container.preferences.colorPalette
    // This Glance version has no day/night provider, so the matching token set is picked here.
    val night = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
        android.content.res.Configuration.UI_MODE_NIGHT_YES
    val c = mmColors(palette, dark = night)
    fun cp(color: Color) = ColorProvider(color)
    return WidgetColors(
        background = cp(c.surface),
        text = cp(c.textPrimary),
        muted = cp(c.textSecondary),
        accent = cp(c.accent),
        track = cp(c.borderSubtle),
        danger = cp(c.danger),
    )
}

private fun container(context: Context) = (context.applicationContext as MMBankApp).container

/** Everything a loaded widget state depends on; any change means loading again. */
private data class WidgetTrigger(val locked: Boolean, val hidden: Boolean, val refresh: Int)

private class WidgetLoad<T>(val trigger: WidgetTrigger, val state: WidgetState<T>)

/**
 * Shows what [load] returns, kept current. While a Glance session is alive (about 45 s after an
 * update) `updateAll` only recomposes and never runs `provideGlance` again, so the lock, "hide
 * balances" and refreshes are observed inside the content: hiding applies at once, figures reload.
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
        val trigger = WidgetTrigger(locked, hidden, refresh)
        var loaded by remember { mutableStateOf(first) }
        LaunchedEffect(trigger) { if (loaded.trigger != trigger) loaded = loadFor(trigger) }
        content(WidgetGate.show(locked, hidden, loaded.state))
    }
}

/** Net worth and its 30-day change. */
class BalanceWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideGated(context, ::loadBalanceWidget) { state -> WidgetFrame(title = wstr(R.string.widget_title_net_worth)) { BalanceBody(state) } }
    }
}

/** This month's spending and its biggest categories. */
class SpendingWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideGated(context, ::loadSpendingWidget) { state -> WidgetFrame(title = wstr(R.string.widget_title_spent_month)) { SpendingBody(state) } }
    }
}

/** Up to four capped categories with bars. */
class BudgetsWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideGated(context, ::loadBudgetsWidget) { state -> WidgetFrame(title = wstr(R.string.widget_title_budgets)) { BudgetsBody(state) } }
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

@Composable
internal fun wstr(@androidx.annotation.StringRes id: Int, vararg args: Any): String =
    LocalContext.current.sentence(id, *args)

@Composable
private fun WidgetFrame(title: String, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val c = widgetColors(context)
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(c.background)
            .padding(12.dp)
            .clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
    ) {
        Text(title, style = TextStyle(color = c.muted, fontWeight = FontWeight.Medium))
        Spacer(GlanceModifier.height(4.dp))
        content()
    }
}

@Composable
private fun Message(text: String) {
    val c = widgetColors(LocalContext.current)
    Text(text, style = TextStyle(color = c.muted))
}

@Composable
internal fun <T> StateBody(state: WidgetState<T>, empty: String, normal: @Composable (T) -> Unit) {
    when (state) {
        WidgetState.Locked -> Message(wstr(R.string.widget_locked))
        WidgetState.Hidden -> Message(wstr(R.string.widget_hidden))
        WidgetState.Empty -> Message(empty)
        is WidgetState.Normal -> normal(state.data)
    }
}

@Composable
private fun BalanceBody(state: WidgetState<BalanceWidgetData>) = StateBody(state, wstr(R.string.widget_empty_net_worth)) { d ->
    val c = widgetColors(LocalContext.current)
    Text(d.netWorth.asMoney(d.currency), style = TextStyle(color = c.text, fontWeight = FontWeight.Bold))
    d.change30d?.let { change ->
        val sign = when (WidgetData.changeSign(change)) { 1 -> "+"; -1 -> "−"; else -> "" }
        Text(wstr(R.string.widget_change_30d, "$sign${abs(change).asMoney(d.currency)}"), style = TextStyle(color = c.muted))
    }
}

@Composable
private fun SpendingBody(state: WidgetState<SpendingWidgetData>) = StateBody(state, wstr(R.string.widget_empty_spending)) { d ->
    val c = widgetColors(LocalContext.current)
    Text(d.spentThisMonth.asMoney(d.currency), style = TextStyle(color = c.text, fontWeight = FontWeight.Bold))
    d.top.forEach { line ->
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            Text(line.name, style = TextStyle(color = c.muted))
            Text("  " + line.amount.asMoney(d.currency), style = TextStyle(color = c.text))
        }
    }
}

@Composable
private fun BudgetsBody(state: WidgetState<BudgetsWidgetData>) = StateBody(state, wstr(R.string.widget_empty_budgets)) { d ->
    val c = widgetColors(LocalContext.current)
    d.lines.forEach { line ->
        Column(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 4.dp)) {
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                Text("${line.icon} ${line.name}", style = TextStyle(color = c.text))
                Text(
                    "  ${line.spent.asMoney(d.currency)} / ${line.cap.asMoney(d.currency)}",
                    style = TextStyle(color = if (line.over) c.danger else c.muted),
                )
            }
            LinearProgressIndicator(
                progress = line.fraction.coerceIn(0.0, 1.0).toFloat(),
                modifier = GlanceModifier.fillMaxWidth().height(6.dp),
                color = if (line.over) c.danger else c.accent,
                backgroundColor = c.track,
            )
        }
    }
}

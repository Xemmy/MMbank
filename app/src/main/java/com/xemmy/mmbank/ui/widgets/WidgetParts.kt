package com.xemmy.mmbank.ui.widgets

import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNightColor
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.xemmy.mmbank.R
import com.xemmy.mmbank.domain.model.ColorPalette
import com.xemmy.mmbank.domain.model.ThemeMode
import com.xemmy.mmbank.domain.widget.TextBox
import com.xemmy.mmbank.domain.widget.TextRuler
import com.xemmy.mmbank.domain.widget.WidgetFit
import com.xemmy.mmbank.domain.widget.WidgetSpace
import com.xemmy.mmbank.domain.widget.WidgetState
import com.xemmy.mmbank.ui.MainActivity
import com.xemmy.mmbank.ui.navigation.WidgetRoutes
import com.xemmy.mmbank.ui.navigation.WidgetTap
import com.xemmy.mmbank.ui.theme.MMColors
import com.xemmy.mmbank.ui.theme.mmColors
import com.xemmy.mmbank.util.BidiText
import com.xemmy.mmbank.util.readsRightToLeft
import com.xemmy.mmbank.util.sentence

/** Token colours for a widget from the user's colour theme and dark/light choice (never raw hex). */
internal class WidgetColors(
    val background: ColorProvider,
    val text: ColorProvider,
    val muted: ColorProvider,
    val accent: ColorProvider,
    val track: ColorProvider,
    val danger: ColorProvider,
    val moneyIn: ColorProvider,
)

/** The app's own dark or light when the user chose one, else whichever the phone is in at the moment. */
internal fun widgetColors(palette: ColorPalette, mode: ThemeMode): WidgetColors {
    val day = mmColors(palette, dark = mode.resolve(systemDark = false))
    val night = mmColors(palette, dark = mode.resolve(systemDark = true))
    fun cp(pick: (MMColors) -> Color): ColorProvider = DayNightColor(day = pick(day), night = pick(night))
    return WidgetColors(
        background = cp { it.surface },
        text = cp { it.textPrimary },
        muted = cp { it.textSecondary },
        accent = cp { it.accent },
        track = cp { it.borderStrong },
        danger = cp { it.danger },
        moneyIn = cp { it.moneyIn },
    )
}

/** Set by [provideGated], so a change of theme redraws a widget whose session is still alive. */
internal val LocalWidgetColors = staticCompositionLocalOf<WidgetColors> { error("Widgets go through provideGated") }

@Composable
internal fun wstr(@StringRes id: Int, vararg args: Any): String = LocalContext.current.sentence(id, *args)

/** Measures with the font and text size a home-screen TextView uses. */
private class PhoneRuler(private val resources: Resources) : TextRuler {
    private val metrics = resources.displayMetrics

    override fun measure(text: String, sp: Int, strong: Boolean, maxWidth: Float?): TextBox {
        val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
            density = metrics.density
            // Through TypedValue, because a large text size does not grow every size alike.
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp.toFloat(), metrics)
            typeface = if (strong) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val width = maxWidth?.let { (it * metrics.density).toInt().coerceAtLeast(1) } ?: UNLIMITED
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(true)
            .apply { if (android.os.Build.VERSION.SDK_INT >= 28) setUseLineSpacingFromFallbacks(true) }
            .build()
        val widest = (0 until layout.lineCount).maxOfOrNull { layout.getLineWidth(it) } ?: 0f
        return TextBox(widest * SAFETY / metrics.density, layout.height / metrics.density)
    }

    private companion object {
        const val UNLIMITED = 1 shl 20

        /** The home screen rounds differently, and some phones widen the letters a little. */
        const val SAFETY = 1.03f
    }
}

/** What a widget needs to lay itself out: the room it has and how large a text gets there. */
internal class WidgetSheet(val space: WidgetSpace, val ruler: TextRuler) {
    /** Titles and side texts: a little larger where there is plenty of room. */
    val smallSp: Int = if (space.height >= 150f && space.width >= 230f) 15 else 13

    fun height(text: String, sp: Int, strong: Boolean = false, maxWidth: Float? = null) = ruler.measure(text, sp, strong, maxWidth).height
    fun width(text: String, sp: Int, strong: Boolean = false) = ruler.measure(text, sp, strong, null).width

    /** The height of a line with a text at each end. */
    fun rowHeight(name: String, end: String) = maxOf(height(name, smallSp), height(end, smallSp))
    fun fits(texts: List<String>, sp: Int, strong: Boolean = false) = WidgetFit.firstThatFits(texts, sp, strong, space.width, ruler)

    /** The longest of [texts] that fits, or the last one cut short. */
    fun title(texts: List<String>): String =
        fits(texts, smallSp, strong = true) ?: WidgetFit.oneLine(texts.last(), smallSp, true, space.width, ruler)
}

/** Opens the app without stacking a second copy of it on the one already running. */
internal fun openApp(context: Context, tap: WidgetTap): Action = actionStartActivity(
    Intent(context, MainActivity::class.java)
        .addFlags(MainActivity.OPEN_FLAGS)
        .putExtra(WidgetRoutes.EXTRA_TAP, tap.name),
)

/**
 * The surface of every widget, and what it says while there are no figures to show: [empty] is
 * ways to say that there are none yet, the full one first.
 */
@Composable
internal fun <T> WidgetFrame(
    state: WidgetState<T>,
    tap: WidgetTap,
    title: String,
    empty: List<String>,
    content: @Composable (WidgetSheet, T) -> Unit,
) {
    val context = LocalContext.current
    val size = LocalSize.current
    val sheet = WidgetSheet(WidgetSpace.of(size.width.value, size.height.value), remember(context) { PhoneRuler(context.resources) })
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(ImageProvider(R.drawable.widget_background), ContentScale.FillBounds, ColorFilter.tint(LocalWidgetColors.current.background))
            .padding(horizontal = sheet.space.sidePadding.dp, vertical = sheet.space.topPadding.dp)
            .clickable(openApp(context, tap)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (state) {
            WidgetState.Locked -> Message(sheet, title, listOf(wstr(R.string.widget_locked), wstr(R.string.widget_locked_short)))
            WidgetState.Hidden -> Message(sheet, title, listOf(wstr(R.string.widget_hidden)))
            WidgetState.Empty -> Message(sheet, title, empty)
            is WidgetState.Normal -> content(sheet, state.data)
        }
    }
}

/** Widget text. Its size comes from [WidgetFit], since a widget can't use the app's typography. */
internal fun widgetText(color: ColorProvider, sp: Int, weight: FontWeight? = null) = TextStyle(color = color, fontSize = sp.sp, fontWeight = weight)

@Composable
private fun Message(sheet: WidgetSheet, title: String, texts: List<String>) {
    val space = sheet.space
    val heading = sheet.title(listOf(title))
    val headingHeight = sheet.height(heading, sheet.smallSp, strong = true) + TITLE_GAP
    fun fitting(room: Float) = texts.firstNotNullOfOrNull { text ->
        MESSAGE_SIZES.firstOrNull { sheet.height(text, it, maxWidth = space.width) <= room }?.let { text to it }
    }
    val underHeading = fitting(space.height - headingHeight)
    val (text, sp) = underHeading ?: fitting(space.height) ?: (texts.last() to MESSAGE_SIZES.last())
    if (underHeading != null) Title(sheet, heading)
    // Whole lines only, should even the message alone not fit.
    val lines = (space.height / sheet.height(heading, sp)).toInt().coerceAtLeast(1)
    Text(text, style = widgetText(LocalWidgetColors.current.muted, sp), maxLines = lines)
}

@Composable
internal fun Title(sheet: WidgetSheet, text: String) {
    Text(
        text,
        style = widgetText(LocalWidgetColors.current.muted, sheet.smallSp, FontWeight.Medium),
        maxLines = 1,
    )
    Gap(TITLE_GAP)
}

@Composable
internal fun Headline(text: String, sp: Int, color: ColorProvider = LocalWidgetColors.current.text) {
    Text(inOrder(text), style = widgetText(color, sp, FontWeight.Bold), maxLines = 1)
}

@Composable
internal fun Detail(text: String, sp: Int, color: ColorProvider = LocalWidgetColors.current.muted) {
    Text(text, style = widgetText(color, sp), maxLines = 1)
}

/**
 * An amount or an English name standing alone, in its own order: on an Arabic home screen
 * "≈ 1,234.50 AED" would read "AED 1,234.50 ≈".
 */
@Composable
internal fun inOrder(text: String): String = BidiText.piece(text, LocalContext.current.resources.readsRightToLeft)

@Composable
internal fun Gap(height: Float) = Spacer(GlanceModifier.height(height.dp))

/** A rounded bar, drawn as two tinted shapes: the system's own bar can't take the app's colours on older phones. */
@Composable
internal fun Bar(sheet: WidgetSheet, fraction: Double, over: Boolean) {
    val c = LocalWidgetColors.current
    val shape = ImageProvider(R.drawable.widget_bar)
    val filled = (sheet.space.width * fraction.coerceIn(0.0, 1.0)).toFloat()
    Box(GlanceModifier.fillMaxWidth().height(BAR_HEIGHT.dp), contentAlignment = Alignment.CenterStart) {
        Image(shape, null, GlanceModifier.fillMaxWidth().height(BAR_HEIGHT.dp), ContentScale.FillBounds, ColorFilter.tint(c.track))
        if (filled > 0f) {
            Image(
                shape, null, GlanceModifier.width(filled.coerceAtLeast(BAR_HEIGHT).dp).height(BAR_HEIGHT.dp),
                ContentScale.FillBounds, ColorFilter.tint(if (over) c.danger else c.accent),
            )
        }
    }
}

internal const val TITLE_GAP = 2f
internal const val BAR_HEIGHT = 6f
private val MESSAGE_SIZES = listOf(15, 14, 13, 12)

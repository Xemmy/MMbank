package com.xemmy.mmbank.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.xemmy.mmbank.ui.theme.MMMotion
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.AmountText

/**
 * A 0..1 reveal clock for a chart showing [dataKey] (use a content hash of its
 * values). It plays once per data set: the played key is saved, so scrolling a
 * card back into view or returning to a tab does not replay it, while new data
 * (another period) does. Drawn complete when [enabled] is false (balances
 * hidden) or Motion is Off. Read `.value` only inside draw lambdas so the chart
 * redraws without recomposing.
 */
@Composable
fun rememberRevealProgress(dataKey: Int, enabled: Boolean = true): State<Float> {
    val millis = MMTheme.motion.chartRevealMillis
    val on = enabled && millis != null
    var playedKey by rememberSaveable { mutableStateOf<Int?>(null) }
    val progress = remember { Animatable(revealStart(playedKey, dataKey, on)) }
    LaunchedEffect(dataKey, on) {
        if (on && millis != null && playedKey != dataKey) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(millis, easing = MMMotion.EmphasizedDecelerate))
        } else {
            progress.snapTo(1f)
        }
        playedKey = dataKey
    }
    return progress.asState()
}

/**
 * The value to display while [target] counts up (Motion Full only). The first
 * value counts from 0; later changes count from what is on screen, so an update
 * mid-count never jumps. Snaps when [enabled] is false (hidden balances) or
 * Motion is Subtle/Off. The last settled value is saved, so a restored screen
 * shows its figure at once instead of counting again.
 */
@Composable
fun rememberCountUp(target: Double, enabled: Boolean = true, fractionDigits: Int = 2): State<Double> {
    val millis = MMTheme.motion.countUpMillis
    val on = enabled && millis != null
    var settled by rememberSaveable { mutableStateOf<Double?>(null) }
    val shown = remember { mutableDoubleStateOf(animationStart(settled, target, on) ?: target) }
    LaunchedEffect(target, on) {
        val start = animationStart(if (settled == null) null else shown.doubleValue, target, on)
        if (start == null || millis == null) {
            shown.doubleValue = target
        } else {
            val clock = Animatable(0f)
            clock.animateTo(1f, tween(millis, easing = MMMotion.EmphasizedDecelerate)) {
                shown.doubleValue = countUpValue(start, target, value, fractionDigits)
            }
            shown.doubleValue = target
        }
        settled = target
    }
    return shown
}

/**
 * [target] (0..1) eased in: fills from 0 the first time it is shown, then moves
 * between values. Snaps when Motion is Off. Read `.value` inside the progress
 * lambda / draw phase.
 */
@Composable
fun rememberAnimatedFraction(target: Float): State<Float> {
    val millis = MMTheme.motion.progressMillis
    var filled by rememberSaveable { mutableStateOf(false) }
    val fraction = remember { Animatable(if (millis == null || filled) target else 0f) }
    LaunchedEffect(target, millis) {
        if (millis == null) {
            fraction.snapTo(target)
        } else {
            fraction.animateTo(target, tween(millis, easing = MMMotion.EmphasizedDecelerate))
        }
        filled = true
    }
    return fraction.asState()
}

/**
 * [AmountText] whose figure counts up to [value]. [display] formats any value the
 * way the screen already does (e.g. `netWorthDisplay`). TalkBack reads only the
 * final figure, never the in-between ones.
 */
@Composable
fun CountUpAmountText(
    value: Double,
    hidden: Boolean,
    display: (Double) -> String,
    color: Color,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleMedium,
    fitWidth: Boolean = false,
    fractionDigits: Int = 2,
) {
    val shown by rememberCountUp(value, enabled = !hidden, fractionDigits = fractionDigits)
    val final = display(value)
    AmountText(
        display = display(shown),
        color = color,
        modifier = modifier.clearAndSetSemantics { contentDescription = final },
        style = style,
        fitWidth = fitWidth,
    )
}

/** A plain one-line [Text] whose figure counts up to [value]; TalkBack reads only the final text. */
@Composable
fun CountUpText(
    value: Double,
    hidden: Boolean,
    display: (Double) -> String,
    color: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
    fractionDigits: Int = 2,
) {
    val shown by rememberCountUp(value, enabled = !hidden, fractionDigits = fractionDigits)
    val final = display(value)
    Text(
        text = display(shown),
        modifier = modifier.clearAndSetSemantics { contentDescription = final },
        color = color,
        style = style,
        fontWeight = fontWeight,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

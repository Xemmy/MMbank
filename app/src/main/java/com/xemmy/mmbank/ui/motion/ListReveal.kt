package com.xemmy.mmbank.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.ui.theme.MMMotion
import com.xemmy.mmbank.ui.theme.MMTheme

/**
 * One list's first-show entrance: rows fade in (and, at Motion Full, slide up a
 * little) one after another. A single clock drives every row; each row's turn is
 * given by the order rows are first composed, which is top to bottom on the
 * first layout. Rows scrolled into view later are already complete, and a
 * restored screen does not replay it.
 */
@Stable
class ListReveal internal constructor(
    private val clock: State<Float>,
    private val itemMillis: Int,
    private val stepMillis: Int,
    internal val slidePx: Float,
) {
    private val order = HashMap<Any, Int>()

    /** The row's turn: its position in first-composition order (stable once assigned). */
    internal fun indexOf(key: Any): Int = order.getOrPut(key) { order.size }

    /** Entrance progress 0..1 for [index]; read in the draw/layer phase only. */
    internal fun progress(index: Int): Float = staggeredProgress(index, clock.value, itemMillis, stepMillis)
}

@Composable
fun rememberListReveal(): ListReveal {
    val motion = MMTheme.motion
    val itemMillis = motion.listEnterMillis ?: 0
    val stepMillis = motion.listStaggerMillis
    val total = itemMillis + stepMillis * (MAX_STAGGERED_ROWS - 1)
    var played by rememberSaveable { mutableStateOf(false) }
    val clock = remember { Animatable(if (itemMillis == 0 || played) total.toFloat() else 0f) }
    LaunchedEffect(Unit) {
        if (itemMillis > 0 && !played) {
            clock.animateTo(total.toFloat(), tween(total, easing = LinearEasing))
        } else {
            clock.snapTo(total.toFloat())
        }
        played = true
    }
    val slidePx = with(LocalDensity.current) { motion.listSlideDp.dp.toPx() }
    return remember(clock, itemMillis, stepMillis, slidePx) { ListReveal(clock.asState(), itemMillis, stepMillis, slidePx) }
}

/** Fades (and slides) this row in on the list's first show; [key] is the row's lazy key. */
fun Modifier.revealIn(reveal: ListReveal, key: Any): Modifier {
    val index = reveal.indexOf(key)
    return graphicsLayer {
        val p = reveal.progress(index)
        alpha = p
        translationY = (1f - p) * reveal.slidePx
    }
}

/**
 * `animateItem()` for this row at the current Motion level: springs at Full,
 * short tweens at Subtle, nothing at Off. Use on the item's root only.
 */
@Composable
fun LazyItemScope.motionItem(): Modifier {
    val motion = MMTheme.motion
    return when {
        !motion.itemPlacement -> Modifier
        motion.springs -> Modifier.animateItem()
        else -> Modifier.animateItem(
            fadeInSpec = tween(MMMotion.MEDIUM),
            placementSpec = tween(MMMotion.MEDIUM),
            fadeOutSpec = tween(MMMotion.SHORT),
        )
    }
}

/**
 * A keyed lazy item that enters with [reveal] and animates when it moves, is
 * added or is removed. Wraps [content] in a Column carrying both modifiers (a
 * Column, not a Box, so an item that emits several composables still stacks
 * them the way the lazy list itself would).
 */
fun LazyListScope.revealItem(
    key: Any,
    reveal: ListReveal,
    content: @Composable LazyItemScope.() -> Unit,
) {
    item(key = key) {
        val scope = this
        Column(motionItem().revealIn(reveal, key)) { scope.content() }
    }
}

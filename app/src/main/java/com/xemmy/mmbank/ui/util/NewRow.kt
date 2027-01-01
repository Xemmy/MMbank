package com.xemmy.mmbank.ui.util

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import com.xemmy.mmbank.domain.model.MotionLevel
import com.xemmy.mmbank.ui.theme.MMTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/**
 * Shows the user the row they have just added. A new account or bill often lands where the list
 * isn't looking (at the end, or in another group), so the list goes to it and it lights up briefly.
 */
@Stable
class NewRowSpotlight internal constructor() {
    private var expectedAt: Long? = null

    /** The rows to light now. */
    var lit by mutableStateOf<Set<Long>>(emptySet())
        internal set

    /** Call when the user saves something new, just before it is written. */
    fun expect() {
        expectedAt = System.nanoTime()
    }

    internal fun expecting(): Boolean = expectedAt?.let { System.nanoTime() - it < EXPECT_NANOS } == true

    internal fun found() {
        expectedAt = null
    }
}

/**
 * [ids] are the rows on screen in order, null until they were read once. Only rows that appear after
 * [NewRowSpotlight.expect] count, so a payment captured meanwhile never moves the list. A screen whose
 * editor is a page of its own passes [addedOnAnotherPage] instead: what is new when the user comes
 * back is what they added. [keyOf] is the row's key in the list.
 */
@Composable
fun rememberNewRowSpotlight(
    list: LazyListState,
    ids: List<Long>?,
    addedOnAnotherPage: Boolean = false,
    keyOf: (Long) -> Any = { it },
): NewRowSpotlight {
    val spotlight = remember { NewRowSpotlight() }
    var seen by rememberSaveable { mutableStateOf<LongArray?>(null) }
    val animate = MMTheme.motion.level != MotionLevel.OFF
    val key by rememberUpdatedState(keyOf)
    LaunchedEffect(ids) {
        if (ids == null) return@LaunchedEffect
        val added = addedRows(seen?.toList(), ids, addedOnAnotherPage || spotlight.expecting())
        seen = ids.toLongArray()
        if (added.isEmpty()) return@LaunchedEffect
        spotlight.found()
        spotlight.lit = added.toSet()
        try {
            try {
                list.scrollToRow(key(added.first()), ids.map { key(it) }, animate)
            } catch (e: CancellationException) {
                // The user took hold of the list: it stays where they put it, and the row still lights up.
                currentCoroutineContext().ensureActive()
            }
            delay(LIT_MILLIS)
        } finally {
            spotlight.lit = emptySet()
        }
    }
    return spotlight
}

/** The rows of [now] that weren't there [before] (null on the first look), when the user is adding one. */
internal fun addedRows(before: List<Long>?, now: List<Long>, adding: Boolean): List<Long> =
    if (before == null || !adding) emptyList() else before.toHashSet().let { old -> now.filterNot { it in old } }

/**
 * Brings the row with [key] fully into view, above the space kept free for the + button. Its place
 * isn't known until it is measured, so the list is searched, towards where [order] (the list's rows
 * from top to bottom) says it is, and then the other way.
 */
suspend fun LazyListState.scrollToRow(key: Any, order: List<Any>, animate: Boolean) {
    // The list has to be measured with the new row in it.
    repeat(2) { withFrameNanos { } }
    suspend fun by(distance: Float) = if (animate) animateScrollBy(distance, tween(SEARCH_MILLIS)) else scrollBy(distance)
    val places = order.withIndex().associate { (place, rowKey) -> rowKey to place }
    val first = if (liesAbove(places[key], layoutInfo.visibleItemsInfo.mapNotNull { places[it.key] })) -1 else 1
    for (direction in intArrayOf(first, -first)) {
        while (true) {
            val info = layoutInfo
            val end = info.viewportEndOffset - info.afterContentPadding
            val row = info.visibleItemsInfo.firstOrNull { it.key == key }
            if (row != null) {
                val off = rowOffset(row.offset, row.size, end)
                if (off != 0) by(off.toFloat())
                return
            }
            val step = (end * 0.8f).coerceAtLeast(1f)
            if (by(direction * step) == 0f) break
        }
    }
}

/** Whether the row at [place] comes before every row now on screen ([visible]: their places). */
internal fun liesAbove(place: Int?, visible: List<Int>): Boolean =
    place != null && visible.isNotEmpty() && visible.all { place < it }

/** How far to scroll so a row at [offset], [size] tall, sits between the top (0) and [end]. */
internal fun rowOffset(offset: Int, size: Int, end: Int): Int = when {
    offset < 0 || size >= end -> offset
    offset + size > end -> offset + size - end
    else -> 0
}

/** The soft wash of colour over a row while it is [lit]; it fades by itself. */
@Composable
fun Modifier.spotlight(lit: Boolean, shape: Shape = MaterialTheme.shapes.medium): Modifier {
    val moving = MMTheme.motion.level != MotionLevel.OFF
    val strength = animateFloatAsState(
        if (lit) 1f else 0f,
        if (moving) tween(if (lit) 200 else 700) else snap(),
        label = "spotlight",
    )
    val colour = MaterialTheme.colorScheme.primary
    return drawWithContent {
        drawContent()
        if (strength.value > 0f) {
            drawOutline(shape.createOutline(size, layoutDirection, this), colour, alpha = strength.value * SPOTLIGHT_ALPHA)
        }
    }
}

private const val EXPECT_NANOS = 10_000_000_000L
private const val LIT_MILLIS = 1_600L
private const val SEARCH_MILLIS = 220
private const val SPOTLIGHT_ALPHA = 0.22f

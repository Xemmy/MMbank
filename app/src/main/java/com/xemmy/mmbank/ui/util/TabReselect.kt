package com.xemmy.mmbank.ui.util

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import com.xemmy.mmbank.domain.model.MotionLevel
import com.xemmy.mmbank.ui.navigation.AppTab
import com.xemmy.mmbank.ui.theme.MMTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Taps on the tab that is already open. An event, not a counter: a screen that comes back later
 * must not scroll because of a tap made before it was shown.
 */
val LocalTabReselect = staticCompositionLocalOf<Flow<AppTab>> { emptyFlow() }

/** Runs [action] when the user taps [tab] while its root is already on screen. */
@Composable
fun OnTabReselected(tab: AppTab, action: suspend (animate: Boolean) -> Unit) {
    val taps = LocalTabReselect.current
    val latest by rememberUpdatedState(action)
    val animate by rememberUpdatedState(MMTheme.motion.level != MotionLevel.OFF)
    LaunchedEffect(taps, tab) {
        taps.collect { if (it == tab) latest(animate) }
    }
}

/** Back to the first row. From far down it jumps close first, so the way up stays short. */
suspend fun LazyListState.backToTop(animate: Boolean) {
    if (!animate) return scrollToItem(0)
    if (firstVisibleItemIndex > MAX_ANIMATED_ROWS) scrollToItem(MAX_ANIMATED_ROWS)
    animateScrollToItem(0)
}

suspend fun ScrollState.backToTop(animate: Boolean) {
    if (animate) animateScrollTo(0) else scrollTo(0)
}

private const val MAX_ANIMATED_ROWS = 12

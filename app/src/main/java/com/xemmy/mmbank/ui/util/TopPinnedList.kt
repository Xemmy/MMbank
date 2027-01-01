package com.xemmy.mmbank.ui.util

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember

/**
 * List state for a screen whose top cards load at different moments (Home's setup, capture and
 * review cards). A lazy list keeps the row it was showing in place when others are inserted above
 * it, so the screen opened already scrolled past its first cards. While the list sits at its very
 * top, a change in [topCards] keeps it there; once the user has scrolled down nothing moves.
 *
 * [topCards] says which cards show now, e.g. `showBanner, setup != null`: pass every flag that
 * can add or remove a card.
 *
 * What the list shows must be plain values on such a screen (`val state = ….collectAsState().value`,
 * never `by`): a delegate is read again when the list is measured, so a card could be in the list
 * before this function had heard of it, and Home now and then opened scrolled down (0.202.0).
 */
@Composable
fun rememberTopPinnedListState(vararg topCards: Any?): LazyListState {
    val state = rememberLazyListState()
    val now = topCards.toList()
    val seen = remember { arrayOf<List<Any?>?>(null) }
    // Runs after this composition is applied and before the list is measured with the new cards.
    SideEffect {
        val before = seen[0]
        seen[0] = now
        if (keepAtTop(before, now, state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)) {
            state.requestScrollToItem(0)
        }
    }
    return state
}

/** True when the cards changed ([before] is null on first show) while the list was at its very top. */
internal fun keepAtTop(before: List<Any?>?, now: List<Any?>, firstIndex: Int, firstOffset: Int): Boolean =
    before != null && before != now && firstIndex == 0 && firstOffset == 0

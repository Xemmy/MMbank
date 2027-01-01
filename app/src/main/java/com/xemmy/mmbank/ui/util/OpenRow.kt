package com.xemmy.mmbank.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * The row a pop-up is open for; null = closed. Android closes an app in the background when it needs
 * the memory, and a pop-up kept with plain `remember` was gone when the user came back, with
 * everything typed in it. The row itself can't be kept over that, so its id is, and [rows] gives the
 * row again. What is typed in the pop-up is kept by `rememberSaveable` in the pop-up itself.
 *
 * Use it for a pop-up people type in: `var editing by rememberOpenRow(state.bills) { it.id }`.
 */
@Composable
fun <T : Any> rememberOpenRow(rows: List<T>, idOf: (T) -> Any): MutableState<T?> {
    val openId = rememberSaveable { mutableStateOf<Any?>(null) }
    val current = rememberUpdatedState(rows)
    return remember { OpenRow(openId, current, idOf) }
}

@Stable
internal class OpenRow<T : Any>(
    /** A number or a text: something Android can keep. */
    private val openId: MutableState<Any?>,
    private val rows: State<List<T>>,
    private val idOf: (T) -> Any,
) : MutableState<T?> {
    /** The row as it was tapped, so the pop-up doesn't change under the user's hands. */
    private var tapped by mutableStateOf<T?>(null)

    override var value: T?
        get() {
            val id = openId.value ?: return null
            return tapped?.takeIf { idOf(it) == id } ?: rows.value.firstOrNull { idOf(it) == id }
        }
        set(row) {
            tapped = row
            openId.value = row?.let(idOf)
        }

    override fun component1(): T? = value
    override fun component2(): (T?) -> Unit = { value = it }
}

package com.xemmy.mmbank.ui.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.domain.model.MotionLevel
import com.xemmy.mmbank.ui.theme.MMTheme

/**
 * When the + shows. It floats over the end of a row, which is where the amounts are, so it steps
 * aside while the user reads on down the page and comes back as soon as they scroll up or reach
 * either end. Pure, so it is unit-tested.
 */
internal class AddButtonRule(private val slop: Float) {
    var shown = true
        private set
    private var travelled = 0f

    /** [moved]: how far the page followed the finger (down the page is negative). [leftOver]: what it couldn't follow, at an end. */
    fun scrolled(moved: Float, leftOver: Float): Boolean {
        if (leftOver != 0f) {
            show()
        } else if (moved != 0f) {
            if (moved * travelled < 0f) travelled = 0f
            travelled += moved
            if (travelled <= -slop) shown = false
            if (travelled >= slop) shown = true
        }
        return shown
    }

    fun show() {
        shown = true
        travelled = 0f
    }
}

/** Follows a page's scrolling for [MMAddButton]: put [scrolling] on the page with `Modifier.nestedScroll`. */
@Stable
class AddButtonState internal constructor(slop: Float) {
    private val rule = AddButtonRule(slop)

    var shown by mutableStateOf(true)
        private set

    val scrolling: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            shown = rule.scrolled(consumed.y, available.y)
            return Offset.Zero
        }
    }

    /** The page moved by itself (back to the top, another page): the + is there again. */
    fun show() {
        rule.show()
        shown = true
    }
}

@Composable
fun rememberAddButtonState(): AddButtonState {
    val slop = with(LocalDensity.current) { SLOP.toPx() }
    return remember { AddButtonState(slop) }
}

/** The one + of a screen. [state] makes it step aside while the page is scrolled down. */
@Composable
fun MMAddButton(onClick: () -> Unit, label: String, state: AddButtonState, enabled: Boolean = true) {
    val still = MMTheme.motion.level == MotionLevel.OFF
    AnimatedVisibility(
        visible = enabled && state.shown,
        enter = if (still) EnterTransition.None else fadeIn() + scaleIn(initialScale = 0.6f),
        exit = if (still) ExitTransition.None else fadeOut() + scaleOut(targetScale = 0.6f),
    ) {
        FloatingActionButton(onClick = onClick) { Icon(Icons.Filled.Add, contentDescription = label) }
    }
}

private val SLOP = 24.dp

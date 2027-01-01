package com.xemmy.mmbank.ui.designsystem

import android.view.WindowManager
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme

/**
 * The app's dialog: every pop-up that isn't a date picker or a bottom sheet uses it (DesignLintTest).
 *
 * - **The body scrolls.** Material gives the body whatever height is left and squashes what doesn't
 *   fit, so on a small phone, or with large text, the last fields of a form had no height at all.
 *   A hairline above or below the body says there is more. A body that is a lazy list scrolls by
 *   itself: pass [scrolls] = false and use [DialogList].
 * - **One width**, the screen less a gutter each side. Left to itself, Android lays a dialog out
 *   twice on every pass, first at 320 dp and then at its real width. A field label that fits on one
 *   line at one of them and wraps at the other then asks for another pass, for ever: the form
 *   jumped between two heights and kept the phone busy until it was closed.
 * - **It gets shorter when the keyboard opens** ([RoomForKeyboard]), so the field being typed in and
 *   the buttons are both above the keys.
 * - **A [form] stays open** when the screen beside it is touched. People do that to put the keyboard
 *   away, and lost everything they had typed. Cancel and Back still close it.
 */
@Composable
fun MMAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    scrolls: Boolean = true,
    form: Boolean = false,
    containerColor: Color = MMTheme.colors.surfaceOverlay,
) {
    val scroll = rememberScrollState()
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            RoomForKeyboard()
            confirmButton()
        },
        modifier = Modifier
            .padding(horizontal = MMSpacing.gutter, vertical = MMSpacing.xl)
            .widthIn(max = MAX_WIDTH)
            .fillMaxWidth()
            .then(modifier),
        dismissButton = dismissButton,
        title = title,
        text = text?.let { body ->
            {
                if (scrolls) {
                    Column(Modifier.moreHairlines(scroll, MMTheme.colors.borderStrong).verticalScroll(scroll)) { body() }
                } else {
                    body()
                }
            }
        },
        shape = MMAlertDialogShape,
        containerColor = containerColor,
        titleContentColor = MMTheme.colors.textPrimary,
        textContentColor = MMTheme.colors.textSecondary,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = !form),
    )
}

/**
 * Asks Android to lay this pop-up out above the keyboard. Unasked, it looks for a scrolling View, finds
 * none (Compose scrolls by itself) and slides the pop-up up at its full height instead: Save ended up
 * behind the keys, and so did the fields after the one in use.
 */
@Composable
private fun RoomForKeyboard() {
    val view = LocalView.current
    SideEffect {
        // The replacement (insets) is for windows that draw behind the bars; a pop-up doesn't.
        @Suppress("DEPRECATION")
        (view.parent as? DialogWindowProvider)?.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }
}

/** Material's widest dialog; on a tablet the pop-up stays this wide. */
private val MAX_WIDTH = 560.dp

/** The corners of every pop-up; a glass one passes it to `glassSurface`. */
val MMAlertDialogShape: Shape
    @Composable get() = MaterialTheme.shapes.large

/**
 * A long list in a pop-up ([MMAlertDialog] with scrolls = false). The same hairlines say that it goes
 * on: a list that happened to end in a heading looked as if there were nothing under it.
 */
@Composable
fun DialogList(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: LazyListScope.() -> Unit,
) = LazyColumn(
    modifier = modifier.fillMaxWidth().moreHairlines(state, MMTheme.colors.borderStrong),
    state = state,
    contentPadding = contentPadding,
    verticalArrangement = verticalArrangement,
    content = content,
)

/** A hairline along the edge behind which there is more to scroll to. */
private fun Modifier.moreHairlines(scroll: ScrollableState, color: Color): Modifier = drawWithContent {
    drawContent()
    val line = 1.dp.toPx()
    if (scroll.canScrollBackward) drawLine(color, Offset(0f, line / 2), Offset(size.width, line / 2), line)
    if (scroll.canScrollForward) drawLine(color, Offset(0f, size.height - line / 2), Offset(size.width, size.height - line / 2), line)
}

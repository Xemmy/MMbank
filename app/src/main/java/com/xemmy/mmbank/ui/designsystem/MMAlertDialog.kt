package com.xemmy.mmbank.ui.designsystem

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme

/**
 * The app's dialog: every pop-up that isn't a date picker or a bottom sheet uses it (DesignLintTest).
 *
 * - **The body scrolls.** Material gives the body whatever height is left and squashes what doesn't
 *   fit, so on a small phone, or with large text, the last fields of a form had no height at all.
 *   A hairline above or below the body says there is more. A body that is a lazy list scrolls by
 *   itself: pass [scrolls] = false.
 * - **One width**, the screen less a gutter each side. Left to itself, Android lays a dialog out
 *   twice on every pass, first at 320 dp and then at its real width. A field label that fits on one
 *   line at one of them and wraps at the other then asks for another pass, for ever: the form
 *   jumped between two heights and kept the phone busy until it was closed.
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
        confirmButton = confirmButton,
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

/** Material's widest dialog; on a tablet the pop-up stays this wide. */
private val MAX_WIDTH = 560.dp

/** The corners of every pop-up; a glass one passes it to `glassSurface`. */
val MMAlertDialogShape: Shape
    @Composable get() = MaterialTheme.shapes.large

/** A hairline along the edge behind which there is more to scroll to. */
private fun Modifier.moreHairlines(scroll: ScrollState, color: Color): Modifier = drawWithContent {
    drawContent()
    val line = 1.dp.toPx()
    if (scroll.canScrollBackward) drawLine(color, Offset(0f, line / 2), Offset(size.width, line / 2), line)
    if (scroll.canScrollForward) drawLine(color, Offset(0f, size.height - line / 2), Offset(size.width, size.height - line / 2), line)
}

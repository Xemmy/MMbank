package com.xemmy.mmbank.ui.designsystem

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import com.xemmy.mmbank.ui.theme.MMTheme

/** How small a figure may get before it is allowed to run out of room. */
private const val MIN_FIGURE_SP = 12f

/**
 * A figure on one line, whatever its size: a long one gets smaller letters instead of dropping its
 * currency to a second line. [text] is already worded (and hidden) by the caller.
 */
@Composable
fun FittedText(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = MMTheme.colors.textPrimary) {
    val size = style.fontSize
    Text(
        text = text,
        modifier = modifier,
        color = color,
        style = style,
        maxLines = 1,
        softWrap = false,
        autoSize = if (size.isSp) {
            TextAutoSize.StepBased(minFontSize = minOf(MIN_FIGURE_SP, size.value).sp, maxFontSize = size, stepSize = 0.5.sp)
        } else {
            null
        },
    )
}

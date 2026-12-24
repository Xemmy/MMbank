package com.xemmy.mmbank.ui.designsystem

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import com.xemmy.mmbank.R
import com.xemmy.mmbank.ui.util.stringResource

/**
 * The word on a button that stands once per row: TalkBack reads "Paid: DEWA", because "Paid" alone
 * doesn't say which row it belongs to. The arrow of "See all ›" is only for the eye.
 */
@Composable
fun ButtonText(
    text: String,
    about: String,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
) {
    val spoken = stringResource(R.string.cd_action_about, text.trimEnd(' ', '›', '‹'), about)
    Text(text, modifier = Modifier.semantics { contentDescription = spoken }, style = style, color = color)
}

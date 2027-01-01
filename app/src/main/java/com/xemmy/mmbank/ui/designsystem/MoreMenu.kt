package com.xemmy.mmbank.ui.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.xemmy.mmbank.R
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.stringResource

/**
 * The ⋮ at the end of a row: everything that can be done with the row, in words, instead of a
 * line of icons that squeezes its name. [of] is the row's name, read by TalkBack.
 */
@Composable
fun MMMoreMenu(of: String, actions: List<Pair<String, () -> Unit>>, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(onClick = { open = true }) {
            Icon(
                Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.cd_more_actions_for, of),
                tint = MMTheme.colors.textSecondary,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            actions.forEach { (label, onClick) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { open = false; onClick() })
            }
        }
    }
}

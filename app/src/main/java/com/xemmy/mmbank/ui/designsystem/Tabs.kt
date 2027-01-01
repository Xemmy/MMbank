package com.xemmy.mmbank.ui.designsystem

import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import com.xemmy.mmbank.ui.theme.MMTheme

/**
 * Two or three equal tabs under a screen's title. The chosen one takes the accent and the others
 * stay quiet; Material's own row writes every tab in the accent and lays a white strip in Light.
 */
@Composable
fun MMTabs(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MMTheme.colors
    TabRow(
        selectedTabIndex = selected,
        modifier = modifier,
        containerColor = Color.Transparent,
        contentColor = colors.accent,
        divider = { HorizontalDivider(color = colors.borderSubtle) },
    ) {
        labels.forEachIndexed { index, label ->
            Tab(
                selected = index == selected,
                onClick = { onSelect(index) },
                selectedContentColor = colors.accent,
                unselectedContentColor = colors.textSecondary,
                text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

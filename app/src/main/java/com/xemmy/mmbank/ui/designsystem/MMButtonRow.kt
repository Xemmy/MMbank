package com.xemmy.mmbank.ui.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.xemmy.mmbank.ui.theme.MMSpacing

/**
 * Buttons or chips next to each other; one that doesn't fit goes to the next line whole. In a plain
 * Row the last one gets what is left, which on a small phone was a strip one letter wide
 * (DesignLintTest). [atEnd] puts them at the end of the line, as in a pop-up.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MMButtonRow(
    modifier: Modifier = Modifier,
    atEnd: Boolean = false,
    content: @Composable FlowRowScope.() -> Unit,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm, if (atEnd) Alignment.End else Alignment.Start),
        itemVerticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

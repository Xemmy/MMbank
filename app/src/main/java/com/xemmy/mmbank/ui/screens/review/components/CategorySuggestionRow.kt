package com.xemmy.mmbank.ui.screens.review.components

import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.domain.parser.CategorySuggestion
import com.xemmy.mmbank.ui.designsystem.MMAssistChip
import com.xemmy.mmbank.ui.util.stringResource

/**
 * Top AI-recommended category chips (up to 3, from [com.xemmy.mmbank.domain.parser.CategorySuggestionEngine])
 * plus a "More Categories…" chip opening the searchable picker sheet. A
 * single tap on a suggestion assigns it and, via the reactive uncategorized
 * queue, removes the row from the review list. The chips wrap, so no choice
 * is ever hidden past the card's edge.
 */
@Composable
fun CategorySuggestionRow(
    suggestions: List<CategorySuggestion>,
    onSelect: (CategorySuggestion) -> Unit,
    onMoreCategories: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        suggestions.forEach { suggestion ->
            MMAssistChip(
                label = "${suggestion.icon} ${suggestion.name}",
                onClick = { onSelect(suggestion) },
            )
        }
        MMAssistChip(
            label = stringResource(R.string.category_suggestion_row_more_categories),
            onClick = onMoreCategories,
            leadingIcon = { Icon(Icons.Filled.MoreHoriz, contentDescription = null) },
        )
    }
}

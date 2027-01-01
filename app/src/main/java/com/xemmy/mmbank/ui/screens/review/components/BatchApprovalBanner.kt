package com.xemmy.mmbank.ui.screens.review.components

import androidx.compose.foundation.layout.Column
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.stringResource

/**
 * Top-of-queue banner offering to resolve every pending AI category
 * suggestion scored at or above the confidence threshold in one tap (see
 * [com.xemmy.mmbank.ui.screens.review.highConfidenceApprovable]). Renders
 * nothing when [count] is zero.
 */
@Composable
fun BatchApprovalBanner(
    count: Int,
    onApproveAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (count <= 0) return
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            ) {
                Text(
                    pluralStringResource(R.plurals.auto_items_ready, count.toInt(), count.toInt()),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    stringResource(R.string.review_ai_confident, "80%"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Button(onClick = onApproveAll) {
                Text(stringResource(R.string.batch_approval_banner_approve, count))
            }
        }
    }
}

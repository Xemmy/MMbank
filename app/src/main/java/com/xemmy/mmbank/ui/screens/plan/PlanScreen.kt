package com.xemmy.mmbank.ui.screens.plan

import androidx.compose.foundation.layout.PaddingValues
import com.xemmy.mmbank.ui.navigation.AppTab
import com.xemmy.mmbank.ui.util.OnTabReselected
import com.xemmy.mmbank.ui.util.backToTop
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.util.stringResource

/** Plan tab root: one card per planning tool, the upcoming summary first, then two headed sections. */
@Composable
fun PlanScreen(
    onOpen: (String) -> Unit,
    viewModel: PlanViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val statuses by viewModel.statuses.collectAsStateWithLifecycle()
    val scroll = rememberScrollState()
    OnTabReselected(AppTab.PLAN) { animate -> scroll.backToTop(animate) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PlanEntry.grouped().forEach { (group, entries) ->
            group.headingRes()?.let { res ->
                Text(
                    stringResource(res),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp).semantics { heading() },
                )
            }
            entries.forEach { entry -> PlanEntryCard(entry, statuses[entry], onOpen) }
        }
    }
}

@Composable
private fun PlanEntryCard(entry: PlanEntry, status: String?, onOpen: (String) -> Unit) {
    MMCard(Modifier.fillMaxWidth(), onClick = { onOpen(entry.route) }, contentPadding = PaddingValues(0.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MMSpacing.lg),
        ) {
            Icon(entry.icon(), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(entry.titleRes()), style = MaterialTheme.typography.titleMedium)
                // The live status says more than the description, so it takes its place.
                if (status != null) {
                    Text(status, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                } else {
                    Text(
                        stringResource(entry.subtitleRes()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun PlanEntry.icon(): ImageVector = when (this) {
    PlanEntry.UPCOMING -> Icons.Filled.DateRange
    PlanEntry.BUDGETS -> Icons.Filled.PieChart
    PlanEntry.BILLS -> Icons.Filled.Receipt
    PlanEntry.SUBSCRIPTIONS -> Icons.Filled.Autorenew
    PlanEntry.PAY_LATER -> Icons.Filled.Schedule
    PlanEntry.DEBT -> Icons.AutoMirrored.Filled.TrendingDown
    PlanEntry.GOALS -> Icons.Filled.Savings
    PlanEntry.SPLITS -> Icons.Filled.Group
    PlanEntry.REWARDS -> Icons.Filled.CardGiftcard
}

/** The heading over a Plan hub section; the overview at the top has none. */
private fun PlanGroup.headingRes(): Int? = when (this) {
    PlanGroup.OVERVIEW -> null
    PlanGroup.GOING_OUT -> R.string.plan_group_going_out
    PlanGroup.SAVING -> R.string.plan_group_saving
}

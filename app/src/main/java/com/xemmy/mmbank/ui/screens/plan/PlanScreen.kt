package com.xemmy.mmbank.ui.screens.plan

import androidx.compose.foundation.layout.PaddingValues
import com.xemmy.mmbank.ui.navigation.AppTab
import com.xemmy.mmbank.ui.util.OnTabReselected
import com.xemmy.mmbank.ui.util.backToTop
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMCard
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
        Text(stringResource(R.string.plan_plan), style = MaterialTheme.typography.headlineSmall)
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
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(entry.title, style = MaterialTheme.typography.titleMedium)
            Text(
                entry.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Live status: what needs attention, when there is something to say.
            status?.let {
                Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** The heading over a Plan hub section; the overview at the top has none. */
private fun PlanGroup.headingRes(): Int? = when (this) {
    PlanGroup.OVERVIEW -> null
    PlanGroup.GOING_OUT -> R.string.plan_group_going_out
    PlanGroup.SAVING -> R.string.plan_group_saving
}

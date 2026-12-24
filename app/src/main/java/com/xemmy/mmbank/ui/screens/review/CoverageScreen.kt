package com.xemmy.mmbank.ui.screens.review

import androidx.compose.foundation.layout.PaddingValues
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.domain.categorize.CategoryCoverage
import com.xemmy.mmbank.domain.categorize.CategoryCoverage.Step
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMButtonRow
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.designsystem.MMProgressBar
import com.xemmy.mmbank.ui.designsystem.MoneyText
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource

/**
 * "How well is sorting working": how many payments each step sorted (your rules, the shop list,
 * the keyword guess, AI) and the biggest shops nobody recognised, so the user knows which ones
 * to report or file by hand.
 */
@Composable
fun CoverageScreen(
    onBack: () -> Unit,
    viewModel: CoverageViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val report = state.report

    val say = rememberSay()

    MMScaffold(title = stringResource(R.string.coverage_how_well_is_sorting_working), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = MMSpacing.gutter, end = MMSpacing.gutter, top = MMSpacing.sm, bottom = MMSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(MMSpacing.md),
        ) {
            item(key = "summary") {
                Text(
                    coverageSummary(report, say),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (report.total > 0) {
                item(key = "steps") {
                    MMCard(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Step.values().forEach { step -> StepRow(report, step, say) }
                        }
                    }
                }
            }
            if (state.offers.isNotEmpty() || state.rules.isNotEmpty()) {
                item(key = "type-rules-title") {
                    Text(stringResource(R.string.coverage_your_shop_type_rules), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.coverage_rules_about),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(state.offers, key = { "offer-" + it.type.name }) { row ->
                    MMCard(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(typeRuleOffer(row, say), style = MaterialTheme.typography.bodyMedium)
                            MMButtonRow {
                                Button(onClick = { viewModel.acceptOffer(row) }) { Text(stringResource(R.string.coverage_always)) }
                                TextButton(onClick = { viewModel.dismissOffer(row) }) { Text(stringResource(R.string.coverage_not_now)) }
                            }
                        }
                    }
                }
                items(state.rules, key = { "rule-" + it.type.name }) { row ->
                    MMCard(Modifier.fillMaxWidth()) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(typeRuleLine(row, say), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = { viewModel.removeRule(row) }) { Text(stringResource(R.string.categories_and_people_remove)) }
                        }
                    }
                }
            }
            if (report.unrecognised.isNotEmpty()) {
                item(key = "unrecognised-title") {
                    Text(stringResource(R.string.coverage_shops_nobody_recognised), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.coverage_unknown_about),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(report.unrecognised, key = { "shop-" + it.merchant.lowercase() }) { shop ->
                    MMCard(Modifier.fillMaxWidth()) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                CategoryCoverage.shopTitle(shop),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            // One total only when every payment is in one currency.
                            shop.totals.entries.singleOrNull()?.let { (code, total) ->
                                MoneyText(
                                    amount = total.toDouble(),
                                    currencyCode = code.ifBlank { state.defaultCurrency },
                                    kind = TransactionKind.SPEND,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepRow(report: CategoryCoverage.Report, step: Step, say: Say) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(coverageStep(report, step, say), style = MaterialTheme.typography.bodyMedium)
        MMProgressBar(fraction = report.percent(step) / 100f, tone = null)
    }
}

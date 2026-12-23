package com.xemmy.mmbank.ui.screens.advice

import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.adviceWording
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.domain.advice.Advice
import com.xemmy.mmbank.domain.advice.AdviceAction
import com.xemmy.mmbank.domain.advice.AdviceFacts
import com.xemmy.mmbank.domain.advice.AdviceWording
import com.xemmy.mmbank.domain.advice.Confidence
import com.xemmy.mmbank.domain.advice.DataConfidence
import com.xemmy.mmbank.domain.advice.HealthCheck
import com.xemmy.mmbank.domain.advice.HealthLevel
import com.xemmy.mmbank.domain.advice.IndicatorId
import com.xemmy.mmbank.domain.advice.Pillar
import com.xemmy.mmbank.domain.advice.RenderedAdvice
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.Banner
import com.xemmy.mmbank.ui.designsystem.EmptyState
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.MMTextAction
import com.xemmy.mmbank.ui.designsystem.MMTone
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.navigation.Routes
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme

/** The wording for the current currency, masking amounts while balances are hidden. */
@Composable
internal fun rememberAdviceWording(currency: String, hidden: Boolean): AdviceWording =
    LocalContext.current.let { context ->
        remember(currency, hidden, LocalConfiguration.current) {
            context.adviceWording { amount -> moneyLabel(amount, currency, hidden) }
        }
    }

/** The Money coach: how reliable the numbers are, a four-pillar health check, and ranked cards with one action each. */
@Composable
fun AdviceScreen(
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    viewModel: AdviceViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hidden by viewModel.hideBalances.collectAsStateWithLifecycle()
    val wording = rememberAdviceWording(state.currency, hidden)

    fun act(advice: Advice) {
        val goal = (advice.facts as? AdviceFacts.EmergencyFund)?.takeIf { advice.action == AdviceAction.CREATE_EMERGENCY_GOAL }
        if (goal != null) {
            viewModel.createEmergencyGoal(goal.goalAmount) { onOpen(Routes.GOALS) }
        } else {
            AdviceRoutes.routeFor(advice.action)?.let(onOpen)
        }
    }

    MMScaffold(title = stringResource(R.string.insights_money_coach), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(MMSpacing.gutter),
            verticalArrangement = Arrangement.spacedBy(MMSpacing.cardGap),
        ) {
            if (!state.loaded) {
                item(key = "loading") {
                    Text(stringResource(R.string.advice_working_it_out), style = MaterialTheme.typography.bodyMedium, color = MMTheme.colors.textSecondary)
                }
            } else {
                state.confidence?.let { confidence ->
                    if (confidence.level != Confidence.HIGH || confidence.fixes.isNotEmpty()) {
                        item(key = "confidence") {
                            ConfidenceCard(confidence, state.baselines?.monthsOfHistory ?: 0, wording) { action ->
                                AdviceRoutes.routeFor(action)?.let(onOpen)
                            }
                        }
                    }
                }
                state.health?.let { health -> item(key = "health") { HealthCard(health) } }
                item(key = "data_health") {
                    MMTextAction(
                        stringResource(R.string.advice_check_your_data_health),
                        onClick = { AdviceRoutes.routeFor(AdviceAction.DATA_HEALTH)?.let(onOpen) },
                    )
                }
                if (state.advice.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(
                            title = stringResource(R.string.coach_nothing_title),
                            body = stringResource(R.string.coach_nothing_body),
                        )
                    }
                } else {
                    items(state.advice, key = { it.key }) { advice ->
                        AdviceCard(
                            advice = advice,
                            text = wording.render(advice),
                            onAct = { act(advice) },
                            onSnooze = { viewModel.snooze(advice.key) },
                            onDismiss = { viewModel.dismiss(advice.key) },
                        )
                    }
                }
                item(key = "profile") {
                    if (state.profile.isEmpty) {
                        Banner(
                            tone = MMTone.INFO,
                            title = stringResource(R.string.advice_act_profile),
                            body = stringResource(R.string.coach_profile_body),
                            actions = {
                                TextButton(onClick = { AdviceRoutes.routeFor(AdviceAction.MONEY_PROFILE)?.let(onOpen) }) {
                                    Text(stringResource(R.string.advice_open_money_profile))
                                }
                            },
                        )
                    } else {
                        MMTextAction(
                            stringResource(R.string.advice_edit_your_money_profile),
                            onClick = { AdviceRoutes.routeFor(AdviceAction.MONEY_PROFILE)?.let(onOpen) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdviceCard(
    advice: Advice,
    text: RenderedAdvice,
    onAct: () -> Unit,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit,
) {
    var showHow by rememberSaveable(advice.key) { mutableStateOf(false) }
    val colors = MMTheme.colors
    MMCard(tone = if (advice.tier <= 1) MMTone.WARNING else null) {
        Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
            Text(text.title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Text(text.why, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
            if (showHow) {
                Text(text.how, style = MaterialTheme.typography.bodySmall, color = colors.textTertiary)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MMSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                if (text.actionLabel.isNotEmpty()) {
                    Button(
                        onClick = onAct,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                    ) { Text(text.actionLabel) }
                }
                TextButton(onClick = onSnooze) { Text(stringResource(R.string.coverage_not_now)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.advice_not_for_me)) }
            }
            MMTextAction(
                stringResource(if (showHow) R.string.coach_how_hide else R.string.coach_how_show),
                onClick = { showHow = !showHow },
            )
        }
    }
}

@Composable
private fun ConfidenceCard(
    confidence: DataConfidence.Result,
    monthsOfHistory: Int,
    wording: AdviceWording,
    onFix: (AdviceAction) -> Unit,
) {
    val colors = MMTheme.colors
    val (title, tone) = when (confidence.level) {
        Confidence.HIGH -> stringResource(R.string.coach_data_high) to MMTone.INFO
        Confidence.MEDIUM -> stringResource(R.string.coach_data_medium) to MMTone.WARNING
        Confidence.LOW -> stringResource(R.string.coach_data_low) to MMTone.DANGER
    }
    MMCard(tone = tone) {
        Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Text(
                pluralStringResource(R.plurals.coach_based_on, monthsOfHistory, monthsOfHistory.toString()),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
            confidence.fixes.take(4).forEach { fix ->
                val line = wording.render(
                    Advice("fix", 0, null, fix.action, AdviceFacts.FixData(fix.kind, fix.count)),
                )
                Column {
                    Text(line.title, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                    Text(line.why, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    if (line.actionLabel.isNotEmpty()) {
                        MMTextAction(line.actionLabel, onClick = { onFix(fix.action) })
                    }
                }
            }
            MMTextAction(stringResource(R.string.advice_see_all_data_checks), onClick = { onFix(AdviceAction.DATA_HEALTH) })
        }
    }
}

@Composable
private fun HealthCard(health: HealthCheck) {
    val say = rememberSay()
    val colors = MMTheme.colors
    MMCard {
        Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
            Text(stringResource(R.string.advice_your_financial_health), style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Text(
                if (health.knownCount == 0) {
                    stringResource(R.string.health_no_data_yet)
                } else {
                    stringResource(R.string.health_checks_healthy, health.healthyCount.toString(), health.knownCount.toString())
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
            health.byPillar().forEach { (pillar, indicators) ->
                Text(pillarLabel(pillar, say), style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                indicators.forEach { indicator ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            indicatorLabel(indicator.id, say),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            levelLabel(indicator.level, say),
                            style = MaterialTheme.typography.labelLarge,
                            color = levelColor(indicator.level),
                        )
                    }
                }
            }
            Text(
                stringResource(R.string.health_about),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textTertiary,
            )
        }
    }
}

/** A pillar's name on screen; the enum's own English label stays for tests and logs. */
internal fun pillarLabel(pillar: Pillar, say: Say): String = say("health_pillar_" + pillar.name.lowercase(), pillar.label)

internal fun indicatorLabel(id: IndicatorId, say: Say): String = say("health_" + id.name.lowercase(), id.label)

internal fun levelLabel(level: HealthLevel, say: Say = Say.English): String = when (level) {
    HealthLevel.HEALTHY -> say("health_level_healthy", "Healthy")
    HealthLevel.COPING -> say("health_level_coping", "Coping")
    HealthLevel.VULNERABLE -> say("health_level_vulnerable", "Needs attention")
    HealthLevel.UNKNOWN -> say("health_level_unknown", "Not enough data")
}

@Composable
private fun levelColor(level: HealthLevel): Color {
    val colors = MMTheme.colors
    return when (level) {
        HealthLevel.HEALTHY -> colors.moneyIn
        HealthLevel.COPING -> colors.warning
        HealthLevel.VULNERABLE -> colors.danger
        HealthLevel.UNKNOWN -> colors.textTertiary
    }
}

/**
 * The compact version for Home ([maxCards] = 1) and Insights (3): the top cards, each a headline, and a way
 * into the full screen. Callers collect [AdviceViewModel.uiState] and only place it when there is advice.
 */
@Composable
fun AdviceSummaryCard(
    state: AdviceUiState,
    hidden: Boolean,
    maxCards: Int,
    heading: String,
    onOpenAdvice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val wording = rememberAdviceWording(state.currency, hidden)
    val top = state.advice.take(maxCards)
    if (!state.loaded || top.isEmpty()) return
    val colors = MMTheme.colors
    MMCard(modifier = modifier.fillMaxWidth(), onClick = onOpenAdvice) {
        Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
            Text(heading, style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
            top.forEach { advice ->
                val text = wording.render(advice)
                Column {
                    Text(text.title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                    if (maxCards == 1) {
                        Text(text.why, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    }
                }
            }
            Text(stringResource(R.string.advice_see_all_advice), style = MaterialTheme.typography.labelLarge, color = colors.accent)
        }
    }
}

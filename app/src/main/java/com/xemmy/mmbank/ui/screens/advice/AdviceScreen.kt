package com.xemmy.mmbank.ui.screens.advice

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
import com.xemmy.mmbank.domain.advice.LearningAccuracy
import com.xemmy.mmbank.domain.advice.HealthCheck
import com.xemmy.mmbank.domain.advice.HealthLevel
import com.xemmy.mmbank.domain.advice.RenderedAdvice
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.Banner
import com.xemmy.mmbank.ui.designsystem.EmptyState
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.MMTone
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.navigation.Routes
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme

/** The wording for the current currency, masking amounts while balances are hidden. */
@Composable
internal fun rememberAdviceWording(currency: String, hidden: Boolean): AdviceWording =
    remember(currency, hidden) { AdviceWording { amount -> moneyLabel(amount, currency, hidden) } }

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

    MMScaffold(title = "Money coach", onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(MMSpacing.gutter),
            verticalArrangement = Arrangement.spacedBy(MMSpacing.cardGap),
        ) {
            if (!state.loaded) {
                item(key = "loading") {
                    Text("Working it out…", style = MaterialTheme.typography.bodyMedium, color = MMTheme.colors.textSecondary)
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
                state.learning?.let { learning -> item(key = "learning") { LearningCard(learning) } }
                if (state.advice.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(
                            title = "Nothing to act on right now",
                            body = "MMbank looked at your cash, bills, cards and spending and found nothing that needs a step. It checks again whenever your money changes.",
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
                            title = "Tell us about you",
                            body = "A few optional answers (is your visa tied to your job, do you support family, does your income vary) make the emergency-fund target fit you. They stay on this phone.",
                            actions = {
                                TextButton(onClick = { AdviceRoutes.routeFor(AdviceAction.MONEY_PROFILE)?.let(onOpen) }) {
                                    Text("Open Money profile")
                                }
                            },
                        )
                    } else {
                        TextButton(onClick = { AdviceRoutes.routeFor(AdviceAction.MONEY_PROFILE)?.let(onOpen) }) {
                            Text("Edit your Money profile")
                        }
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
                TextButton(onClick = onSnooze) { Text("Not now") }
                TextButton(onClick = onDismiss) { Text("Not for me") }
            }
            TextButton(onClick = { showHow = !showHow }) {
                Text(if (showHow) "Hide how we worked this out" else "How we worked this out")
            }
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
        Confidence.HIGH -> "Your data looks solid" to MMTone.INFO
        Confidence.MEDIUM -> "Advice is fairly reliable" to MMTone.WARNING
        Confidence.LOW -> "Advice is limited for now" to MMTone.DANGER
    }
    val months = if (monthsOfHistory == 1) "1 month" else "$monthsOfHistory months"
    MMCard(tone = tone) {
        Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Text(
                "Based on $months of your transactions. Fixing these makes it sharper:",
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
                        TextButton(onClick = { onFix(fix.action) }) { Text(line.actionLabel) }
                    }
                }
            }
        }
    }
}

@Composable
private fun LearningCard(learning: LearningAccuracy) {
    val colors = MMTheme.colors
    val pct = Math.round(learning.filedShare * 100.0)
    MMCard {
        Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
            Text("How well MMbank files your spending", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Text(
                "Of ${learning.total} spending rows in the last 90 days, $pct% have a category: " +
                    "MMbank filed ${learning.byApp} on its own (${learning.learned} from what it learned from you), " +
                    "you chose ${learning.byUser}" +
                    (if (learning.byPlan > 0) ", Pay Later plans filed ${learning.byPlan}" else "") +
                    ", and ${learning.unfiled} are still unfiled.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun HealthCard(health: HealthCheck) {
    val colors = MMTheme.colors
    MMCard {
        Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
            Text("Your financial health", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Text(
                if (health.knownCount == 0) "Not enough data yet" else "${health.healthyCount} of ${health.knownCount} checks healthy",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
            health.byPillar().forEach { (pillar, indicators) ->
                Text(pillar.label, style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                indicators.forEach { indicator ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            indicator.id.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            levelLabel(indicator.level),
                            style = MaterialTheme.typography.labelLarge,
                            color = levelColor(indicator.level),
                        )
                    }
                }
            }
            Text(
                "Our own checks, grouped like the four pillars of the Financial Health Network's framework.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textTertiary,
            )
        }
    }
}

internal fun levelLabel(level: HealthLevel): String = when (level) {
    HealthLevel.HEALTHY -> "Healthy"
    HealthLevel.COPING -> "Coping"
    HealthLevel.VULNERABLE -> "Needs attention"
    HealthLevel.UNKNOWN -> "Not enough data"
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
            Text("See all advice", style = MaterialTheme.typography.labelLarge, color = colors.accent)
        }
    }
}

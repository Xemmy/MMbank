package com.xemmy.mmbank.ui.screens.goals

import androidx.compose.foundation.layout.PaddingValues
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.util.AmountInput
import com.xemmy.mmbank.ui.designsystem.parseMoneyInput
import androidx.compose.ui.res.stringResource
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.intelligence.GoalForecaster
import com.xemmy.mmbank.domain.model.SavingsGoal
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.screens.dashboard.computeDashboardStats
import com.xemmy.mmbank.ui.util.CurrencyMath
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.designsystem.MMProgressBar
import com.xemmy.mmbank.ui.designsystem.MoneyText
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.motion.LocalCelebration
import com.xemmy.mmbank.ui.motion.motionItem
import com.xemmy.mmbank.ui.motion.rememberListReveal
import com.xemmy.mmbank.ui.motion.revealIn
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.xemmy.mmbank.ui.designsystem.MMScaffold

data class GoalsUiState(
    val goals: List<SavingsGoal> = emptyList(),
    val currency: String = "USD",
    /** This month's net surplus (income - expenses) so far, floored at zero -- feeds "Auto-Allocate Surplus". */
    val monthSurplus: Double = 0.0,
    /** Months-to-target projection per goal id, paced by the ledger's recent average monthly net savings. */
    val forecastByGoalId: Map<Long, GoalForecaster.Forecast> = emptyMap(),
)

class GoalsViewModel(private val container: AppContainer) : ViewModel() {

    val uiState: StateFlow<GoalsUiState> = combine(
        container.savingsGoalRepository.observeActive(),
        container.transactionRepository.observeTransactions(),
        container.ratesRepository.observeRates(),
    ) { goals, transactions, rates ->
        val base = container.preferences.defaultCurrency
        val ratesFromBase = rates
            .filter { it.baseCode.equals(base, ignoreCase = true) }
            .associate { it.quoteCode.uppercase() to it.rate.toDouble() }
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val monthStartMillis = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val nextMonthStartMillis = today.withDayOfMonth(1).plusMonths(1).atStartOfDay(zone).toInstant().toEpochMilli()

        fun inBase(tx: Transaction): Double? =
            CurrencyMath.toBase(tx.amount.toDouble(), tx.currencyCode, base, ratesFromBase)

        val monthTx = transactions.filter {
            it.timestampMillis >= monthStartMillis && it.timestampMillis < nextMonthStartMillis
        }
        val income = LedgerMath.income(monthTx, value = ::inBase)
        val expenses = LedgerMath.netSpend(monthTx, value = ::inBase)

        // categories is unused by avgMonthlyNet (a pure income/spend-by-month
        // figure) -- this call never needs real category data, so an empty
        // list avoids wiring an unused categoryRepository flow into this
        // ViewModel just to satisfy the parameter.
        val avgMonthlyNet = computeDashboardStats(transactions, rates, base, categories = emptyList()).avgMonthlyNet
        val nowMillis = System.currentTimeMillis()
        val forecastByGoalId = goals.associate { goal ->
            goal.id to GoalForecaster.forecast(goal, BigDecimal.valueOf(avgMonthlyNet), nowMillis)
        }

        GoalsUiState(
            goals = goals,
            currency = base,
            monthSurplus = (income - expenses).coerceAtLeast(0.0),
            forecastByGoalId = forecastByGoalId,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GoalsUiState())

    fun addGoal(title: String, targetAmount: BigDecimal, icon: String, targetDateMillis: Long?) {
        val clean = title.trim()
        if (clean.isEmpty() || targetAmount.signum() <= 0) return
        viewModelScope.launch {
            runCatching {
                container.savingsGoalRepository.save(
                    SavingsGoal(
                        title = clean,
                        targetAmount = targetAmount,
                        icon = icon.ifBlank { "🎯" },
                        targetDateMillis = targetDateMillis,
                    )
                )
            }.onFailure { container.recordError("GoalsViewModel.addGoal", it) }
        }
    }

    private val _goalReached = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** One event (the goal's title) each time an allocation takes a goal across its target. */
    val goalReached: SharedFlow<String> = _goalReached.asSharedFlow()

    /** Adds [amount] to [goalId]'s progress -- "Auto-Allocate Surplus". */
    fun allocateSurplus(goalId: Long, amount: BigDecimal) {
        if (amount.signum() <= 0) return
        val before = uiState.value.goals.firstOrNull { it.id == goalId }
        viewModelScope.launch {
            runCatching { container.savingsGoalRepository.allocate(goalId, amount) }
                .onSuccess {
                    if (before != null && reachesTarget(before.currentAmount, amount, before.targetAmount)) {
                        _goalReached.tryEmit(before.title)
                    }
                }
                .onFailure { container.recordError("GoalsViewModel.allocateSurplus", it) }
        }
    }

    fun archive(goalId: Long) {
        viewModelScope.launch {
            runCatching { container.savingsGoalRepository.archive(goalId) }
                .onFailure { container.recordError("GoalsViewModel.archive", it) }
        }
    }
}

/**
 * Savings Goals & Debt Payoff Tracker: named targets (Emergency Fund,
 * Vacation, Debt Payoff, …) with a progress bar each, plus "Auto-Allocate
 * Surplus" to sweep this month's net surplus into a chosen goal.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun GoalsScreen(
    onBack: () -> Unit,
    viewModel: GoalsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var addOpen by remember { mutableStateOf(false) }
    var allocateOpen by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val haptic = LocalHapticFeedback.current
    val celebration = LocalCelebration.current
    // A goal crossing its target: confetti (Motion Full), a confirm tick and a message TalkBack reads.
    LaunchedEffect(viewModel) {
        viewModel.goalReached.collect { title ->
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            celebration.celebrate()
            snackbar.showSnackbar("\uD83C\uDF89 $title reached!")
        }
    }
    val reveal = rememberListReveal()

    MMScaffold(
        title = "Savings goals",
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            FloatingActionButton(onClick = { addOpen = true }) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.cd_add_goal))
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.monthSurplus > 0.0 && state.goals.isNotEmpty()) {
                MMCard(Modifier.fillMaxWidth().padding(16.dp), contentPadding = PaddingValues(0.dp)) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Savings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.goals_surplus_this_month), style = MaterialTheme.typography.titleSmall)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                MoneyText(
                                    amount = state.monthSurplus,
                                    currencyCode = state.currency,
                                    kind = TransactionKind.TRANSFER,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MMTheme.colors.textSecondary,
                                )
                                Text(
                                    " available to allocate",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MMTheme.colors.textSecondary,
                                )
                            }
                        }
                        TextButton(onClick = { allocateOpen = true }) { Text(stringResource(R.string.goals_allocate)) }
                    }
                }
            }

            if (state.goals.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "No savings goals yet. Tap + to add an Emergency Fund, Vacation, " +
                            "Debt Payoff or any other target.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = MMSpacing.fabClearance),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(state.goals, key = { it.id }) { goal ->
                        Column(motionItem().revealIn(reveal, goal.id)) {
                            GoalRow(
                                goal,
                                state.currency,
                                forecast = state.forecastByGoalId[goal.id],
                                onArchive = { viewModel.archive(goal.id) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (addOpen) {
        AddGoalDialog(
            currency = state.currency,
            onDismiss = { addOpen = false },
            onAdd = { title, target, icon ->
                viewModel.addGoal(title, target, icon, null)
                addOpen = false
            },
        )
    }

    if (allocateOpen) {
        AllocateSurplusDialog(
            goals = state.goals,
            surplus = state.monthSurplus,
            currency = state.currency,
            onDismiss = { allocateOpen = false },
            onAllocate = { goalId, amount ->
                viewModel.allocateSurplus(goalId, amount)
                allocateOpen = false
            },
        )
    }
}

@Composable
private fun GoalRow(goal: SavingsGoal, currency: String, forecast: GoalForecaster.Forecast?, onArchive: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.goals_archive_goal)) },
            text = { Text(stringResource(R.string.goals_this_hides_the_goal_from)) },
            confirmButton = { TextButton(onClick = { confirming = false; onArchive() }) { Text(stringResource(R.string.goals_archive)) } },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
        )
    }
    MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(goal.icon, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(goal.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    goal.targetDateMillis?.let { millis ->
                        Text(
                            "By " + Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
                                .format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = { confirming = true }) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_archive_goal, goal.title))
                }
            }
            Spacer(Modifier.height(8.dp))
            MMProgressBar(
                fraction = goal.progressFraction.toFloat(),
                tone = null,
                modifier = Modifier.height(8.dp),
            )
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    MoneyText(
                        amount = goal.currentAmount.toDouble(),
                        currencyCode = currency,
                        kind = TransactionKind.TRANSFER,
                        style = MaterialTheme.typography.bodySmall,
                        color = MMTheme.colors.textPrimary,
                    )
                    Text(" of ", style = MaterialTheme.typography.bodySmall)
                    MoneyText(
                        amount = goal.targetAmount.toDouble(),
                        currencyCode = currency,
                        kind = TransactionKind.TRANSFER,
                        style = MaterialTheme.typography.bodySmall,
                        color = MMTheme.colors.textPrimary,
                    )
                }
                Text(
                    "${(goal.progressFraction * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            forecastText(forecast)?.let { text ->
                Spacer(Modifier.height(4.dp))
                Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Human summary of a [GoalForecaster.Forecast], or null when there's nothing worth showing yet. */
private fun forecastText(forecast: GoalForecaster.Forecast?): String? {
    val months = forecast?.monthsToTarget ?: return null
    return when {
        months <= 0 -> "Target reached"
        months == 1 -> "~1 month to go at your current savings pace"
        else -> "~$months months to go at your current savings pace"
    }
}

@Composable
private fun AddGoalDialog(
    currency: String,
    onDismiss: () -> Unit,
    onAdd: (title: String, target: BigDecimal, icon: String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf("🎯") }
    val targetAmount = parseMoneyInput(target)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.goals_new_savings_goal)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = icon,
                    onValueChange = { icon = it.take(2) },
                    label = { Text(stringResource(R.string.goals_icon_emoji)) },
                    singleLine = true,
                    modifier = Modifier.width(120.dp),
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.goals_title)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it },
                    label = { Text(stringResource(R.string.goals_screen_target_amount, currency)) },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() && targetAmount != null && targetAmount.signum() > 0,
                onClick = { onAdd(title, targetAmount ?: BigDecimal.ZERO, icon) },
            ) { Text(stringResource(R.string.categories_and_people_add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

@Composable
private fun AllocateSurplusDialog(
    goals: List<SavingsGoal>,
    surplus: Double,
    currency: String,
    onDismiss: () -> Unit,
    onAllocate: (goalId: Long, amount: BigDecimal) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(goals.firstOrNull()) }
    var amount by remember { mutableStateOf(AmountInput.fieldText(surplus)) }
    val amountValue = parseMoneyInput(amount)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.goals_auto_allocate_surplus)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "This month's remaining surplus: ",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    MoneyText(
                        amount = surplus,
                        currencyCode = currency,
                        kind = TransactionKind.TRANSFER,
                        style = MaterialTheme.typography.bodySmall,
                        color = MMTheme.colors.textPrimary,
                    )
                }
                Box {
                    MMCard(Modifier.fillMaxWidth(), onClick = { expanded = true }, contentPadding = PaddingValues(0.dp)) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                selected?.let { "${it.icon} ${it.title}" } ?: "Select a goal",
                                modifier = Modifier.weight(1f),
                            )
                            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                        }
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        goals.forEach { goal ->
                            DropdownMenuItem(
                                text = { Text("${goal.icon} ${goal.title}") },
                                onClick = { selected = goal; expanded = false },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text(stringResource(R.string.goals_screen_amount, currency)) },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected != null && amountValue != null && amountValue.signum() > 0,
                onClick = { selected?.let { onAllocate(it.id, amountValue ?: BigDecimal.ZERO) } },
            ) { Text(stringResource(R.string.goals_allocate)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

package com.xemmy.mmbank.ui.screens.goals

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.text.input.ImeAction
import com.xemmy.mmbank.ui.designsystem.MMAlertDialog
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMDialog
import com.xemmy.mmbank.ui.designsystem.MMKeyboard
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.AmountInput
import com.xemmy.mmbank.ui.designsystem.parseMoneyInput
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
import androidx.compose.material.icons.filled.Savings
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
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.screens.dashboard.computeDashboardStats
import com.xemmy.mmbank.ui.util.CurrencyMath
import com.xemmy.mmbank.ui.designsystem.MMProgressBar
import com.xemmy.mmbank.ui.designsystem.MoneySentenceText
import com.xemmy.mmbank.ui.designsystem.money
import com.xemmy.mmbank.ui.designsystem.moneySlot
import com.xemmy.mmbank.ui.designsystem.withMoney
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.motion.LocalCelebration
import com.xemmy.mmbank.ui.motion.motionItem
import com.xemmy.mmbank.ui.motion.rememberListReveal
import com.xemmy.mmbank.ui.motion.revealIn
import androidx.compose.material3.SnackbarHost
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.runtime.rememberUpdatedState
import com.xemmy.mmbank.ui.designsystem.EmptyState
import com.xemmy.mmbank.ui.designsystem.LoadingState
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.designsystem.MoneyField
import com.xemmy.mmbank.ui.screens.paylater.DatePickField
import com.xemmy.mmbank.ui.util.UndoEvent
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.rememberCurrentDate
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.rememberTopPinnedListState
import com.xemmy.mmbank.ui.util.rememberUndoSnackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn

data class GoalsUiState(
    val goals: List<SavingsGoal> = emptyList(),
    val currency: String = "USD",
    /** This month's net surplus (income - expenses) so far, floored at zero -- feeds "Auto-Allocate Surplus". */
    val monthSurplus: Double = 0.0,
    /** Months-to-target projection per goal id, paced by the ledger's recent average monthly net savings. */
    val forecastByGoalId: Map<Long, GoalForecaster.Forecast> = emptyMap(),
    /** False until the goals were read once, so an empty list is not mistaken for "no goals". */
    val loaded: Boolean = false,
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
            loaded = true,
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GoalsUiState())

    /** Saves the goal form: a new goal, or the changes to [existing] (what is saved so far stays). */
    fun saveGoal(existing: SavingsGoal?, title: String, targetAmount: BigDecimal, icon: String, targetDate: LocalDate?) {
        val clean = title.trim()
        if (clean.isEmpty() || targetAmount.signum() <= 0) return
        viewModelScope.launch {
            runCatching {
                // The row as it is now: money may have been added since the form was opened.
                val current = existing?.let { e -> uiState.value.goals.firstOrNull { it.id == e.id } ?: e }
                val millis = targetDate?.atStartOfDay(ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
                container.savingsGoalRepository.save(
                    (current ?: SavingsGoal(title = clean, targetAmount = targetAmount)).copy(
                        title = clean,
                        targetAmount = targetAmount,
                        icon = icon.ifBlank { DEFAULT_ICON },
                        targetDateMillis = millis,
                    ),
                )
            }.onFailure { container.recordError("GoalsViewModel.saveGoal", it) }
        }
    }

    private val _goalReached = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** One event (the goal's title) each time an allocation takes a goal across its target. */
    val goalReached: SharedFlow<String> = _goalReached.asSharedFlow()

    /** Adds [amount] to [goalId]'s progress; a negative amount takes money out, never below zero. */
    fun moveMoney(goalId: Long, amount: BigDecimal) {
        val before = uiState.value.goals.firstOrNull { it.id == goalId }
        if (amount.signum() == 0 || (before != null && before.currentAmount + amount < BigDecimal.ZERO)) return
        viewModelScope.launch {
            runCatching { container.savingsGoalRepository.allocate(goalId, amount) }
                .onSuccess {
                    if (before != null && reachesTarget(before.currentAmount, amount, before.targetAmount)) {
                        _goalReached.tryEmit(before.title)
                    }
                }
                .onFailure { container.recordError("GoalsViewModel.moveMoney", it) }
        }
    }

    private val _events = MutableSharedFlow<UndoEvent>(extraBufferCapacity = 4)

    /** "Car is archived", with Undo. */
    val events: SharedFlow<UndoEvent> = _events

    private fun unarchive(goal: SavingsGoal) {
        viewModelScope.launch {
            runCatching { container.savingsGoalRepository.save(goal.copy(archived = false)) }
                .onFailure { container.recordError("GoalsViewModel.unarchive", it) }
        }
    }

    fun archive(goal: SavingsGoal) {
        viewModelScope.launch {
            runCatching { container.savingsGoalRepository.archive(goal.id) }
                .onSuccess {
                    _events.tryEmit(UndoEvent(container.say("goals_archived", "%1\$s is archived", goal.title)) { unarchive(goal) })
                }
                .onFailure { container.recordError("GoalsViewModel.archive", it) }
        }
    }
}

private const val DEFAULT_ICON = "\uD83C\uDFAF"

/** One-tap icons for the goal form; a goal's own older icon is offered too. */
private val GOAL_ICONS = listOf(
    DEFAULT_ICON, "\uD83D\uDEDF", "\uD83C\uDFE0", "\uD83D\uDE97", "\u2708\uFE0F", "\uD83C\uDF93", "\uD83D\uDC8D", "\uD83D\uDC76", "\uD83D\uDCBB", "\uD83C\uDF81",
)

/**
 * Savings goals: a target each, how far along it is, what it takes to be ready in time, and money in or
 * out by hand. "Surplus this month" is what came in minus what went out so far.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun GoalsScreen(
    onBack: () -> Unit,
    viewModel: GoalsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var addOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SavingsGoal?>(null) }
    var moneyFor by remember { mutableStateOf<SavingsGoal?>(null) }
    var allocateOpen by remember { mutableStateOf(false) }
    val snackbar = rememberUndoSnackbar(viewModel.events)
    val haptic = LocalHapticFeedback.current
    val celebration = LocalCelebration.current
    val say by rememberUpdatedState(rememberSay())
    // A goal crossing its target: confetti (Motion Full), a confirm tick and a message TalkBack reads.
    LaunchedEffect(viewModel) {
        viewModel.goalReached.collect { title ->
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            celebration.celebrate()
            snackbar.showSnackbar("\uD83C\uDF89 " + say("goals_reached", "%1\$s reached!", title))
        }
    }
    val reveal = rememberListReveal()

    MMScaffold(
        title = stringResource(R.string.plan_entry_goals),
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            FloatingActionButton(onClick = { addOpen = true }) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.cd_add_goal))
            }
        },
    ) { padding ->
        when {
            !state.loaded -> LoadingState(Modifier.padding(padding))
            state.goals.isEmpty() -> EmptyState(
                title = stringResource(R.string.goals_empty_title),
                body = stringResource(R.string.goals_empty_body),
                icon = Icons.Filled.Savings,
                modifier = Modifier.padding(padding),
                actionLabel = stringResource(R.string.cd_add_goal),
                onAction = { addOpen = true },
            )
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                state = rememberTopPinnedListState(state.monthSurplus > 0.0, state.goals.map { it.id }),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = MMSpacing.fabClearance),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.monthSurplus > 0.0) {
                    item(key = "surplus") { SurplusCard(state.monthSurplus, state.currency, onAllocate = { allocateOpen = true }) }
                }
                items(state.goals, key = { it.id }) { goal ->
                    Column(motionItem().revealIn(reveal, goal.id)) {
                        GoalRow(
                            goal,
                            state.currency,
                            forecast = state.forecastByGoalId[goal.id],
                            onMoney = { moneyFor = goal },
                            onEdit = { editing = goal },
                            onArchive = { viewModel.archive(goal) },
                        )
                    }
                }
            }
        }
    }

    if (addOpen || editing != null) {
        val goal = editing
        GoalDialog(
            existing = goal,
            currency = state.currency,
            onDismiss = { addOpen = false; editing = null },
            onSave = { title, target, icon, date ->
                viewModel.saveGoal(goal, title, target, icon, date)
                addOpen = false
                editing = null
            },
        )
    }

    moneyFor?.let { shown ->
        // Follow the row while the dialog is open, so "take out" is checked against what is really there.
        val goal = state.goals.firstOrNull { it.id == shown.id } ?: shown
        GoalMoneyDialog(
            goal = goal,
            currency = state.currency,
            onDismiss = { moneyFor = null },
            onMove = { amount ->
                viewModel.moveMoney(goal.id, amount)
                moneyFor = null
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
                viewModel.moveMoney(goalId, amount)
                allocateOpen = false
            },
        )
    }
}

@Composable
private fun SurplusCard(surplus: Double, currency: String, onAllocate: () -> Unit) {
    MMCard(contentPadding = PaddingValues(0.dp)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Filled.Savings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.goals_surplus_this_month), style = MaterialTheme.typography.titleSmall)
                MoneySentenceText(
                    withMoney(stringResource(R.string.goals_available, moneySlot(0)), money(surplus, currency)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
                Spacer(Modifier.height(8.dp))
                MMOutlinedButton(onClick = onAllocate) { Text(stringResource(R.string.goals_allocate)) }
            }
        }
    }
}

@Composable
private fun GoalRow(
    goal: SavingsGoal,
    currency: String,
    forecast: GoalForecaster.Forecast?,
    onMoney: () -> Unit,
    onEdit: () -> Unit,
    onArchive: () -> Unit,
) {
    var confirming by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    if (confirming) {
        MMDialog(
            title = stringResource(R.string.goals_archive_goal),
            text = stringResource(R.string.goals_this_hides_the_goal_from),
            confirmLabel = stringResource(R.string.goals_archive),
            onConfirm = { confirming = false; onArchive() },
            onDismiss = { confirming = false },
        )
    }
    MMCard(contentPadding = PaddingValues(0.dp)) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(goal.icon, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.width(10.dp))
                Text(goal.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(
                    "${(goal.progressFraction * 100).toInt()}%",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.cd_more_for, goal.title))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.goals_edit)) }, onClick = { menu = false; onEdit() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.goals_archive)) }, onClick = { menu = false; confirming = true })
                    }
                }
            }
            MMProgressBar(fraction = goal.progressFraction.toFloat(), tone = null, modifier = Modifier.height(8.dp))
            Spacer(Modifier.height(8.dp))
            MoneySentenceText(
                withMoney(
                    stringResource(R.string.goals_saved_of, moneySlot(0), moneySlot(1)),
                    money(goal.currentAmount.toDouble(), currency),
                    money(goal.targetAmount.toDouble(), currency),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            GoalPace(goal, forecast, currency)
            MMOutlinedButton(onClick = onMoney, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.goals_add_money)) }
        }
    }
}

/**
 * What it takes to get there. With a target date: the amount a month that meets it. Without one: how long it
 * takes at the pace of the last months, and only if all of it went to this goal, which the line says.
 */
@Composable
private fun GoalPace(goal: SavingsGoal, forecast: GoalForecaster.Forecast?, currency: String) {
    val today = rememberCurrentDate()
    val now = remember(today) { System.currentTimeMillis() }
    val style = MaterialTheme.typography.bodySmall
    val color = MMTheme.colors.textSecondary
    val needed = GoalForecaster.neededPerMonth(goal, now)
    val byMonth = goal.targetDateMillis?.let {
        rememberDateText().monthShort(YearMonth.from(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())))
    }
    val months = forecast?.monthsToTarget
    when {
        goal.currentAmount >= goal.targetAmount -> Text(stringResource(R.string.goals_target_reached), style = style, color = MMTheme.colors.moneyIn)
        needed != null && byMonth != null -> MoneySentenceText(
            withMoney(stringResource(R.string.goals_needed, moneySlot(0), byMonth), money(needed.perMonth.toDouble(), currency)),
            style = style,
            color = color,
        )
        GoalForecaster.isLate(goal, now) && byMonth != null ->
            Text(stringResource(R.string.goals_late, byMonth), style = style, color = MMTheme.colors.danger)
        months != null && months > 0 ->
            Text(pluralStringResource(R.plurals.goals_pace, months, months.toString()), style = style, color = color)
    }
}

/** The goal form, for a new goal or [existing]. */
@Composable
private fun GoalDialog(
    existing: SavingsGoal?,
    currency: String,
    onDismiss: () -> Unit,
    onSave: (title: String, target: BigDecimal, icon: String, targetDate: LocalDate?) -> Unit,
) {
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var target by remember { mutableStateOf(existing?.let { AmountInput.fieldText(it.targetAmount) }.orEmpty()) }
    var icon by remember { mutableStateOf(existing?.icon ?: DEFAULT_ICON) }
    var date by remember {
        mutableStateOf(existing?.targetDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() })
    }
    val icons = remember { (listOfNotNull(existing?.icon) + GOAL_ICONS).distinct() }
    val targetAmount = parseMoneyInput(target)

    MMAlertDialog(
        onDismissRequest = onDismiss,
        form = true,
        title = { Text(stringResource(if (existing == null) R.string.goals_new_savings_goal else R.string.goals_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.md)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.goals_title)) },
                    singleLine = true,
                    keyboardOptions = MMKeyboard.Name,
                    modifier = Modifier.fillMaxWidth(),
                )
                MoneyField(
                    value = target,
                    onValueChange = { target = it },
                    label = stringResource(R.string.goals_target),
                    currencyCode = currency,
                    maxFractionDigits = 3,
                    imeAction = ImeAction.Done,
                )
                DatePickField(
                    stringResource(R.string.goals_target_date),
                    date,
                    onPick = { date = it },
                    opensAt = LocalDate.now().plusYears(1),
                    onClear = { date = null },
                )
                Column {
                    Text(stringResource(R.string.goals_icon), style = MaterialTheme.typography.labelMedium, color = MMTheme.colors.textSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                        icons.forEach { option -> MMFilterChip(label = option, selected = icon == option, onClick = { icon = option }) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() && targetAmount != null && targetAmount.signum() > 0,
                onClick = { targetAmount?.let { onSave(title, it, icon, date) } },
            ) { Text(stringResource(if (existing == null) R.string.categories_and_people_add else R.string.preferences_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

/** Money into [goal], or back out of it. It only moves the goal's own count, not any account. */
@Composable
private fun GoalMoneyDialog(goal: SavingsGoal, currency: String, onDismiss: () -> Unit, onMove: (BigDecimal) -> Unit) {
    var takeOut by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf("") }
    val value = parseMoneyInput(amount)
    val tooMuch = takeOut && value != null && value > goal.currentAmount

    MMAlertDialog(
        onDismissRequest = onDismiss,
        form = true,
        title = { Text(goal.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.md)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                    MMFilterChip(label = stringResource(R.string.goals_add_money), selected = !takeOut, onClick = { takeOut = false })
                    MMFilterChip(label = stringResource(R.string.goals_take_out), selected = takeOut, onClick = { takeOut = true })
                }
                MoneyField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = stringResource(R.string.bills_amount),
                    currencyCode = currency,
                    maxFractionDigits = 3,
                    imeAction = ImeAction.Done,
                )
                if (tooMuch) {
                    MoneySentenceText(
                        withMoney(stringResource(R.string.goals_only_saved, moneySlot(0)), money(goal.currentAmount.toDouble(), currency)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MMTheme.colors.danger,
                    )
                }
                Text(stringResource(R.string.goals_money_note), style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.textSecondary)
            }
        },
        confirmButton = {
            TextButton(
                enabled = value != null && value.signum() > 0 && !tooMuch,
                onClick = { value?.let { onMove(if (takeOut) it.negate() else it) } },
            ) { Text(stringResource(R.string.preferences_save)) }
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

    MMAlertDialog(
        onDismissRequest = onDismiss,
        form = true,
        title = { Text(stringResource(R.string.goals_auto_allocate_surplus)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MoneySentenceText(
                    withMoney(stringResource(R.string.goals_surplus_left, moneySlot(0)), money(surplus, currency)),
                    style = MaterialTheme.typography.bodySmall,
                )
                Box {
                    MMCard(Modifier.fillMaxWidth(), onClick = { expanded = true }, contentPadding = PaddingValues(0.dp)) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                selected?.let { "${it.icon} ${it.title}" } ?: stringResource(R.string.goals_select),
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
                MoneyField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = stringResource(R.string.bills_amount),
                    currencyCode = currency,
                    maxFractionDigits = 3,
                    imeAction = ImeAction.Done,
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

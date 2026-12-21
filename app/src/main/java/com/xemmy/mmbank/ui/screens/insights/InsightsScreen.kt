package com.xemmy.mmbank.ui.screens.insights

import com.xemmy.mmbank.ui.designsystem.parseMoneyInput
import com.xemmy.mmbank.util.AmountInput
import com.xemmy.mmbank.ui.util.rememberSay

import androidx.compose.ui.res.stringResource
import com.xemmy.mmbank.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.domain.layout.InsightsSections
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.screens.advice.AdviceSummaryCard
import com.xemmy.mmbank.ui.screens.advice.AdviceViewModel
import com.xemmy.mmbank.ui.components.CustomizeLayoutSheet
import com.xemmy.mmbank.ui.screens.dashboard.NetWorthTrend
import com.xemmy.mmbank.ui.screens.budgets.CategoryBudgetSummaryCard
import com.xemmy.mmbank.domain.filter.PeriodWindow
import com.xemmy.mmbank.ui.designsystem.PeriodBar
import com.xemmy.mmbank.ui.screens.dashboard.DashboardDateRange
import com.xemmy.mmbank.ui.screens.dashboard.DashboardUiState
import com.xemmy.mmbank.ui.screens.dashboard.DashboardViewModel
import com.xemmy.mmbank.ui.screens.dashboard.GoalState
import com.xemmy.mmbank.ui.screens.dashboard.InsightTone
import com.xemmy.mmbank.ui.screens.dashboard.SmartInsight
import com.xemmy.mmbank.ui.screens.dashboard.netFlow
import com.xemmy.mmbank.ui.screens.dashboard.toDonutSlice
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.designsystem.DonutChart
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.ui.designsystem.MMAssistChip
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.ListRow
import com.xemmy.mmbank.ui.designsystem.MoneySentenceText
import com.xemmy.mmbank.ui.designsystem.MoneyTone
import com.xemmy.mmbank.ui.theme.MMSpacing
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Switch
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.MoneyText
import com.xemmy.mmbank.ui.designsystem.Sparkline
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.designsystem.chartSeries
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.motion.rememberAnimatedFraction
import com.xemmy.mmbank.ui.motion.rememberRevealProgress
import com.xemmy.mmbank.ui.motion.staggerWindow
import com.xemmy.mmbank.ui.motion.staggeredFraction
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * The Dashboard tab: a date-filterable period with stat tiles, smart-analysis
 * insights, savings goal, a 6-month cash-flow chart, and per-category/person
 * spend, plus the doorway to cashback rewards. Reuses [DashboardViewModel],
 * which already assembles stats/goal/hide state.
 */
@Composable
fun InsightsScreen(
    /** The Plan tab, through the bar's own tab switch (budgets, bills, goals and the rest live there). */
    onOpenPlan: () -> Unit,
    onOpenAnalytics: () -> Unit = {},
    onOpenBudgets: () -> Unit = {},
    onOpenReport: () -> Unit = {},
    onOpenCopilot: () -> Unit = {},
    onOpenSpending: () -> Unit = {},
    onOpenCashFlow: () -> Unit = {},
    onOpenAdvice: () -> Unit = {},
    viewModel: DashboardViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val adviceViewModel: AdviceViewModel = viewModel(factory = AppViewModelProvider.Factory)
    val advice by adviceViewModel.uiState.collectAsStateWithLifecycle()
    val netWorthTrend by viewModel.netWorthTrend.collectAsStateWithLifecycle()
    val hasData = state.stats.monthly.any { it.income > 0.0 || it.spend > 0.0 }
    val layout by viewModel.insightsLayout.collectAsStateWithLifecycle()
    var showCustomize by remember { mutableStateOf(false) }
    // The "charts appear here" hint shows once, at the first visible chart box.
    val firstChart = layout.visibleOrder.firstOrNull {
        it == InsightsSections.CASHFLOW || it == InsightsSections.CATEGORY || it == InsightsSections.PERSON
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MMTheme.colors.canvas),
        contentPadding = PaddingValues(
            start = MMSpacing.gutter,
            top = MMSpacing.gutter,
            end = MMSpacing.gutter,
            bottom = MMSpacing.fabClearance,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "date_filter_row") {
            var customOpen by remember { mutableStateOf(false) }
            val period by viewModel.period.collectAsStateWithLifecycle()
            val today = com.xemmy.mmbank.ui.util.rememberCurrentDate()
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PeriodBar(
                    window = period,
                    today = today,
                    onUnit = viewModel::setPeriodUnit,
                    onWindow = viewModel::setPeriod,
                    onPickCustom = { customOpen = true },
                    sheetOptions = {
                        // "Clean" analytics (excluded rows filtered out) is the default;
                        // raw ledger counts every transaction.
                        ListRow(
                            title = stringResource(R.string.insights_raw_ledger),
                            subtitle = stringResource(R.string.insights_raw_ledger_hint),
                            trailing = {
                                Switch(
                                    checked = state.showAllLedgerTransactions,
                                    onCheckedChange = { viewModel.toggleShowAllLedgerTransactions() },
                                )
                            },
                            onClick = viewModel::toggleShowAllLedgerTransactions,
                        )
                    },
                )
                if (state.showAllLedgerTransactions) {
                    MMAssistChip(
                        label = stringResource(R.string.insights_raw_ledger_on),
                        onClick = viewModel::toggleShowAllLedgerTransactions,
                        leadingIcon = {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_turn_raw_ledger_off), modifier = Modifier.size(16.dp))
                        },
                    )
                }
            }
            if (customOpen) {
                DashboardCustomDateRangeDialog(
                    initial = period.range()?.let { DashboardDateRange.Custom(it.start, it.end) },
                    onDismiss = { customOpen = false },
                    onSelect = { start, end ->
                        viewModel.setPeriod(PeriodWindow.custom(start, end, viewModel.firstDayOfWeek()))
                        customOpen = false
                    },
                )
            }
        }

        layout.visibleOrder.forEach { sectionId ->
            when (sectionId) {
                InsightsSections.PERIOD_TILES -> {
                    item(key = "period_tiles") { PeriodTiles(state) }
                }
                InsightsSections.INSIGHTS_CARD -> {
                    // The spend-change sentence moves to the line under the tiles when they show.
                    val tilesShown = InsightsSections.PERIOD_TILES in layout.visibleOrder
                    val insights = state.stats.insights.filter { !(tilesShown && it is SmartInsight.SpendTrend) }
                    if (insights.isNotEmpty()) {
                        item(key = "insights_card") { SmartInsightsCard(state, insights) }
                    }
                }
                InsightsSections.ADVICE -> {
                    if (advice.loaded && advice.advice.isNotEmpty()) {
                        item(key = "advice_card") {
                            AdviceSummaryCard(advice, state.hideBalances, maxCards = 3, heading = stringResource(R.string.insights_money_coach), onOpenAdvice = onOpenAdvice)
                        }
                    } else {
                        // Nothing to act on (or still working it out): the coach stays one tap away.
                        item(key = "advice_row") {
                            NavigationRow(
                                icon = Icons.Filled.Savings,
                                title = stringResource(R.string.insights_money_coach),
                                subtitle = stringResource(R.string.insights_your_health_check_and_next_best_steps),
                                onClick = onOpenAdvice,
                            )
                        }
                    }
                }
                InsightsSections.NET_WORTH_TREND -> {
                    netWorthTrend?.takeIf { it.hasTrend }?.let { trend ->
                        item(key = "net_worth_trend") { NetWorthTrendCard(trend, state.baseCurrency, state.hideBalances) }
                    }
                }
                InsightsSections.GOAL_CARD -> {
                    item(key = "goal_card") { GoalCard(state = state, onSaveGoal = viewModel::saveGoal) }
                }
                InsightsSections.CATEGORY_BUDGETS -> {
                    // Renders nothing until at least one category carries a monthly cap.
                    item(key = "category_budgets_card") { CategoryBudgetSummaryCard(onOpenBudgets = onOpenBudgets) }
                }
                InsightsSections.CASHFLOW -> {
                    if (hasData) {
                        item(key = "cashflow_card") { CashFlowCard(state, onOpenCashFlow) }
                    }
                    if (!hasData && sectionId == firstChart) {
                        item(key = "charts_placeholder") {
                            Text(
                                stringResource(R.string.insights_charts_appear_here_once_transactions_are),
                                style = MaterialTheme.typography.bodySmall,
                                color = MMTheme.colors.textSecondary,
                            )
                        }
                    }
                }
                InsightsSections.CATEGORY -> {
                    if (hasData && state.stats.categorySlices.isNotEmpty()) {
                        item(key = "category_card") { CategorySpendCard(state, onOpenSpending) }
                    }
                    if (!hasData && sectionId == firstChart) {
                        item(key = "charts_placeholder") {
                            Text(
                                stringResource(R.string.insights_charts_appear_here_once_transactions_are),
                                style = MaterialTheme.typography.bodySmall,
                                color = MMTheme.colors.textSecondary,
                            )
                        }
                    }
                }
                InsightsSections.PERSON -> {
                    if (hasData && state.stats.personSpends.isNotEmpty()) {
                        item(key = "person_card") { PersonSpendCard(state) }
                    }
                    if (!hasData && sectionId == firstChart) {
                        item(key = "charts_placeholder") {
                            Text(
                                stringResource(R.string.insights_charts_appear_here_once_transactions_are),
                                style = MaterialTheme.typography.bodySmall,
                                color = MMTheme.colors.textSecondary,
                            )
                        }
                    }
                }
                InsightsSections.ANALYTICS -> {
                    item(key = "analytics_row") {
                        NavigationRow(
                            icon = Icons.Outlined.Insights,
                            title = stringResource(R.string.insights_spending_analytics),
                            subtitle = stringResource(R.string.insights_heatmap_category_donut_and_pacing_gauge),
                            onClick = onOpenAnalytics,
                        )
                    }
                }
                InsightsSections.REPORT -> {
                    item(key = "report_row") {
                        NavigationRow(
                            icon = Icons.Outlined.Description,
                            title = stringResource(R.string.insights_monthly_report),
                            subtitle = stringResource(R.string.insights_a_month_s_statement_shareable_as_a_file),
                            onClick = onOpenReport,
                        )
                    }
                }
                InsightsSections.COPILOT -> {
                    item(key = "copilot_row") {
                        NavigationRow(
                            icon = Icons.Filled.SmartToy,
                            title = stringResource(R.string.insights_financial_copilot),
                            subtitle = stringResource(R.string.insights_ask_questions_about_your_spending_in_pla),
                            onClick = onOpenCopilot,
                        )
                    }
                }
                InsightsSections.PLAN_TOOLS -> {
                    item(key = "plan_tools_row") {
                        NavigationRow(
                            icon = Icons.Filled.Checklist,
                            title = stringResource(R.string.insights_plan_tools_title),
                            subtitle = stringResource(R.string.insights_plan_tools_subtitle),
                            onClick = onOpenPlan,
                        )
                    }
                }
            }
        }

        item(key = "customize_layout") {
            TextButton(onClick = { showCustomize = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.insights_customize_insights))
            }
        }
    }

    if (showCustomize) {
        CustomizeLayoutSheet(
            title = stringResource(R.string.insights_customize_insights),
            layout = layout,
            specs = InsightsSections.specs,
            onMove = viewModel::moveInsightsSection,
            onToggle = viewModel::toggleInsightsSection,
            onReset = viewModel::resetInsightsLayout,
            onDismiss = { showCustomize = false },
        )
    }
}

/** Generic doorway row into a secondary screen, with a swappable icon and label. */
@Composable
private fun NavigationRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    MMCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = MMTheme.colors.accent)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MMTheme.colors.textSecondary,
            )
        }
    }
}

/** Twin-calendar picker for the Dashboard's custom date range. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DashboardCustomDateRangeDialog(
    initial: DashboardDateRange.Custom?,
    onDismiss: () -> Unit,
    onSelect: (LocalDate, LocalDate) -> Unit,
) {
    // The Material picker works in UTC day-millis, so conversions stay in UTC.
    fun LocalDate.toUtcMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    fun Long.toUtcDate() = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

    val pickerState = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initial?.start?.toUtcMillis(),
        initialSelectedEndDateMillis = initial?.end?.toUtcMillis(),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = pickerState.selectedStartDateMillis != null && pickerState.selectedEndDateMillis != null,
                onClick = {
                    val start = pickerState.selectedStartDateMillis
                    val end = pickerState.selectedEndDateMillis
                    if (start != null && end != null) onSelect(start.toUtcDate(), end.toUtcDate())
                },
            ) { Text(stringResource(R.string.transactions_apply)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    ) {
        DateRangePicker(state = pickerState, modifier = Modifier.weight(1f), showModeToggle = false)
    }
}

/** Smart analysis of the selected period's money flow: trend, savings rate, top mover, standouts. */
@Composable
private fun SmartInsightsCard(state: DashboardUiState, insights: List<SmartInsight>) {
    val hidden = state.hideBalances
    val currency = state.baseCurrency

    MMCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.insights_smart_insights), style = MaterialTheme.typography.titleSmall)
            insights.forEach { insight ->
                Row(verticalAlignment = Alignment.Top) {
                    val dotColor = when (insight.tone) {
                        InsightTone.POSITIVE -> MMTheme.colors.moneyIn
                        InsightTone.NEGATIVE -> MMTheme.colors.moneyOut
                        InsightTone.NEUTRAL -> MMTheme.colors.textSecondary
                    }
                    Box(
                        Modifier
                            .padding(top = 5.dp)
                            .size(6.dp)
                            .background(dotColor, CircleShape),
                    )
                    Spacer(Modifier.width(10.dp))
                    MoneySentenceText(
                        insightSegments(insight, currency, rememberSay()),
                        style = MaterialTheme.typography.bodyMedium,
                        hidden = hidden,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** Income / Spent / Net for the selected period as three equal-height stat tiles plus the spend-change line. */
@Composable
private fun PeriodTiles(state: DashboardUiState) {
    val income = state.stats.periodIncome
    val spend = state.stats.periodSpend
    val net = netFlow(income, spend)
    val hidden = state.hideBalances

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        ) {
            PeriodStatTile(stringResource(R.string.insights_income), income, TransactionKind.INCOME, state.baseCurrency, hidden, Modifier.weight(1f).fillMaxHeight())
            PeriodStatTile(stringResource(R.string.year_in_review_spent), spend, TransactionKind.SPEND, state.baseCurrency, hidden, Modifier.weight(1f).fillMaxHeight())
            PeriodStatTile(stringResource(R.string.insights_net), abs(net), netTileKind(net), state.baseCurrency, hidden, Modifier.weight(1f).fillMaxHeight())
        }
        spendChangeLine(state.stats.spendChangePercent, state.stats.previousLabel, rememberSay())?.let { (line, tone) ->
            Text(
                line,
                style = MaterialTheme.typography.bodySmall,
                color = when (tone) {
                    MoneyTone.IN -> MMTheme.colors.moneyIn
                    MoneyTone.OUT -> MMTheme.colors.moneyOut
                    MoneyTone.NEUTRAL -> MMTheme.colors.textSecondary
                },
            )
        }
    }
}

/** Net tile reads as money out when the period lost money, money in otherwise. */
internal fun netTileKind(net: Double): TransactionKind =
    if (net < 0) TransactionKind.SPEND else TransactionKind.INCOME

@Composable
private fun PeriodStatTile(
    label: String,
    amount: Double,
    kind: TransactionKind,
    currency: String,
    hidden: Boolean,
    modifier: Modifier = Modifier,
) {
    MMCard(modifier, contentPadding = PaddingValues(MMSpacing.md)) {
        Column(Modifier.fillMaxWidth()) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MMTheme.colors.textSecondary,
            )
            Spacer(Modifier.height(2.dp))
            MoneyText(
                amount = amount,
                currencyCode = currency,
                kind = kind,
                style = MaterialTheme.typography.titleMedium,
                hidden = hidden,
                compact = true,
                fitWidth = true,
                countUp = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Card row that opens the full cashback Rewards screen. */
/**
 * Savings goal: progress toward the target plus a months-to-go estimate. The
 * pace comes from the configured monthly saving, or — when that's zero — from
 * the average net flow of recent completed months.
 */
@Composable
private fun GoalCard(state: DashboardUiState, onSaveGoal: (Double, Double) -> Unit) {
    var editOpen by remember { mutableStateOf(false) }
    val goal = state.goal
    val hidden = state.hideBalances
    val currency = state.baseCurrency

    MMCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.insights_savings_goal),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { editOpen = true }) {
                    Icon(
                        Icons.Filled.Edit,
                        contentDescription = stringResource(R.string.cd_edit_goal),
                        tint = MMTheme.colors.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (!goal.isSet) {
                Text(
                    stringResource(R.string.insights_set_a_target_amount_and_how_much_you_pla),
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
                TextButton(onClick = { editOpen = true }) { Text(stringResource(R.string.insights_set_a_goal)) }
            } else {
                val saved = state.netWorthInBase
                val progress = (saved / goal.targetAmount).toFloat().coerceIn(0f, 1f)
                val remaining = (goal.targetAmount - saved).coerceAtLeast(0.0)
                val pace = if (goal.monthlySaving > 0.0) goal.monthlySaving else state.stats.avgMonthlyNet

                val filled = rememberAnimatedFraction(progress)
                LinearProgressIndicator(
                    progress = { filled.value },
                    color = MMTheme.colors.accent,
                    trackColor = MMTheme.colors.borderSubtle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp),
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth()) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        MoneyText(
                            amount = saved,
                            currencyCode = currency,
                            kind = TransactionKind.ADJUSTMENT,
                            style = MaterialTheme.typography.bodySmall,
                            hidden = hidden,
                        )
                        Text(" ${stringResource(R.string.insights_amount_of)} ", style = MaterialTheme.typography.bodySmall)
                        MoneyText(
                            amount = goal.targetAmount,
                            currencyCode = currency,
                            kind = TransactionKind.TRANSFER,
                            style = MaterialTheme.typography.bodySmall,
                            hidden = hidden,
                        )
                    }
                    Text(
                        "${(progress * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MMTheme.colors.accent,
                    )
                }
                Spacer(Modifier.height(4.dp))
                val etaLine = when {
                    remaining <= 0.0 -> stringResource(R.string.insights_goal_reached)
                    pace > 0.0 -> {
                        val months = ceil(remaining / pace).toInt()
                        val eta = LocalDate.now().plusMonths(months.toLong())
                            .format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.US))
                        val paceLabel = if (goal.monthlySaving > 0.0) stringResource(R.string.insights_planned) else stringResource(R.string.insights_recent_average)
                        val paceMoney = moneyLabel(pace, currency, hidden)
                        if (months == 1) {
                            stringResource(R.string.insights_goal_eta_one, eta, paceMoney, paceLabel)
                        } else {
                            stringResource(R.string.insights_goal_eta, months.toString(), eta, paceMoney, paceLabel)
                        }
                    }
                    else -> stringResource(R.string.insights_set_a_monthly_saving_or_build_up_history)
                }
                Text(
                    etaLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
            }
        }
    }

    if (editOpen) {
        GoalEditDialog(
            goal = goal,
            currency = currency,
            onDismiss = { editOpen = false },
            onSave = { target, monthly ->
                onSaveGoal(target, monthly)
                editOpen = false
            },
        )
    }
}

@Composable
private fun GoalEditDialog(
    goal: GoalState,
    currency: String,
    onDismiss: () -> Unit,
    onSave: (Double, Double) -> Unit,
) {
    var target by remember {
        // fieldText keeps cents: toLong() cut 1500.50 to 1500 and a plain Save stored that.
        mutableStateOf(if (goal.targetAmount > 0.0) AmountInput.fieldText(goal.targetAmount) else "")
    }
    var monthly by remember {
        mutableStateOf(if (goal.monthlySaving > 0.0) AmountInput.fieldText(goal.monthlySaving) else "")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.insights_savings_goal)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it },
                    label = { Text(stringResource(R.string.insights_screen_target_amount, currency)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = monthly,
                    onValueChange = { monthly = it },
                    label = { Text(stringResource(R.string.insights_saving_per_month_optional)) },
                    supportingText = { Text(stringResource(R.string.insights_empty_estimate_from_your_recent)) },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = parseMoneyInput(target)?.let { it.signum() > 0 } == true || target.isBlank(),
                onClick = { onSave(parseMoneyInput(target)?.toDouble() ?: 0.0, parseMoneyInput(monthly)?.toDouble() ?: 0.0) },
            ) { Text(stringResource(R.string.preferences_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

/**
 * Net worth at each of the last 12 month-ends, rebuilt from the ledger (see
 * [com.xemmy.mmbank.ui.screens.dashboard.computeNetWorthTrend]): today's
 * figure, how it moved, and a sparkline.
 */
@Composable
private fun NetWorthTrendCard(trend: NetWorthTrend, currency: String, hidden: Boolean) {
    val current = trend.current ?: return
    val sixMonths = trend.changeSince(6)
    val twelveMonths = trend.changeSince(trend.values.size - 1)
    val firstKnownIndex = trend.values.indexOfFirst { it != null }
    val sinceStart = trend.values.getOrNull(firstKnownIndex)?.let { current - it }
    val up = (sixMonths ?: sinceStart ?: 0.0) >= 0.0

    MMCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.insights_net_worth), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.insights_12_months), style = MaterialTheme.typography.labelMedium, color = MMTheme.colors.textSecondary)
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                MoneyText(
                    amount = current,
                    currencyCode = currency,
                    kind = TransactionKind.ADJUSTMENT,
                    style = MaterialTheme.typography.titleLarge,
                    hidden = hidden,
                )
                if (trend.approximate) {
                    Text(" ≈", style = MaterialTheme.typography.titleLarge)
                }
            }
            val lines = buildList {
                sixMonths?.let { add(deltaSegments(it, currency, stringResource(R.string.insights_vs_6_months_ago))) }
                twelveMonths?.let { add(deltaSegments(it, currency, stringResource(R.string.insights_vs_a_year_ago))) }
                if (sixMonths == null && twelveMonths == null && sinceStart != null) {
                    add(
                        deltaSegments(
                            sinceStart,
                            currency,
                            stringResource(R.string.insights_since, trend.months[firstKnownIndex].month.getDisplayName(TextStyle.SHORT, Locale.US)),
                        ),
                    )
                }
            }
            if (lines.isNotEmpty()) {
                MoneySentenceText(
                    joinSegments(lines),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (up) MMTheme.colors.moneyIn else MMTheme.colors.moneyOut,
                    hidden = hidden,
                )
            }
            Spacer(Modifier.height(10.dp))
            CompositionLocalProvider(LocalHideBalances provides hidden) {
                Sparkline(
                    values = trend.values.filterNotNull(),
                    title = stringResource(R.string.insights_net_worth_12_months),
                    valueLabel = { moneyLabel(it, currency, hidden) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.insights_rebuilt_from_your_ledger_at_today_s_exch),
                style = MaterialTheme.typography.labelSmall,
                color = MMTheme.colors.textSecondary,
            )
        }
    }
}

/** Six months of income vs spend as paired columns, base-currency valued. */
@Composable
private fun CashFlowCard(state: DashboardUiState, onSeeAll: () -> Unit) {
    val monthly = state.stats.monthly
    val hidden = state.hideBalances
    val maxValue = monthly.maxOf { maxOf(it.income, it.spend) }.takeIf { it > 0.0 } ?: 1.0
    // Columns grow from the baseline, month by month, once per data set.
    val motion = MMTheme.motion
    val reveal = rememberRevealProgress(monthly.hashCode(), enabled = !hidden)
    val window = staggerWindow(monthly.size, motion.chartStaggerMillis, motion.chartRevealMillis ?: 0)

    MMCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.insights_cash_flow_last_6_months), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onSeeAll) { Text(stringResource(R.string.insights_see_all)) }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(110.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                monthly.forEachIndexed { index, month ->
                    Column(
                        Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val grown = { staggeredFraction(index, monthly.size, reveal.value, window) }
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            ChartBar(fraction = (month.income / maxValue).toFloat(), color = MMTheme.colors.moneyIn, grown = grown)
                            ChartBar(fraction = (month.spend / maxValue).toFloat(), color = MMTheme.colors.moneyOut, grown = grown)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            month.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MMTheme.colors.textSecondary,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            val current = monthly.last()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LegendDot(MMTheme.colors.moneyIn)
                Text(stringResource(R.string.insights_in), style = MaterialTheme.typography.labelSmall)
                MoneyText(
                    amount = current.income,
                    currencyCode = state.baseCurrency,
                    kind = TransactionKind.TRANSFER,
                    style = MaterialTheme.typography.labelSmall,
                    hidden = hidden,
                )
                Spacer(Modifier.width(8.dp))
                LegendDot(MMTheme.colors.moneyOut)
                Text(stringResource(R.string.insights_out), style = MaterialTheme.typography.labelSmall)
                MoneyText(
                    amount = current.spend,
                    currencyCode = state.baseCurrency,
                    kind = TransactionKind.TRANSFER,
                    style = MaterialTheme.typography.labelSmall,
                    hidden = hidden,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    stringResource(R.string.insights_this_month),
                    style = MaterialTheme.typography.labelSmall,
                    color = MMTheme.colors.textSecondary,
                )
            }
        }
    }
}

/** One cash-flow column; [grown] (0..1, read in the draw phase) scales it up from the baseline. */
@Composable
private fun ChartBar(fraction: Float, color: Color, grown: () -> Float = { 1f }) {
    val barHeight = (fraction.coerceIn(0f, 1f) * 88).dp
    Box(
        Modifier
            .width(12.dp)
            .height(maxOf(barHeight, 2.dp))
            .graphicsLayer {
                scaleY = grown()
                transformOrigin = TransformOrigin(0.5f, 1f)
            }
            .background(
                if (barHeight > 2.dp) color else MMTheme.colors.borderSubtle,
                RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp),
            ),
    )
}

@Composable
private fun LegendDot(color: Color) {
    Box(
        Modifier
            .size(8.dp)
            .background(color, CircleShape),
    )
}

/** This month's spend per category as a donut chart; the legend names every slice with its share. */
@Composable
private fun CategorySpendCard(state: DashboardUiState, onSeeAll: () -> Unit) {
    val slices = state.stats.categorySlices
    val hidden = state.hideBalances
    val total = slices.sumOf { it.amount }

    MMCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.insights_screen_by_category, state.stats.periodLabel), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onSeeAll) { Text(stringResource(R.string.insights_see_all)) }
            }
            CompositionLocalProvider(LocalHideBalances provides hidden) {
                DonutChart(
                    slices = slices.map { it.toDonutSlice() },
                    title = stringResource(R.string.insights_screen_by_category, state.stats.periodLabel),
                    centerLabel = moneyLabel(total, state.baseCurrency, hidden),
                    valueLabel = { moneyLabel(it, state.baseCurrency, hidden) },
                    modifier = Modifier.fillMaxWidth(),
                    centerCaption = "total",
                )
            }
        }
    }
}

/** This month's spend per person as proportional bars, biggest first. */
@Composable
private fun PersonSpendCard(state: DashboardUiState) {
    val spends = state.stats.personSpends
    val hidden = state.hideBalances
    val maxAmount = spends.maxOf { it.amount }.takeIf { it > 0.0 } ?: 1.0
    val barColors = MMTheme.colors.chartSeries()

    MMCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.insights_screen_by_person, state.stats.periodLabel), style = MaterialTheme.typography.titleSmall)
            spends.forEachIndexed { index, entry ->
                Column {
                    Row {
                        Text(
                            entry.person,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        MoneyText(
                            amount = entry.amount,
                            currencyCode = state.baseCurrency,
                            kind = TransactionKind.TRANSFER,
                            style = MaterialTheme.typography.bodySmall,
                            hidden = hidden,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .background(MMTheme.colors.borderSubtle, CircleShape),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth((entry.amount / maxAmount).toFloat().coerceIn(0.02f, 1f))
                                .height(8.dp)
                                .background(barColors[index % barColors.size], CircleShape),
                        )
                    }
                }
            }
        }
    }
}

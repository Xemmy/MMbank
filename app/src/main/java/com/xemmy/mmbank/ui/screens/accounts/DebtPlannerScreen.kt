package com.xemmy.mmbank.ui.screens.accounts

import androidx.lifecycle.SavedStateHandle
import com.xemmy.mmbank.ui.designsystem.MMKeyboard
import com.xemmy.mmbank.ui.designsystem.last
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.designsystem.sanitizeMoneyInput
import com.xemmy.mmbank.ui.util.kept
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.account.AccountBalanceCalculator
import com.xemmy.mmbank.domain.account.DebtCandidates
import com.xemmy.mmbank.domain.account.DebtPayoffSimulator
import com.xemmy.mmbank.domain.model.ExchangeRate
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.CurrencyMath
import com.xemmy.mmbank.ui.util.recoverAndRetry
import com.xemmy.mmbank.ui.util.stringResource
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import com.xemmy.mmbank.ui.designsystem.MMScaffold

/** One debt as the planner shows it: what the account says, and what the user typed over it. */
data class PlannerDebtRow(
    val candidate: DebtCandidates.Candidate,
    val aprInput: String,
    val minimumInput: String,
)

data class DebtPlannerUiState(
    val loaded: Boolean = false,
    val baseCurrency: String = "",
    val rows: List<PlannerDebtRow> = emptyList(),
    val budgetInput: String = "",
    /** What the minimums add up to, in the base currency. */
    val minimumBudget: BigDecimal = BigDecimal.ZERO,
    val avalanche: DebtPayoffSimulator.Plan? = null,
    val snowball: DebtPayoffSimulator.Plan? = null,
    /** Debts left out because their currency has no exchange rate. */
    val unconverted: List<String> = emptyList(),
    /** Debts simulated at 0% because no rate is known. */
    val unknownRate: List<String> = emptyList(),
)

/**
 * Builds the planner from candidates, the user's overrides and their budget.
 * Every amount is converted to [baseCurrency] (a debt with no rate is left
 * out and named); a debt with no known rate is simulated at 0% and named.
 * Pure and top-level so it's JVM-testable.
 */
internal fun computeDebtPlan(
    candidates: List<DebtCandidates.Candidate>,
    aprOverrides: Map<Long, String>,
    minimumOverrides: Map<Long, String>,
    budgetInput: String,
    baseCurrency: String,
    ratesFromBase: Map<String, Double>,
): DebtPlannerUiState {
    val unconverted = mutableListOf<String>()
    val unknownRate = mutableListOf<String>()
    val rows = candidates.map { c ->
        PlannerDebtRow(
            candidate = c,
            aprInput = aprOverrides[c.accountId] ?: c.aprPercent?.let(::plainNumber).orEmpty(),
            minimumInput = minimumOverrides[c.accountId] ?: c.minimumPayment.stripTrailingZeros().toPlainString(),
        )
    }
    val debts = rows.mapNotNull { row ->
        val c = row.candidate
        fun toBase(amount: BigDecimal): BigDecimal? =
            CurrencyMath.toBase(amount.toDouble(), c.currencyCode, baseCurrency, ratesFromBase)
                ?.let { BigDecimal.valueOf(it).setScale(2, RoundingMode.HALF_UP) }
        val owed = toBase(c.owed)
        val minimum = com.xemmy.mmbank.util.AmountInput.parse(row.minimumInput)?.takeIf { it.signum() >= 0 }?.let(::toBase)
            ?: toBase(c.minimumPayment)
        if (owed == null || minimum == null) {
            unconverted += c.name
            return@mapNotNull null
        }
        val apr = com.xemmy.mmbank.util.AmountInput.percent(row.aprInput)?.takeIf { it >= 0.0 }
        if (apr == null) unknownRate += c.name
        DebtPayoffSimulator.Debt(c.accountId, c.name, owed, apr ?: 0.0, minimum)
    }
    val minimumBudget = DebtPayoffSimulator.minimumBudget(debts)
    val budget = com.xemmy.mmbank.util.AmountInput.parse(budgetInput)?.takeIf { it.signum() > 0 }
    val (avalanche, snowball) = if (budget != null && debts.isNotEmpty()) {
        DebtPayoffSimulator.compare(debts, budget)
    } else {
        null to null
    }
    return DebtPlannerUiState(
        loaded = true,
        baseCurrency = baseCurrency,
        rows = rows,
        budgetInput = budgetInput,
        minimumBudget = minimumBudget,
        avalanche = avalanche,
        snowball = snowball,
        unconverted = unconverted,
        unknownRate = unknownRate,
    )
}

/** A starting budget: the minimums plus 20%, rounded up to the next 50. */
internal fun suggestedBudget(minimumBudget: BigDecimal): BigDecimal {
    if (minimumBudget.signum() <= 0) return BigDecimal.ZERO
    val raised = minimumBudget * BigDecimal("1.2")
    return raised.divide(BigDecimal(50), 0, RoundingMode.CEILING) * BigDecimal(50)
}

/**
 * One sentence comparing the two strategies. Avalanche never costs more
 * interest; Snowball's case is the quick first win.
 */
internal fun compareStrategies(
    avalanche: DebtPayoffSimulator.Plan,
    snowball: DebtPayoffSimulator.Plan,
    say: Say = Say.English,
    money: (BigDecimal) -> String,
): String? {
    if (avalanche.outcome != DebtPayoffSimulator.Outcome.PAID_OFF || snowball.outcome != DebtPayoffSimulator.Outcome.PAID_OFF) return null
    val saving = snowball.totalInterest - avalanche.totalInterest
    val firstSnow = snowball.debts.firstOrNull()
    val firstAval = avalanche.debts.firstOrNull()
    val quickWin = if (firstSnow != null && firstAval != null && firstSnow.id != firstAval.id &&
        (firstSnow.payoffMonth ?: Int.MAX_VALUE) < (firstAval.payoffMonth ?: Int.MAX_VALUE)
    ) {
        say("accounts_debt_snowball_first", "Snowball clears %1\$s first, in month %2\$s.", firstSnow.name, firstSnow.payoffMonth)
    } else {
        null
    }
    val main = if (saving.signum() > 0) {
        say("accounts_debt_avalanche_saves", "Avalanche saves %1\$s in interest.", money(saving))
    } else {
        say("accounts_debt_same_cost", "Both cost the same here.")
    }
    return listOfNotNull(main, quickWin).joinToString(" ")
}

private fun plainNumber(value: Double): String = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

class DebtPlannerViewModel(savedState: SavedStateHandle, private val container: AppContainer) : ViewModel() {

    private val aprOverrides = savedState.kept<Map<Long, String>>("rates", emptyMap())
    private val minimumOverrides = savedState.kept<Map<Long, String>>("minimums", emptyMap())
    private val budget = MutableStateFlow(container.shownPreferences.debtPlannerBudget)

    private data class Inputs(val apr: Map<Long, String>, val minimum: Map<Long, String>, val budget: String)

    private val inputs = combine(aprOverrides, minimumOverrides, budget) { a, m, b -> Inputs(a, m, b) }

    val uiState: StateFlow<DebtPlannerUiState> = combine(
        container.accountRepository.observeActive(),
        container.transactionRepository.observeLedgerEntries(),
        container.ratesRepository.observeRates(),
        inputs,
    ) { accounts, entries, rates, input ->
        val base = container.preferences.defaultCurrency
        val candidates = DebtCandidates.build(accounts, AccountBalanceCalculator.balances(accounts, entries))
        val ratesFromBase = ratesFrom(rates, base)
        val first = computeDebtPlan(candidates, input.apr, input.minimum, input.budget, base, ratesFromBase)
        if (input.budget.isBlank() && first.minimumBudget.signum() > 0) {
            // No budget yet: start from a suggestion rather than an empty plan.
            computeDebtPlan(candidates, input.apr, input.minimum, suggestedBudget(first.minimumBudget).toPlainString(), base, ratesFromBase)
        } else {
            first
        }
    }.flowOn(Dispatchers.Default)
        .recoverAndRetry("DebtPlannerViewModel", container) { DebtPlannerUiState(loaded = true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DebtPlannerUiState())

    fun setApr(accountId: Long, input: String) {
        aprOverrides.value = aprOverrides.value + (accountId to sanitizeMoneyInput(input))
    }

    fun setMinimum(accountId: Long, input: String) {
        minimumOverrides.value = minimumOverrides.value + (accountId to sanitizeMoneyInput(input))
    }

    fun setBudget(input: String) {
        val clean = sanitizeMoneyInput(input)
        budget.value = clean
        container.shownPreferences.debtPlannerBudget = clean
    }

    private fun ratesFrom(rates: List<ExchangeRate>, base: String): Map<String, Double> =
        rates.filter { it.baseCode.equals(base, ignoreCase = true) }
            .associate { it.quoteCode.uppercase() to it.rate.toDouble() }
}

/**
 * Debt payoff planner: every card and loan that owes money, a monthly budget,
 * and the two classic strategies side by side -- when you'd be debt-free and
 * what it costs in interest. Rates and minimums come from the accounts and
 * can be typed over here (nothing is saved back to the account).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebtPlannerScreen(
    onBack: () -> Unit,
    viewModel: DebtPlannerViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val hidden = LocalHideBalances.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val base = state.baseCurrency
    val money = { v: BigDecimal -> moneyLabel(v, base, hidden) }
    val say = rememberSay()

    MMScaffold(
        title = stringResource(R.string.accounts_pay_off_debts),
        onBack = onBack,
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.loaded && state.rows.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.accounts_no_card_or_loan_owes_anything_right_now),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                return@LazyColumn
            }

            item {
                Text(
                    stringResource(R.string.accounts_every_card_and_loan_that_owes_money_with),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            items(state.rows, key = { it.candidate.accountId }) { row ->
                DebtRowCard(
                    row = row,
                    onApr = { viewModel.setApr(row.candidate.accountId, it) },
                    onMinimum = { viewModel.setMinimum(row.candidate.accountId, it) },
                )
            }

            item(key = "budget") {
                OutlinedTextField(
                    value = state.budgetInput,
                    onValueChange = { viewModel.setBudget(sanitizeMoneyInput(it)) },
                    label = { Text(stringResource(R.string.debt_planner_screen_monthly_budget_for_debts, base)) },
                    supportingText = { Text(stringResource(R.string.accounts_minimums_add_up_to, money(state.minimumBudget))) },
                    singleLine = true,
                    keyboardOptions = MMKeyboard.Decimal.last(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            val avalanche = state.avalanche
            val snowball = state.snowball
            if (avalanche != null && snowball != null) {
                compareStrategies(avalanche, snowball, say, money)?.let { line ->
                    item(key = "compare") {
                        Text(line, style = MaterialTheme.typography.titleSmall, color = MMTheme.colors.moneyIn)
                    }
                }
                item(key = "avalanche") {
                    PlanCard(stringResource(R.string.accounts_avalanche_highest_rate_first), avalanche, money, best = avalanche.totalInterest <= snowball.totalInterest)
                }
                item(key = "snowball") {
                    PlanCard(stringResource(R.string.accounts_snowball_smallest_balance_first), snowball, money, best = false)
                }
            }

            if (state.unknownRate.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.accounts_debt_no_rate_known, state.unknownRate.joinToString(), "0%"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MMTheme.colors.textSecondary,
                    )
                }
            }
            if (state.unconverted.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.accounts_left_out_no_exchange_rate_to_yet, base, state.unconverted.joinToString()),
                        style = MaterialTheme.typography.labelSmall,
                        color = MMTheme.colors.textSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun DebtRowCard(row: PlannerDebtRow, onApr: (String) -> Unit, onMinimum: (String) -> Unit) {
    val hidden = LocalHideBalances.current
    val c = row.candidate
    MMCard(Modifier.fillMaxWidth()) {
        Column {
            Text(c.name, style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.accounts_owes, moneyLabel(c.owed, c.currencyCode, hidden)),
                style = MaterialTheme.typography.bodySmall,
                color = MMTheme.colors.danger,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = row.aprInput,
                    onValueChange = { onApr(sanitizeMoneyInput(it)) },
                    label = { Text(stringResource(R.string.debt_planner_yearly_rate)) },
                    singleLine = true,
                    keyboardOptions = MMKeyboard.Decimal,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = row.minimumInput,
                    onValueChange = { onMinimum(sanitizeMoneyInput(it)) },
                    label = { Text(stringResource(R.string.debt_planner_monthly_minimum)) },
                    supportingText = if (c.minimumIsEstimate) {
                        { Text(stringResource(R.string.debt_planner_estimated)) }
                    } else {
                        null
                    },
                    singleLine = true,
                    keyboardOptions = MMKeyboard.Decimal.last(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun PlanCard(title: String, plan: DebtPayoffSimulator.Plan, money: (BigDecimal) -> String, best: Boolean) {
    MMCard(Modifier.fillMaxWidth()) {
        Column {
            Text(title + if (best) "  ★" else "", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            val headline = when (plan.outcome) {
                DebtPayoffSimulator.Outcome.PAID_OFF ->
                    stringResource(R.string.accounts_debt_free_in_interest, DebtCandidates.durationLabel(plan.months, rememberSay()), money(plan.totalInterest))
                DebtPayoffSimulator.Outcome.BUDGET_BELOW_MINIMUMS ->
                    stringResource(R.string.accounts_the_budget_doesn_t_cover_the_minimum_pay)
                DebtPayoffSimulator.Outcome.NEVER_PAYS_OFF ->
                    stringResource(R.string.accounts_the_budget_doesn_t_cover_the_interest_so)
                DebtPayoffSimulator.Outcome.HIT_CAP ->
                    stringResource(R.string.accounts_not_paid_off_within_try_a_bigger_budget, DebtCandidates.durationLabel(plan.months, rememberSay()))
            }
            Text(headline, style = MaterialTheme.typography.bodyMedium)
            if (plan.outcome == DebtPayoffSimulator.Outcome.PAID_OFF) {
                Spacer(Modifier.height(6.dp))
                plan.debts.forEachIndexed { i, d ->
                    Text(
                        stringResource(R.string.accounts_paid_off_in_month_interest, i + 1, d.name, d.payoffMonth ?: "—", money(d.interestPaid)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MMTheme.colors.textSecondary,
                    )
                }
            }
        }
    }
}

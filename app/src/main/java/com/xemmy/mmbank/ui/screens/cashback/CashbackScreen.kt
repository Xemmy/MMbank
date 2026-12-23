package com.xemmy.mmbank.ui.screens.cashback

import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.sanitizeMoneyInput
import com.xemmy.mmbank.ui.designsystem.parseMoneyInput
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.cashback.CashbackCatalog
import com.xemmy.mmbank.domain.cashback.CashbackEngine
import com.xemmy.mmbank.domain.cashback.CashbackSpendCodec
import com.xemmy.mmbank.domain.model.BankNames
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionCategory
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource
import java.math.BigDecimal
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.xemmy.mmbank.domain.cashback.CardSummary
import com.xemmy.mmbank.domain.cashback.CashbackPlan
import com.xemmy.mmbank.domain.cashback.CashbackSpendEstimator
import com.xemmy.mmbank.domain.cashback.CategoryRouting
import com.xemmy.mmbank.ui.designsystem.MMTone
import com.xemmy.mmbank.ui.designsystem.MoneySentenceText
import com.xemmy.mmbank.ui.designsystem.money
import com.xemmy.mmbank.ui.designsystem.moneySlot
import com.xemmy.mmbank.ui.designsystem.withMoney
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.CurrencyMath
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.util.AmountInput
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn

data class RealCashbackUiState(
    val totalsByCurrencyAllTime: Map<String, BigDecimal> = emptyMap(),
    val totalsByCurrencyThisMonth: Map<String, BigDecimal> = emptyMap(),
    val recent: List<Transaction> = emptyList(),
)

class CashbackViewModel(private val container: AppContainer) : ViewModel() {

    fun loadSpendText(): Map<String, String> =
        CashbackSpendCodec.decode(container.preferences.cashbackSpendRaw)
            .mapValues { it.value.toPlainString() }

    fun persist(spendText: Map<String, String>) {
        val decoded = spendText.mapNotNull { (k, v) -> parseMoneyInput(v)?.let { k to it } }.toMap()
        container.preferences.cashbackSpendRaw = CashbackSpendCodec.encode(decoded)
    }

    /** What each bucket costs in a normal month, from the user's own payments; a typed figure wins over it. */
    val estimate: StateFlow<CashbackSpendEstimator.Estimate> = combine(
        container.transactionRepository.observeTransactions(),
        container.categoryRepository.observeAll(),
        container.ratesRepository.observeRates(),
    ) { transactions, categories, rates ->
        val base = container.preferences.defaultCurrency
        val ratesFromBase = rates
            .filter { it.baseCode.equals(base, ignoreCase = true) }
            .associate { it.quoteCode.uppercase() to it.rate.toDouble() }
        // The plan is in dirhams whatever the app's currency is.
        val aedPerBase = if (base.equals(PLAN_CURRENCY, ignoreCase = true)) 1.0 else ratesFromBase[PLAN_CURRENCY]
        CashbackSpendEstimator.estimate(
            transactions = transactions,
            categories = categories,
            toAed = { tx ->
                if (tx.currencyCode.equals(PLAN_CURRENCY, ignoreCase = true)) {
                    tx.amount.toDouble()
                } else {
                    aedPerBase?.let { perBase ->
                        CurrencyMath.toBase(tx.amount.toDouble(), tx.currencyCode, base, ratesFromBase)?.times(perBase)
                    }
                }
            },
            today = LocalDate.now(),
        )
    }.flowOn(Dispatchers.Default)
        .catch { e ->
            container.recordError("CashbackViewModel.estimate", e)
            emit(CashbackSpendEstimator.Estimate.NONE)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CashbackSpendEstimator.Estimate.NONE)

    /** Real cashback actually captured from bank/fintech messages (e.g. Tabby+ payouts). */
    val realCashback: StateFlow<RealCashbackUiState> =
        container.transactionRepository.observeTransactions()
            .map { txns ->
                val earned = txns.filter { it.category == TransactionCategory.CASHBACK_EARNED }
                val currentMonth = YearMonth.now(ZoneId.systemDefault())
                val thisMonth = earned.filter {
                    YearMonth.from(Instant.ofEpochMilli(it.timestampMillis).atZone(ZoneId.systemDefault())) == currentMonth
                }
                RealCashbackUiState(
                    totalsByCurrencyAllTime = earned.groupBy { it.currencyCode }
                        .mapValues { (_, v) -> v.sumOf { it.amount } },
                    totalsByCurrencyThisMonth = thisMonth.groupBy { it.currencyCode }
                        .mapValues { (_, v) -> v.sumOf { it.amount } },
                    recent = earned.sortedByDescending { it.timestampMillis }.take(10),
                )
            }
            .catch { e ->
                container.recordError("CashbackViewModel", e)
                emit(RealCashbackUiState())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RealCashbackUiState())
}

@Composable
fun CashbackScreen(
    onBack: () -> Unit,
    viewModel: CashbackViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val hidden = LocalHideBalances.current
    val typed = remember { mutableStateMapOf<String, String>().apply { putAll(viewModel.loadSpendText()) } }
    val estimate by viewModel.estimate.collectAsStateWithLifecycle()
    val real by viewModel.realCashback.collectAsStateWithLifecycle()
    // A typed figure (a typed 0 too) wins; an empty box means "use what my payments say".
    val spend = estimate.byKey + typed.entries.mapNotNull { (k, v) -> parseMoneyInput(v)?.let { k to it } }
    val plan = CashbackEngine.compute(CashbackCatalog.cards, CashbackCatalog.categories, spend)

    MMScaffold(title = stringResource(R.string.cashback_title), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "net") { NetCard(plan, hidden) }

            val warned = plan.cardSummaries.filter { it.belowMinSpend || it.capReached || it.feeNotCovered }
            items(warned, key = { "warning_${it.card.id}" }) { CardWarning(it) }

            if (plan.cardSummaries.isNotEmpty()) {
                item(key = "cards") {
                    MMCard {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(R.string.cashback_cards_in_the_plan), style = MaterialTheme.typography.titleSmall)
                            plan.cardSummaries.forEach { CardLine(it, hidden) }
                            Text(
                                stringResource(R.string.cashback_golden_rule),
                                style = MaterialTheme.typography.bodySmall,
                                color = MMTheme.colors.textSecondary,
                            )
                        }
                    }
                }
            }

            item(key = "spend_intro") {
                Column(Modifier.padding(top = 8.dp)) {
                    Text(stringResource(R.string.cashback_spend_title), style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (estimate.months > 0) {
                            pluralStringResource(R.plurals.cashback_spend_from_payments, estimate.months, estimate.months.toString())
                        } else {
                            stringResource(R.string.cashback_spend_type)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MMTheme.colors.textSecondary,
                    )
                }
            }

            items(plan.routings, key = { "routing_${it.category.key}" }) { routing ->
                val key = routing.category.key
                RoutingCard(
                    routing = routing,
                    text = typed[key].orEmpty(),
                    suggested = estimate.byKey[key],
                    hidden = hidden,
                    onChange = { v ->
                        val clean = sanitizeMoneyInput(v)
                        if (clean.isBlank()) typed.remove(key) else typed[key] = clean
                        viewModel.persist(typed)
                    },
                )
            }

            if (real.totalsByCurrencyAllTime.isNotEmpty()) {
                item(key = "real") { RealCashbackCard(real, hidden) }
            }
        }
    }
}

@Composable
private fun NetCard(plan: CashbackPlan, hidden: Boolean) {
    MMCard {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.cashback_net), style = MaterialTheme.typography.labelMedium, color = MMTheme.colors.textSecondary)
            Text(
                stringResource(R.string.cashback_a_month, moneyLabel(plan.netMonthly, PLAN_CURRENCY, hidden)),
                style = MaterialTheme.typography.headlineSmall,
                color = if (plan.netMonthly.signum() < 0) MMTheme.colors.danger else MMTheme.colors.textPrimary,
            )
            Text(
                stringResource(
                    R.string.cashback_year_breakdown,
                    moneyLabel(plan.netAnnual, PLAN_CURRENCY, hidden),
                    moneyLabel(plan.grossMonthly, PLAN_CURRENCY, hidden),
                    moneyLabel(plan.monthlyFees, PLAN_CURRENCY, hidden),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MMTheme.colors.textSecondary,
            )
        }
    }
}

/** What stands in the way of a card earning what the plan says, one line per reason. */
@Composable
private fun CardWarning(summary: CardSummary) {
    MMCard(tone = MMTone.WARNING) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(summary.card.name, style = MaterialTheme.typography.titleSmall)
            if (summary.belowMinSpend) {
                MoneySentenceText(
                    withMoney(
                        stringResource(R.string.cashback_below_minimum, moneySlot(0), moneySlot(1)),
                        money(summary.card.minMonthlySpend.toDouble(), PLAN_CURRENCY),
                        money(summary.routedSpend.toDouble(), PLAN_CURRENCY),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            val cap = summary.card.monthlyCap
            if (summary.capReached && cap != null) {
                MoneySentenceText(
                    withMoney(stringResource(R.string.cashback_cap_reached, moneySlot(0)), money(cap.toDouble(), PLAN_CURRENCY)),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (summary.feeNotCovered) {
                MoneySentenceText(
                    withMoney(
                        stringResource(R.string.cashback_fee_not_covered, moneySlot(0)),
                        money(summary.card.annualFee.toDouble(), PLAN_CURRENCY),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun CardLine(summary: CardSummary, hidden: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(summary.card.name, style = MaterialTheme.typography.bodyMedium)
            if (summary.monthlyFee.signum() > 0) {
                Text(
                    stringResource(R.string.cashback_card_fee, moneyLabel(summary.monthlyFee, PLAN_CURRENCY, hidden)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
            }
        }
        Text(moneyLabel(summary.cappedCashback, PLAN_CURRENCY, hidden), style = MaterialTheme.typography.bodyMedium)
    }
}

/** One kind of spending: what it costs a month, and the card that pays the most for it. */
@Composable
private fun RoutingCard(routing: CategoryRouting, text: String, suggested: BigDecimal?, hidden: Boolean, onChange: (String) -> Unit) {
    val category = routing.category
    val say = rememberSay()
    val label = say("cashback_cat_" + category.key, category.label)
    MMCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(label, style = MaterialTheme.typography.bodyMedium)
                Text(say("cashback_cat_" + category.key + "_about", category.examples), style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.textSecondary)
            }
            OutlinedTextField(
                value = text,
                onValueChange = onChange,
                placeholder = {
                    Text(
                        if (hidden && suggested != null) HIDDEN_PLACEHOLDER else AmountInput.fieldText(suggested ?: BigDecimal.ZERO),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                textStyle = MaterialTheme.typography.bodyMedium,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.width(112.dp).semantics { contentDescription = label },
            )
        }
        val card = routing.card
        if (card != null && routing.spend.signum() > 0) {
            Text(
                stringResource(
                    R.string.cashback_best_card,
                    card.name,
                    formatRate(routing.rate),
                    moneyLabel(routing.cashback, PLAN_CURRENCY, hidden),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** Cashback that really arrived, as captured from messages; the plan above is only what could be earned. */
@Composable
private fun RealCashbackCard(real: RealCashbackUiState, hidden: Boolean) {
    val dates = rememberDateText()
    MMCard {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.cashback_real_cashback_earned), style = MaterialTheme.typography.titleSmall)
            real.totalsByCurrencyAllTime.forEach { (currency, total) ->
                Text(stringResource(R.string.cashback_all_time, moneyLabel(total, currency, hidden)), style = MaterialTheme.typography.bodyMedium)
                real.totalsByCurrencyThisMonth[currency]?.let {
                    Text(
                        stringResource(R.string.cashback_this_month, moneyLabel(it, currency, hidden)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MMTheme.colors.textSecondary,
                    )
                }
            }
            HorizontalDivider(color = MMTheme.colors.borderSubtle)
            real.recent.forEach { tx ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(BankNames.displayName(tx.sender) ?: stringResource(R.string.unknown_name), style = MaterialTheme.typography.bodyMedium)
                        Text(dates.date(tx.timestampMillis), style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.textSecondary)
                    }
                    Text(moneyLabel(tx.amount, tx.currencyCode, hidden), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/** The catalog's cards and caps are UAE ones, so the plan is in dirhams. */
private const val PLAN_CURRENCY = "AED"

/** Stands in for an estimate while balances are hidden, short enough for its box. */
private const val HIDDEN_PLACEHOLDER = "\u2022\u2022\u2022"

private fun formatRate(rate: Double): String =
    String.format(Locale.US, "%.1f%%", rate * 100)

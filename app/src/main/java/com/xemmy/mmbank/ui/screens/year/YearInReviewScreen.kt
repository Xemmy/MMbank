package com.xemmy.mmbank.ui.screens.year

import androidx.compose.foundation.layout.PaddingValues
import androidx.lifecycle.SavedStateHandle
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.report.YearInReview
import com.xemmy.mmbank.domain.report.YearInReviewBuilder
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMProgressBar
import com.xemmy.mmbank.ui.designsystem.moneyLabelWhole
import com.xemmy.mmbank.ui.designsystem.progressFraction
import com.xemmy.mmbank.ui.util.CurrencyMath
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.kept
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.stringResource
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import com.xemmy.mmbank.ui.designsystem.EmptyState
import com.xemmy.mmbank.ui.designsystem.LoadingState
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.DateText
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.rowEndAlign
import kotlin.math.roundToInt

data class YearUiState(val year: Int, val currency: String, val review: YearInReview?, val loaded: Boolean)

class YearInReviewViewModel(savedState: SavedStateHandle, private val container: AppContainer) : ViewModel() {

    /** The year picked with the arrows; null = the one to open on ([YearInReviewBuilder.startYear]). */
    private val picked = savedState.kept<Int?>("year", null)

    val today: StateFlow<LocalDate> = container.today

    val uiState: StateFlow<YearUiState> = combine(
        container.transactionRepository.observeTransactions(),
        container.categoryRepository.observeAll(),
        container.ratesRepository.observeRates(),
        picked,
        container.today,
    ) { transactions, categories, rates, chosen, today ->
        val selected = chosen ?: YearInReviewBuilder.startYear(transactions, today)
        val base = container.preferences.defaultCurrency
        val ratesFromBase = rates
            .filter { it.baseCode.equals(base, ignoreCase = true) }
            .associate { it.quoteCode.uppercase() to it.rate.toDouble() }
        YearUiState(
            year = selected,
            currency = base,
            review = YearInReviewBuilder.build(
                year = selected,
                transactions = transactions,
                categoryNames = categories.associate { it.id to it.name },
                currency = base,
                uncategorized = container.say("transaction_detail_uncategorized", "Uncategorized"),
                toBase = { tx -> CurrencyMath.toBase(tx.amount.toDouble(), tx.currencyCode, base, ratesFromBase) },
                today = today,
            ),
            loaded = true,
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), YearUiState(container.today.value.year, "", null, false))

    /** Shared, live hide-balances flag -- see [AppContainer.hideBalances]. */
    val hideBalances: StateFlow<Boolean> = container.hideBalances

    fun previousYear() = step(-1)

    /** Never past the current year: there is nothing to review yet. */
    fun nextYear() = step(1)

    /** From the last pick, or from the year on screen: two quick taps count twice. */
    private fun step(by: Int) {
        val next = (picked.value ?: uiState.value.takeIf { it.loaded }?.year ?: return) + by
        if (next <= container.today.value.year) picked.value = next
    }
}

@Composable
fun YearInReviewScreen(
    onBack: () -> Unit,
    viewModel: YearInReviewViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val review = state.review
    val hidden by viewModel.hideBalances.collectAsStateWithLifecycle()
    val money = { v: Double -> moneyLabelWhole(v, state.currency, hidden) }
    val say = rememberSay()
    val dates = rememberDateText()
    val today by viewModel.today.collectAsStateWithLifecycle()
    val thisYear = today.year

    MMScaffold(title = stringResource(R.string.monthly_report_year_in_review), onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                IconButton(onClick = viewModel::previousYear) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.cd_previous_year))
                }
                Text(if (state.loaded) state.year.toString() else "", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 12.dp))
                IconButton(onClick = viewModel::nextYear, enabled = state.year < thisYear) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.cd_next_year))
                }
            }
            when {
                !state.loaded -> LoadingState()
                review == null -> EmptyState(
                    title = stringResource(R.string.year_empty_title, state.year.toString()),
                    body = stringResource(R.string.year_empty_body),
                )
                else -> LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "headline") { HeadlineCard(review, money, say) }
                    item(key = "facts") {
                        MMCard {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Fact(stringResource(R.string.merchant_payments), review.transactionCount.toString())
                                review.busiestMonth?.let { Fact(stringResource(R.string.year_busiest_month), dates.monthName(it)) }
                                review.quietestMonth?.let { Fact(stringResource(R.string.year_quietest_month), dates.monthName(it)) }
                                Fact(stringResource(R.string.year_no_spend_days), review.noSpendDays.toString())
                                review.biggestExpense?.let {
                                    Fact(stringResource(R.string.year_biggest_expense), money(it.amount))
                                    Text(
                                        joinText(listOf(it.merchant ?: stringResource(R.string.no_merchant), dates.short(it.date))),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MMTheme.colors.textSecondary,
                                    )
                                }
                            }
                        }
                    }
                    item(key = "months") { MonthsCard(review, money, dates) }
                    if (review.topCategories.isNotEmpty()) {
                        item(key = "categories") { RankedCard(stringResource(R.string.year_top_categories), review.topCategories, money) }
                    }
                    if (review.topMerchants.isNotEmpty()) {
                        item(key = "merchants") { RankedCard(stringResource(R.string.year_top_merchants), review.topMerchants, money) }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeadlineCard(review: YearInReview, money: (Double) -> String, say: Say) {
    MMCard {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.year_in_review_spent), style = MaterialTheme.typography.labelMedium)
            Text(money(review.spent), style = MaterialTheme.typography.headlineMedium)
            review.spendChangePercent?.let { pct ->
                Text(
                    yearComparison(pct, review.year - 1, say, review.comparedToDate),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MMTheme.colors.textSecondary,
                )
            }
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Fact(stringResource(R.string.year_received), money(review.received))
                Fact(stringResource(R.string.year_left_over), money(review.net))
                review.savingsRate?.takeIf { it > 0.0 }?.let {
                    Fact(stringResource(R.string.year_saved_share), "%.0f%%".format(Locale.US, it * 100))
                }
            }
        }
    }
}

/**
 * "12% more than 2025", or "... than at this point in 2025" for a year still running ([toDate]);
 * a change that rounds to nothing says so instead of "0% less".
 */
internal fun yearComparison(percent: Double, previousYear: Int, say: Say, toDate: Boolean = false): String {
    val whole = kotlin.math.abs(percent).roundToInt()
    return when {
        toDate && whole == 0 -> say("year_same_as_to_date", "About the same as at this point in %1\$s", previousYear.toString())
        toDate && percent > 0 -> say("year_more_than_to_date", "%1\$s more than at this point in %2\$s", "$whole%", previousYear.toString())
        toDate -> say("year_less_than_to_date", "%1\$s less than at this point in %2\$s", "$whole%", previousYear.toString())
        whole == 0 -> say("year_same_as", "About the same as %1\$s", previousYear.toString())
        percent > 0 -> say("year_more_than", "%1\$s more than %2\$s", "$whole%", previousYear.toString())
        else -> say("year_less_than", "%1\$s less than %2\$s", "$whole%", previousYear.toString())
    }
}

/** One bar a month, on shared columns so the bars all start and end together. */
@Composable
private fun MonthsCard(review: YearInReview, money: (Double) -> String, dates: DateText) {
    val style = MaterialTheme.typography.bodySmall
    val labels = review.months.map { dates.monthNameShort(it) }
    val values = review.months.map { money(review.monthlySpend[it.value - 1]) }
    val peak = review.monthlySpend.max().coerceAtLeast(1.0)
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    fun widest(texts: List<String>) = with(density) { ((texts.maxOfOrNull { measurer.measure(it, style, maxLines = 1).size.width } ?: 0) + 1).toDp() }
    val labelWidth = widest(labels)
    val valueWidth = widest(values)
    MMCard {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.year_in_review_spending_by_month), style = MaterialTheme.typography.titleSmall)
            review.months.forEachIndexed { i, month ->
                Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                    Text(labels[i], style = style, maxLines = 1, modifier = Modifier.width(labelWidth))
                    MMProgressBar(
                        fraction = progressFraction(review.monthlySpend[month.value - 1], peak),
                        modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                        tone = null,
                    )
                    Text(values[i], style = style, maxLines = 1, textAlign = rowEndAlign(), modifier = Modifier.width(valueWidth))
                }
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun RankedCard(title: String, rows: List<YearInReview.Ranked>, money: (Double) -> String) {
    MMCard {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            rows.forEach { Fact(if (it.count > 0) "${it.name} (${it.count})" else it.name, money(it.amount)) }
        }
    }
}

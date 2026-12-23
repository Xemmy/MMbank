package com.xemmy.mmbank.ui.screens.report

import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.R
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.pluralStringResource
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.account.BalanceHistory
import com.xemmy.mmbank.domain.intelligence.FinancialHealthEngine
import com.xemmy.mmbank.domain.intelligence.NetWorthAggregator
import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.SavingsGoal
import com.xemmy.mmbank.domain.model.Subscription
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.report.MonthlyReport
import com.xemmy.mmbank.domain.report.MonthlyReportBuilder
import com.xemmy.mmbank.domain.report.MonthlyReportHtmlFormatter
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.designsystem.shareLabel
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.theme.MetaLabel
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.stringResource
import java.math.BigDecimal
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import kotlinx.coroutines.flow.flowOn

data class MonthlyReportUiState(
    val month: YearMonth = YearMonth.now(),
    val report: MonthlyReport? = null,
)

class MonthlyReportViewModel(private val container: AppContainer) : ViewModel() {

    private val month = MutableStateFlow(YearMonth.now())
    private val status = MutableStateFlow<String?>(null)

    /**
     * Export feedback, exposed on its own rather than folded into [uiState]:
     * the ledger `combine` below is already at Kotlin's 5-argument limit, and a
     * transient status message has no business re-running report assembly.
     */
    val statusMessage: StateFlow<String?> = status.asStateFlow()

    /** The ledger inputs a report is built from, bundled so the outer combine stays within its arity limit. */
    private data class ReportInputs(
        val transactions: List<Transaction>,
        val accounts: List<Account>,
        val categoryNames: Map<Long, String>,
        val subscriptions: List<Subscription>,
        val goals: List<SavingsGoal>,
        val rates: List<com.xemmy.mmbank.domain.model.ExchangeRate>,
        val history: List<com.xemmy.mmbank.domain.model.ExchangeRateOnDay>,
    )

    private val inputs = combine(
        combine(
            container.transactionRepository.observeTransactions(),
            container.accountRepository.observeActive(),
            container.categoryRepository.observeAll(),
            container.subscriptionRepository.observeActive(),
            container.savingsGoalRepository.observeActive(),
        ) { transactions, accounts, categories, subscriptions, goals ->
            ReportInputs(transactions, accounts, categories.associate { it.id to it.name }, subscriptions, goals, emptyList(), emptyList())
        },
        container.ratesRepository.observeRates(),
        container.ratesRepository.observeHistory(container.preferences.defaultCurrency),
    ) { base, rates, history -> base.copy(rates = rates, history = history) }

    val uiState: StateFlow<MonthlyReportUiState> = combine(inputs, month) { bundle, selectedMonth ->
        val transactions = bundle.transactions
        val accounts = bundle.accounts
        val subscriptions = bundle.subscriptions
        val currency = container.preferences.defaultCurrency
        val zone = ZoneId.systemDefault()

        fun window(target: YearMonth): Pair<Long, Long> {
            val start = target.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val end = target.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
            return start to end
        }

        fun slice(target: YearMonth): List<Transaction> {
            val (start, end) = window(target)
            return transactions.filter { it.timestampMillis in start until end }
        }

        val monthTransactions = slice(selectedMonth)
        // The same formula the Accounts and Home screens use for the current
        // month, so the report's net worth agrees with them -- and a past month
        // is replayed to its own month-end (BalanceHistory.balancesForMonth).
        // This deliberately does NOT filter excludeFromStats: that flag keeps
        // balance corrections and transfer legs out of income/spend analytics
        // (which `income`/`expenses` below still honour), but they are real
        // movements and dropping them here is what used to make this figure
        // disagree with the Accounts screen.
        val todayRates = bundle.rates
            .filter { it.baseCode.equals(currency, ignoreCase = true) }
            .associate { it.quoteCode.uppercase() to it.rate }
        val balanceMap = BalanceHistory.balancesForMonth(
            accounts = accounts,
            transactions = transactions,
            month = selectedMonth,
            thisMonth = YearMonth.now(zone),
            zone = zone,
            baseCurrency = currency,
            todayRates = todayRates,
            history = bundle.history,
        )

        val balances = if (balanceMap == null) {
            emptyList<NetWorthAggregator.AccountBalance>()
        } else {
            com.xemmy.mmbank.domain.account.NetWorthScope.filter(accounts).map { account ->
                NetWorthAggregator.AccountBalance(
                    accountId = account.id,
                    type = account.type,
                    balance = balanceMap.getValue(account.id),
                    currencyCode = account.currencyCode,
                )
            }
        }

        val liquid = balances
            .filter { it.type in LIQUID_TYPES }
            .fold(BigDecimal.ZERO) { acc, it -> acc + it.balance }

        // Same scope as the report headline: one currency, LedgerMath's
        // definition of spent/received. Summing every currency at face value
        // here used to make the health figures disagree with the headline.
        val inCurrency = monthTransactions.filter { it.currencyCode.equals(currency, ignoreCase = true) }
        val income = LedgerMath.incomeExact(inCurrency)
        val expenses = LedgerMath.netSpendExact(inCurrency)

        val report = MonthlyReportBuilder.build(
            monthLabel = selectedMonth.format(MONTH_FORMAT),
            currency = currency,
            monthTransactions = monthTransactions,
            previousMonthTransactions = slice(selectedMonth.minusMonths(1)),
            categoryNames = bundle.categoryNames,
            accountBalances = balances,
            // As things stood that month: one that ended since still belongs in an older report.
            subscriptions = com.xemmy.mmbank.domain.intelligence.SubscriptionTotals.running(
                subscriptions, minOf(System.currentTimeMillis(), window(selectedMonth).second), zone,
            ),
            goals = bundle.goals,
            health = FinancialHealthEngine.calculate(
                FinancialHealthEngine.HealthInputs(
                    periodIncome = income.toDouble(),
                    periodExpenses = expenses.toDouble(),
                    liquidBalance = liquid.toDouble(),
                    averageMonthlyFixedExpenses = container.preferences.fixedMonthlyExpenses,
                )
            ),
        )
        MonthlyReportUiState(month = selectedMonth, report = report)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MonthlyReportUiState())

    fun showPreviousMonth() {
        month.value = month.value.minusMonths(1)
    }

    /** Never advances past the current month — there is nothing to report on yet. */
    fun showNextMonth() {
        if (month.value < YearMonth.now()) month.value = month.value.plusMonths(1)
    }

    /** Suggested filename for the export dialog. */
    fun fileName(): String = "mmbank-${month.value}.html"

    /** [writeText] runs on IO and streams the rendered HTML to the chosen document. */
    fun export(writeText: suspend (String) -> Unit) {
        val report = uiState.value.report ?: return
        viewModelScope.launch {
            runCatching {
                val html = MonthlyReportHtmlFormatter.format(report)
                withContext(Dispatchers.IO) { writeText(html) }
            }.onSuccess {
                status.value = container.say("monthly_report_saved", "Report saved")
            }.onFailure {
                container.recordError("MonthlyReportViewModel.export", it)
                status.value = container.say("vm_export_failed", "Export failed: %1\$s", it.message.orEmpty())
            }
        }
    }

    private companion object {
        /** Cash-equivalent accounts, for the health engine's runway figure. */
        val LIQUID_TYPES = setOf(AccountType.CHECKING, AccountType.SAVINGS, AccountType.CASH)
        val MONTH_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
    }
}

/**
 * A month's statement: headline figures with month-over-month deltas, the
 * asset/liability split, where the money went, subscriptions and health
 * metrics — exportable as a self-contained HTML file that opens in any browser
 * (and prints to PDF from there).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthlyReportScreen(
    onBack: () -> Unit,
    onOpenYear: () -> Unit = {},
    viewModel: MonthlyReportViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri != null) {
            viewModel.export { html ->
                context.contentResolver.openOutputStream(uri)?.use { it.write(html.toByteArray(Charsets.UTF_8)) }
                    ?: error("Couldn't open the selected file")
            }
        }
    }

    MMScaffold(
        title = stringResource(R.string.insights_monthly_report),
        onBack = onBack,
    ) { padding ->
        val report = state.report
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "month_picker") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = viewModel::showPreviousMonth) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.cd_previous_month))
                    }
                    Text(
                        rememberDateText().month(state.month),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MMTheme.colors.textPrimary,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                    )
                    IconButton(
                        onClick = viewModel::showNextMonth,
                        enabled = state.month < YearMonth.now(),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.cd_next_month))
                    }
                }
            }

            if (report == null || report.transactionCount == 0) {
                item(key = "empty") {
                    Text(
                        stringResource(R.string.monthly_report_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                item(key = "summary") { SummaryCard(report) }
                report.netWorth?.let { netWorth ->
                    item(key = "net_worth") {
                        SectionCard(stringResource(R.string.insights_net_worth)) {
                            AmountRow(stringResource(R.string.monthly_report_assets), netWorth.debitTotal, report.currency)
                            AmountRow(stringResource(R.string.monthly_report_liabilities), netWorth.creditTotal, report.currency)
                            AmountRow(stringResource(R.string.insights_net_worth), netWorth.netWorth, report.currency, strong = true)
                        }
                    }
                }
                if (report.topCategories.isNotEmpty()) {
                    item(key = "categories") {
                        SectionCard(stringResource(R.string.monthly_report_where_it_went)) {
                            report.topCategories.forEach { line ->
                                AmountRow(
                                    joinText(listOf(if (line.name == "Uncategorized") stringResource(R.string.transaction_detail_uncategorized) else line.name, shareLabel((line.shareOfSpend * 100).roundToInt(), line.amount.toDouble()))),
                                    line.amount,
                                    report.currency,
                                )
                            }
                        }
                    }
                }
                if (report.topMerchants.isNotEmpty()) {
                    item(key = "merchants") {
                        SectionCard(stringResource(R.string.year_top_merchants)) {
                            report.topMerchants.forEach { line ->
                                AmountRow(joinText(listOf(line.name, "×${line.transactionCount}")), line.amount, report.currency)
                            }
                        }
                    }
                }
                if (report.subscriptions.isNotEmpty()) {
                    item(key = "subscriptions") {
                        SectionCard(stringResource(R.string.plan_entry_subscriptions)) {
                            report.subscriptions.forEach { subscription ->
                                AmountRow(
                                    subscription.merchant,
                                    subscription.averageAmount,
                                    subscription.currencyCode,
                                )
                            }
                            AmountRow(
                                stringResource(R.string.monthly_report_monthly_equivalent),
                                report.subscriptionMonthlyTotal,
                                report.currency,
                                strong = true,
                            )
                        }
                    }
                }

                item(key = "export") {
                    FilledTonalButton(
                        onClick = { exportLauncher.launch(viewModel.fileName()) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.monthly_report_export_as_html))
                    }
                }
            }

            item(key = "year") {
                MMOutlinedButton(onClick = onOpenYear, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.monthly_report_year_in_review))
                }
            }

            statusMessage?.let { message ->
                item(key = "status") {
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(report: MonthlyReport) {
    MMCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AmountRow(stringResource(R.string.insights_income), report.income, report.currency, delta = report.incomeDelta, higherIsBetter = true)
            AmountRow(stringResource(R.string.year_in_review_spent), report.spent, report.currency, delta = report.spentDelta, higherIsBetter = false)
            AmountRow(stringResource(R.string.insights_net), report.net, report.currency, strong = true)
            MetaLabel(pluralStringResource(R.plurals.transactions_count, report.transactionCount, report.transactionCount))
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    MMCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MetaLabel(title)
            Spacer(Modifier.height(2.dp))
            content()
        }
    }
}

@Composable
private fun AmountRow(
    label: String,
    amount: BigDecimal,
    currency: String,
    strong: Boolean = false,
    delta: BigDecimal? = null,
    higherIsBetter: Boolean = true,
) {
    val hidden = LocalHideBalances.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MMSpacing.md)) {
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal,
                color = MMTheme.colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            // A delta only means something with a direction: more income is
            // good, more spend is not.
            delta?.takeIf { it.signum() != 0 }?.let { change ->
                val up = change.signum() > 0
                val good = up == higherIsBetter
                Text(
                    stringResource(if (up) R.string.monthly_report_more else R.string.monthly_report_less, moneyLabel(change.abs(), currency, hidden)),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (good) MMTheme.colors.moneyIn else MMTheme.colors.danger,
                )
            }
        }
        Text(
            moneyLabel(amount, currency, hidden),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal,
            color = MMTheme.colors.textPrimary,
        )
    }
}

package com.xemmy.mmbank.ui.screens.report

import androidx.lifecycle.SavedStateHandle
import com.xemmy.mmbank.ui.screens.settings.rememberMessageSnackbar
import androidx.compose.material3.SnackbarHost
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.R
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.util.awaitReady
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.kept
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.xemmy.mmbank.domain.account.RateHistory
import com.xemmy.mmbank.domain.budget.CategoryBudgetCalculator
import com.xemmy.mmbank.domain.filter.DateWindow
import com.xemmy.mmbank.domain.intelligence.FinancialHealthEngine
import com.xemmy.mmbank.domain.intelligence.NetWorthAggregator
import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.domain.ledger.PeriodComparison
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
import com.xemmy.mmbank.ui.navigation.Routes
import com.xemmy.mmbank.util.replaceDocument
import java.time.LocalDate
import kotlinx.coroutines.flow.flowOn

data class MonthlyReportUiState(
    val month: YearMonth = YearMonth.now(),
    val report: MonthlyReport? = null,
)

class MonthlyReportViewModel(savedState: SavedStateHandle, private val container: AppContainer) : ViewModel() {

    private val month = savedState.kept("month", YearMonth.from(container.today.value))
    private val status = MutableStateFlow<String?>(null)

    /**
     * Export feedback, exposed on its own rather than folded into [uiState]:
     * the ledger `combine` below is already at Kotlin's 5-argument limit, and a
     * transient status message has no business re-running report assembly.
     */
    val statusMessage: StateFlow<String?> = status.asStateFlow()

    val today: StateFlow<LocalDate> = container.today

    fun clearStatus() {
        status.value = null
    }

    /** The ledger inputs a report is built from, bundled so the outer combine stays within its arity limit. */
    private data class ReportInputs(
        val transactions: List<Transaction>,
        val accounts: List<Account>,
        val categoryNames: Map<Long, String>,
        val subscriptions: List<Subscription>,
        val goals: List<SavingsGoal>,
        val rates: List<com.xemmy.mmbank.domain.model.ExchangeRate>,
        val history: List<com.xemmy.mmbank.domain.model.ExchangeRateOnDay>,
        val hasCrypto: Boolean = false,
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
        container.ratesRepository.observeHistory(),
        container.portfolioRepository.observeBalances(),
        container.portfolioRepository.observeWallets(),
    ) { base, rates, history, coins, wallets ->
        val worthSomething = coins.any { (it.valueUsd?.signum() ?: 0) != 0 } || wallets.any { (it.valueUsd?.signum() ?: 0) != 0 }
        base.copy(rates = rates, history = history, hasCrypto = worthSomething && !container.preferences.excludeCryptoFromTotal)
    }

    val uiState: StateFlow<MonthlyReportUiState> = combine(inputs, month, container.today) { bundle, selectedMonth, today ->
        val transactions = bundle.transactions
        val accounts = bundle.accounts
        val subscriptions = bundle.subscriptions
        val currency = container.preferences.defaultCurrency
        val zone = ZoneId.systemDefault()

        val window = DateWindow(selectedMonth.atDay(1), selectedMonth.atEndOfMonth())

        fun slice(target: DateWindow): List<Transaction> {
            val range = target.millis(zone)
            return transactions.filter { it.timestampMillis in range }
        }

        val monthTransactions = slice(window)
        val thisMonth = YearMonth.from(today)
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
            thisMonth = thisMonth,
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

        // Payments at today's rates, like on Insights; a past month's balances at that month's.
        val convert = CategoryBudgetCalculator.converter(currency, todayRates)
        val convertBalance = CategoryBudgetCalculator.converter(
            currency,
            RateHistory.overlay(
                todayRates,
                RateHistory.forBase(bundle.history, currency),
                selectedMonth.atEndOfMonth().takeIf { selectedMonth < thisMonth },
            ),
        )

        val liquid = balances
            .filter { it.type in LIQUID_TYPES }
            .mapNotNull { MonthlyReportBuilder.inCurrency(it, currency, convertBalance) }
            .fold(BigDecimal.ZERO) { acc, it -> acc + it.balance }

        // The very rows behind the report's headline, so the health figures can't disagree with it.
        val counted = MonthlyReportBuilder.counted(monthTransactions, currency, convert)
        val income = LedgerMath.incomeExact(counted)
        val expenses = LedgerMath.netSpendExact(counted)

        val report = MonthlyReportBuilder.build(
            monthLabel = selectedMonth.format(MONTH_FORMAT),
            currency = currency,
            monthTransactions = monthTransactions,
            // A month still running is compared with the same days of the one before.
            previousMonthTransactions = slice(PeriodComparison.previousWindow(window, today)),
            comparedToDate = PeriodComparison.inProgress(window, today),
            convert = convert,
            convertBalance = convertBalance,
            categoryNames = bundle.categoryNames,
            accountBalances = balances,
            // As things stood that month: one that ended since still belongs in an older report.
            subscriptions = com.xemmy.mmbank.domain.intelligence.SubscriptionTotals.running(
                subscriptions, minOf(System.currentTimeMillis(), window.millis(zone).last + 1), zone,
            ),
            goals = bundle.goals,
            hasCrypto = bundle.hasCrypto,
            health = FinancialHealthEngine.calculate(
                FinancialHealthEngine.HealthInputs(
                    periodIncome = income.toDouble(),
                    periodExpenses = expenses.toDouble(),
                    liquidBalance = liquid.toDouble(),
                    averageMonthlyFixedExpenses = container.shownPreferences.fixedMonthlyExpenses,
                )
            ),
        )
        MonthlyReportUiState(month = selectedMonth, report = report)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MonthlyReportUiState())

    /** The month the page was opened for ([Routes.monthlyReport]). */
    fun openMonth(target: YearMonth) {
        month.value = target
    }

    fun showPreviousMonth() {
        month.value = month.value.minusMonths(1)
    }

    /** Never advances past the current month — there is nothing to report on yet. */
    fun showNextMonth() {
        if (month.value < YearMonth.from(container.today.value)) month.value = month.value.plusMonths(1)
    }

    /** Suggested filename for the export dialog. */
    fun fileName(): String = "mmbank-${month.value}.html"

    /** [writeText] runs on IO and streams the rendered HTML to the chosen document. */
    fun export(writeText: suspend (String) -> Unit) {
        val started = container.pageWork.start("MonthlyReportViewModel.export", viewModelScope, { status.value = it }, failed = container::exportFailed) {
            // The page may have come back only now: Android can close the app while a file is chosen.
            val report = uiState.awaitReady { it.report != null && it.month == month.value }?.report
                ?: return@start container.say("action_failed", "That didn't work. Please try again.")
            withContext(Dispatchers.IO) { writeText(MonthlyReportHtmlFormatter.format(report)) }
            container.say("monthly_report_saved", "Report saved")
        }
        if (!started) status.value = container.stillBusy()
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
    /** Opens on this month ("2026-12"); empty = the running one. */
    initialMonth: String = "",
    viewModel: MonthlyReportViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val today by viewModel.today.collectAsStateWithLifecycle()
    // Once per visit: turning the page to another month and coming back keeps that month.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!opened) Routes.reportMonth(initialMonth, YearMonth.from(today))?.let(viewModel::openMonth)
        opened = true
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val cantOpen = stringResource(R.string.backup_cant_open_file)

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri != null) {
            viewModel.export { html ->
                if (!context.contentResolver.replaceDocument(uri, html.toByteArray(Charsets.UTF_8))) error(cantOpen)
            }
        }
    }

    MMScaffold(
        title = stringResource(R.string.insights_monthly_report),
        onBack = onBack,
        snackbarHost = { SnackbarHost(rememberMessageSnackbar(statusMessage, viewModel::clearStatus)) },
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
                        enabled = state.month < YearMonth.from(today),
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
                if (report != null && report.notCounted.isNotEmpty()) item(key = "not_counted") { NotCounted(report) }
            } else {
                item(key = "summary") { SummaryCard(report) }
                if (report.notCounted.isNotEmpty()) item(key = "not_counted") { NotCounted(report) }
                report.netWorth?.let { netWorth ->
                    item(key = "net_worth") {
                        SectionCard(stringResource(R.string.insights_net_worth)) {
                            AmountRow(stringResource(R.string.monthly_report_assets), netWorth.debitTotal, report.currency)
                            AmountRow(stringResource(R.string.monthly_report_liabilities), netWorth.creditTotal, report.currency)
                            AmountRow(stringResource(R.string.insights_net_worth), netWorth.netWorth, report.currency, strong = true)
                            if (report.cryptoLeftOut) {
                                Text(
                                    stringResource(R.string.monthly_report_crypto_left_out),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MMTheme.colors.textSecondary,
                                )
                            }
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
        }
    }
}

@Composable
private fun SummaryCard(report: MonthlyReport) {
    MMCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AmountRow(stringResource(R.string.insights_income), report.income, report.currency, delta = report.incomeDelta, higherIsBetter = true, comparedToDate = report.comparedToDate)
            AmountRow(stringResource(R.string.year_in_review_spent), report.spent, report.currency, delta = report.spentDelta, higherIsBetter = false, comparedToDate = report.comparedToDate)
            AmountRow(stringResource(R.string.insights_net), report.net, report.currency, strong = true)
            MetaLabel(pluralStringResource(R.plurals.transactions_count, report.transactionCount, report.transactionCount))
        }
    }
}

/** The currencies with no exchange rate, which the figures leave out. */
@Composable
private fun NotCounted(report: MonthlyReport) {
    Text(
        stringResource(R.string.copilot_a_not_counted, joinText(report.notCounted, ", ")),
        style = MaterialTheme.typography.bodySmall,
        color = MMTheme.colors.textSecondary,
    )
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
    /** [delta] is against the same days of last month, not all of it. */
    comparedToDate: Boolean = false,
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
                val sentence = when {
                    comparedToDate -> if (up) R.string.monthly_report_more_to_date else R.string.monthly_report_less_to_date
                    else -> if (up) R.string.monthly_report_more else R.string.monthly_report_less
                }
                Text(
                    stringResource(sentence, moneyLabel(change.abs(), currency, hidden)),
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

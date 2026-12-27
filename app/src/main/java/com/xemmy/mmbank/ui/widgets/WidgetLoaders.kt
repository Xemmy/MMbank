package com.xemmy.mmbank.ui.widgets

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.annotation.StringRes
import androidx.glance.appwidget.updateAll
import com.xemmy.mmbank.R
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.budget.BudgetListBuilder
import com.xemmy.mmbank.domain.budget.CategoryBudgetCalculator
import com.xemmy.mmbank.domain.budget.DailyBudgetPacing
import com.xemmy.mmbank.domain.filter.PeriodUnit
import com.xemmy.mmbank.domain.filter.PeriodWindow
import com.xemmy.mmbank.domain.report.PeriodBreakdownBuilder
import com.xemmy.mmbank.domain.widget.BalanceWidgetData
import com.xemmy.mmbank.domain.widget.BudgetsWidgetData
import com.xemmy.mmbank.domain.widget.DailyWidgetData
import com.xemmy.mmbank.domain.widget.SpendingWidgetData
import com.xemmy.mmbank.domain.widget.WidgetData
import com.xemmy.mmbank.domain.widget.WidgetGate
import com.xemmy.mmbank.domain.widget.WidgetState
import com.xemmy.mmbank.ui.screens.dashboard.computeCryptoPresentation
import com.xemmy.mmbank.ui.screens.dashboard.fiatNetWorthAt
import com.xemmy.mmbank.ui.util.CurrencyMath
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

internal fun isLocked(container: AppContainer) = container.appLock.isEffectivelyLocked()

/** Today against the monthly budget ([DailyBudgetPacing]), and how many payments have no category yet. */
internal suspend fun loadDailyWidget(container: AppContainer): WidgetState<DailyWidgetData> {
    val locked = isLocked(container)
    val hidden = container.hideBalances.value
    // Never read the ledger for a widget that will not show it.
    if (locked || hidden) return WidgetGate.decide<DailyWidgetData>(locked, hidden, null)
    val base = container.preferences.defaultCurrency
    val zone = ZoneId.systemDefault()
    val daily = DailyBudgetPacing.measure(
        transactions = container.transactionRepository.observeTransactions().first(),
        monthlyBudget = BigDecimal.valueOf(container.monthlySpendBudget.value),
        fixedExpenses = BigDecimal.valueOf(container.shownPreferences.fixedMonthlyExpenses),
        convert = CategoryBudgetCalculator.converter(base, ratesOf(container, base)),
        today = LocalDate.now(zone),
        zone = zone,
    )
    val data = daily?.let { DailyWidgetData.of(it, base, container.transactionRepository.observeUncategorizedCount().first()) }
    return WidgetGate.decide(false, false, data)
}

/** Quote units per one [base], for today. */
private suspend fun ratesOf(container: AppContainer, base: String): Map<String, BigDecimal> =
    container.ratesRepository.observeRates().first()
        .filter { it.baseCode.equals(base, ignoreCase = true) }
        .associate { it.quoteCode.uppercase() to it.rate }

/** Net worth as Home shows it, crypto included, and what the accounts did over 30 days (crypto has no history). */
internal suspend fun loadBalanceWidget(container: AppContainer): WidgetState<BalanceWidgetData> {
    val locked = isLocked(container)
    val hidden = container.hideBalances.value
    if (locked || hidden) return WidgetGate.decide<BalanceWidgetData>(locked, hidden, null)
    val base = container.preferences.defaultCurrency
    val todayRates = ratesOf(container, base)
    val crypto = computeCryptoPresentation(
        assets = container.portfolioRepository.observeBalances().first(),
        wallets = container.portfolioRepository.observeWallets().first(),
        hideZeroBalances = false,
        hideCryptoBalance = false,
        excludeCryptoFromTotal = container.preferences.excludeCryptoFromTotal,
        baseCurrency = base,
        ratesFromBase = todayRates.mapValues { it.value.toDouble() },
        minVisibleUsd = 0.0,
    )
    val accounts = container.accountRepository.observeActive().first()
    if (accounts.isEmpty() && (crypto.cryptoInBase ?: 0.0) == 0.0) return WidgetGate.decide<BalanceWidgetData>(false, false, null)
    val transactions = container.transactionRepository.observeTransactions().first()
    val zone = ZoneId.systemDefault()
    val excludeCards = container.preferences.excludeCreditCardFromTotal
    val exchangeAdded = crypto.addsToTotal
    val (now, unconverted) = fiatNetWorthAt(accounts, transactions, Long.MAX_VALUE, todayRates, base, excludeCards, exchangeAdded)
    val thirtyAgo = LocalDate.now(zone).minusDays(30).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
    val before = fiatNetWorthAt(accounts, transactions, thirtyAgo, todayRates, base, excludeCards, exchangeAdded).first
    return WidgetGate.decide(
        false,
        false,
        BalanceWidgetData(
            netWorth = now + (crypto.cryptoInBase ?: 0.0),
            change30d = now - before,
            currency = base,
            approximate = unconverted || crypto.hasUnconvertedCrypto,
        ),
    )
}

internal suspend fun loadSpendingWidget(container: AppContainer): WidgetState<SpendingWidgetData> {
    val locked = isLocked(container)
    val hidden = container.hideBalances.value
    if (locked || hidden) return WidgetGate.decide<SpendingWidgetData>(locked, hidden, null)
    val base = container.preferences.defaultCurrency
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val rates = ratesOf(container, base).mapValues { it.value.toDouble() }
    val breakdown = PeriodBreakdownBuilder.build(
        transactions = container.transactionRepository.observeTransactions().first(),
        categories = container.categoryRepository.observeAll().first(),
        period = PeriodWindow.of(PeriodUnit.MONTH, today),
        today = today,
        zone = zone,
    ) { tx -> CurrencyMath.toBase(tx.amount.toDouble(), tx.currencyCode, base, rates) }
    val data = SpendingWidgetData(breakdown.spendTotal, WidgetData.topCategories(breakdown.spending), base)
    return WidgetGate.decide(false, false, data) { it.isEmpty }
}

internal suspend fun loadBudgetsWidget(container: AppContainer): WidgetState<BudgetsWidgetData> {
    val locked = isLocked(container)
    val hidden = container.hideBalances.value
    if (locked || hidden) return WidgetGate.decide<BudgetsWidgetData>(locked, hidden, null)
    val base = container.preferences.defaultCurrency
    val zone = ZoneId.systemDefault()
    val rows = BudgetListBuilder.build(
        categories = container.categoryRepository.observeAll().first(),
        transactions = container.transactionRepository.observeTransactions().first(),
        baseCurrency = base,
        convert = CategoryBudgetCalculator.converter(base, ratesOf(container, base)),
        today = LocalDate.now(zone),
        zone = zone,
        rollover = container.preferences.budgetRollover,
    )
    val data = BudgetsWidgetData(WidgetData.budgetLines(rows), base)
    return WidgetGate.decide(false, false, data) { it.lines.isEmpty() }
}

/** Redraws every MMbank widget; called when the ledger or a display setting changes. */
object WidgetRefresher {
    private val _refreshes = MutableStateFlow(0)

    /** Counts refreshes, so a widget whose Glance session is still alive reloads too (see [provideGated]). */
    internal val refreshes: StateFlow<Int> = _refreshes.asStateFlow()

    suspend fun refreshAll(context: Context) {
        _refreshes.update { it + 1 }
        runCatching { DailyBudgetWidget().updateAll(context) }
        runCatching { BalanceWidget().updateAll(context) }
        runCatching { SpendingWidget().updateAll(context) }
        runCatching { BudgetsWidget().updateAll(context) }
    }

    /** The widgets the user can pin, in the order Settings lists them. */
    enum class Pinnable(@StringRes val titleRes: Int, val receiver: Class<*>) {
        DAILY(R.string.widget_title_daily, DailyBudgetWidgetReceiver::class.java),
        BALANCE(R.string.widget_title_net_worth, BalanceWidgetReceiver::class.java),
        SPENDING(R.string.widget_title_spent_month, SpendingWidgetReceiver::class.java),
        BUDGETS(R.string.widget_title_budgets, BudgetsWidgetReceiver::class.java),
    }

    /** Asks the launcher to pin [widget]; false when the launcher cannot (the user adds it by hand). */
    fun requestPin(context: Context, widget: Pinnable): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false
        return manager.requestPinAppWidget(ComponentName(context, widget.receiver), null, null)
    }
}

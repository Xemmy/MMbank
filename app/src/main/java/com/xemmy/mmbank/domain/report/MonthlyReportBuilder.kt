package com.xemmy.mmbank.domain.report

import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.domain.intelligence.NetWorthAggregator
import com.xemmy.mmbank.domain.model.FinancialHealthMetrics
import com.xemmy.mmbank.domain.model.SavingsGoal
import com.xemmy.mmbank.domain.model.Subscription
import com.xemmy.mmbank.domain.model.Transaction
import java.math.BigDecimal

/** One category's share of a month's spend. */
data class ReportCategoryLine(
    val name: String,
    val amount: BigDecimal,
    /** 0.0-1.0 of the month's total spend. */
    val shareOfSpend: Double,
)

/** One merchant's share of a month's spend. */
data class ReportMerchantLine(val name: String, val amount: BigDecimal, val transactionCount: Int)

/**
 * Everything a month's statement shows. Assembled once, then rendered — the
 * formatter never recomputes anything.
 */
data class MonthlyReport(
    val monthLabel: String,
    val currency: String,
    val income: BigDecimal,
    val spent: BigDecimal,
    val net: BigDecimal,
    /** Change vs the previous month; null when there's no previous month to compare against. */
    val incomeDelta: BigDecimal?,
    val spentDelta: BigDecimal?,
    val transactionCount: Int,
    val netWorth: NetWorthAggregator.NetWorthBreakdown?,
    val topCategories: List<ReportCategoryLine>,
    val topMerchants: List<ReportMerchantLine>,
    val subscriptions: List<Subscription>,
    /** Monthly-equivalent cost of every active subscription. */
    val subscriptionMonthlyTotal: BigDecimal,
    val goals: List<SavingsGoal>,
    val health: FinancialHealthMetrics?,
    /** The month is still running, so the changes are against the same days of the month before, not all of it. */
    val comparedToDate: Boolean = false,
    /** Currencies with payments, balances or subscriptions the report leaves out for want of an exchange rate. */
    val notCounted: List<String> = emptyList(),
    /** There is crypto that Home counts in the net worth and [netWorth] can't: no history of its value is kept. */
    val cryptoLeftOut: Boolean = false,
)

/**
 * Assembles a month's statement from data the caller has already loaded.
 *
 * Pure and top-level, so the whole shape of a report is JVM-testable without a
 * database, a clock or a renderer — the same stance as
 * [com.xemmy.mmbank.domain.budget.CategoryBudgetCalculator] and
 * [com.xemmy.mmbank.domain.notify.PaymentReminders].
 *
 * Every figure is in one [currency]. Money in another one is converted first, like on every other
 * page; without an exchange rate it is left out and named in [MonthlyReport.notCounted], never
 * added at face value.
 */
object MonthlyReportBuilder {

    private const val TOP_N = 8

    fun build(
        monthLabel: String,
        currency: String,
        monthTransactions: List<Transaction>,
        previousMonthTransactions: List<Transaction> = emptyList(),
        categoryNames: Map<Long, String> = emptyMap(),
        accountBalances: List<NetWorthAggregator.AccountBalance> = emptyList(),
        subscriptions: List<Subscription> = emptyList(),
        goals: List<SavingsGoal> = emptyList(),
        health: FinancialHealthMetrics? = null,
        /** An amount in a currency code, in [currency]; null when there is no rate for it. */
        convert: (String, BigDecimal) -> BigDecimal? = sameCurrencyOnly(currency),
        /** [convert] for the balances: a past month's are valued at that month's rates. */
        convertBalance: (String, BigDecimal) -> BigDecimal? = convert,
        comparedToDate: Boolean = false,
        /** Crypto worth something that the user counts in the total. */
        hasCrypto: Boolean = false,
    ): MonthlyReport {
        val current = counted(monthTransactions, currency, convert)
        val previous = counted(previousMonthTransactions, currency, convert)
        val balances = accountBalances.mapNotNull { row -> inCurrency(row, currency, convertBalance) }

        val income = LedgerMath.incomeExact(current)
        val spent = LedgerMath.netSpendExact(current)
        val hasPrevious = previous.isNotEmpty()

        // Filtered once and shared, so the rendered list and the "monthly
        // equivalent" total underneath it can never disagree about what's in
        // scope: one that can't be converted is in neither.
        val running = subscriptions.filter { !it.dismissed && it.endedAtMillis == null }
        val activeSubscriptions = running
            .filter { convert(it.currencyCode, it.averageAmount) != null }
            .sortedBy { it.nextDueDateMillis }

        val notCounted = (
            monthTransactions.filter { LedgerMath.effect(it) != LedgerMath.Effect.NONE && convert(it.currencyCode, it.amount) == null }
                .map { it.currencyCode } +
                accountBalances.filter { it.balance.signum() != 0 && inCurrency(it, currency, convertBalance) == null }.mapNotNull { it.currencyCode } +
                (running - activeSubscriptions.toSet()).map { it.currencyCode }
            ).map { it.uppercase() }.distinct().sorted()

        val netWorth = balances.takeIf { it.isNotEmpty() }?.let(NetWorthAggregator::aggregate)

        return MonthlyReport(
            monthLabel = monthLabel,
            currency = currency,
            income = income,
            spent = spent,
            net = income - spent,
            incomeDelta = if (hasPrevious) income - LedgerMath.incomeExact(previous) else null,
            spentDelta = if (hasPrevious) spent - LedgerMath.netSpendExact(previous) else null,
            transactionCount = current.size,
            netWorth = netWorth,
            topCategories = topCategories(current, categoryNames, spent),
            topMerchants = topMerchants(current),
            subscriptions = activeSubscriptions,
            subscriptionMonthlyTotal = subscriptionMonthlyTotal(activeSubscriptions, convert),
            goals = goals.filter { !it.archived },
            health = health,
            comparedToDate = comparedToDate,
            notCounted = notCounted,
            cryptoLeftOut = hasCrypto && netWorth != null,
        )
    }

    /** Without exchange rates only money already in [currency] counts. */
    fun sameCurrencyOnly(currency: String): (String, BigDecimal) -> BigDecimal? =
        { code, amount -> amount.takeIf { code.equals(currency, ignoreCase = true) } }

    /**
     * Spending, refunds and income restated in [currency] -- exactly the rows
     * [LedgerMath] counts, so the statement agrees with every other total in
     * the app. Transfers, card payments, cashback, balance corrections,
     * anything the user hid and money with no exchange rate are left out.
     */
    fun counted(
        rows: List<Transaction>,
        currency: String,
        convert: (String, BigDecimal) -> BigDecimal?,
    ): List<Transaction> = rows.mapNotNull { tx ->
        if (LedgerMath.effect(tx) == LedgerMath.Effect.NONE) return@mapNotNull null
        val amount = convert(tx.currencyCode, tx.amount) ?: return@mapNotNull null
        if (tx.currencyCode == currency) tx else tx.copy(amount = amount, currencyCode = currency)
    }

    /** [row] in [currency]; null when there is no rate for it. A row without a currency is taken as it is. */
    fun inCurrency(
        row: NetWorthAggregator.AccountBalance,
        currency: String,
        convert: (String, BigDecimal) -> BigDecimal?,
    ): NetWorthAggregator.AccountBalance? {
        val code = row.currencyCode ?: return row
        return convert(code, row.balance)?.let { row.copy(balance = it, currencyCode = currency) }
    }

    private fun topCategories(
        transactions: List<Transaction>,
        categoryNames: Map<Long, String>,
        totalSpend: BigDecimal,
    ): List<ReportCategoryLine> {
        val sums = mutableMapOf<String, BigDecimal>()
        transactions
            .filter { LedgerMath.affectsSpend(it) }
            .forEach { tx ->
                // Uncategorized spend is shown rather than dropped -- a report
                // whose category rows don't add up to the headline is worse
                // than one that admits what hasn't been filed yet. Refunds net
                // against their category.
                val name = tx.categoryId?.let { categoryNames[it] } ?: "Uncategorized"
                sums[name] = (sums[name] ?: BigDecimal.ZERO) + LedgerMath.spendDelta(tx)
            }
        return sums.entries
            .filter { it.value.signum() > 0 }
            .sortedByDescending { it.value }
            .take(TOP_N)
            .map { (name, amount) ->
                ReportCategoryLine(
                    name = name,
                    amount = amount,
                    shareOfSpend = if (totalSpend.signum() > 0) {
                        amount.toDouble() / totalSpend.toDouble()
                    } else {
                        0.0
                    },
                )
            }
    }

    private fun topMerchants(transactions: List<Transaction>): List<ReportMerchantLine> {
        val sums = mutableMapOf<String, Pair<BigDecimal, Int>>()
        transactions
            .filter { LedgerMath.isSpend(it) }
            .forEach { tx ->
                val name = tx.merchant?.trim()?.takeIf { it.isNotBlank() } ?: return@forEach
                val (amount, count) = sums[name] ?: (BigDecimal.ZERO to 0)
                sums[name] = (amount + tx.amount) to (count + 1)
            }
        return sums.entries
            .sortedByDescending { it.value.first }
            .take(TOP_N)
            .map { (name, pair) -> ReportMerchantLine(name, pair.first, pair.second) }
    }

    /**
     * Normalizes each cadence to a monthly figure with
     * [com.xemmy.mmbank.domain.intelligence.SubscriptionTotals.monthly]: month-based
     * cadences exactly (quarterly / 3), weekly ones as 365/7 charges over 12 months,
     * times the row's parallel lines, converted with [convert].
     *
     * Takes the already-scoped list from [build] rather than re-filtering, so
     * there is one definition of "in this report" instead of two.
     */
    private fun subscriptionMonthlyTotal(
        subscriptions: List<Subscription>,
        convert: (String, BigDecimal) -> BigDecimal?,
    ): BigDecimal =
        // The same per-month figure as the Subscriptions screen, parallel lines included.
        subscriptions.fold(BigDecimal.ZERO) { acc, subscription ->
            val monthly = com.xemmy.mmbank.domain.intelligence.SubscriptionTotals.monthly(subscription)
            acc + (convert(subscription.currencyCode, monthly) ?: BigDecimal.ZERO)
        }
}

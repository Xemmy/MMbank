package com.xemmy.mmbank.ui.screens.dashboard

import androidx.compose.ui.graphics.Color
import com.xemmy.mmbank.domain.filter.DateWindow
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.AssetBalance
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.ExchangeRate
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.model.WalletBalance
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [computeDashboardStats] is the analytics core behind the Dashboard tab.
 * Rows flagged [Transaction.excludeFromStats] (balance corrections, refund
 * adjustments) must vanish from every aggregate by default, and count again
 * when the "raw ledger" toggle asks for unfiltered figures.
 */
class DashboardViewModelTest {

    private val zone = ZoneId.of("UTC")
    private val thisMonth = YearMonth.of(2026, 6)
    private val noRates = emptyList<ExchangeRate>()

    private val groceries = Category(id = 1, name = "Groceries", icon = "🛒", colorHex = "#4CAF50")
    private val dining = Category(id = 2, name = "Dining", icon = "🍽️", colorHex = "#FF7043")
    private val transport = Category(id = 3, name = "Transport", icon = "🚕", colorHex = "#29B6F6")
    private val shopping = Category(id = 4, name = "Shopping", icon = "🛍️", colorHex = "#FFCA28")
    private val fuel = Category(id = 5, name = "Fuel", icon = "⛽", colorHex = "#AB47BC")
    private val entertainment = Category(id = 6, name = "Entertainment", icon = "🎬", colorHex = "#EC407A")
    private val transfers = Category(id = 7, name = "Transfers", icon = "🔁", colorHex = "#26A69A")
    private val uncategorized = Category(id = 8, name = "Uncategorized", icon = "🏷️", colorHex = "#78909C")
    private val allCategories =
        listOf(groceries, dining, transport, shopping, fuel, entertainment, transfers, uncategorized)

    private fun tx(
        amount: String,
        direction: TransactionDirection,
        excluded: Boolean = false,
        categoryId: Long? = null,
        person: String? = null,
        month: YearMonth = thisMonth,
    ) = Transaction(
        amount = BigDecimal(amount),
        currencyCode = "AED",
        direction = direction,
        source = TransactionSource.MANUAL,
        timestampMillis = month.atDay(15).atStartOfDay(zone).toInstant().toEpochMilli(),
        categoryId = categoryId,
        person = person,
        excludeFromStats = excluded,
    )

    private fun stats(transactions: List<Transaction>, includeExcluded: Boolean) =
        computeDashboardStats(
            transactions = transactions,
            rates = noRates,
            baseCurrency = "AED",
            categories = allCategories,
            includeExcluded = includeExcluded,
            zone = zone,
            thisMonth = thisMonth,
        )

    // A mixed month: real income + spend, plus a flagged balance-correction
    // credit and a flagged refund-adjustment debit that must not skew stats.
    private val mixed = listOf(
        tx("1000.00", TransactionDirection.CREDIT),
        tx("200.00", TransactionDirection.DEBIT, categoryId = groceries.id),
        tx("50.00", TransactionDirection.DEBIT, categoryId = dining.id),
        tx("500.00", TransactionDirection.CREDIT, excluded = true),
        tx("75.00", TransactionDirection.DEBIT, excluded = true, categoryId = transfers.id),
    )

    @Test
    fun `toggle off - flagged rows are omitted from income, spend and net`() {
        val month = stats(mixed, includeExcluded = false).monthly.last()
        assertEquals(1000.0, month.income, 1e-9)
        assertEquals(250.0, month.spend, 1e-9)
        assertEquals(750.0, month.income - month.spend, 1e-9)
    }

    @Test
    fun `toggle on - flagged rows are counted in income, spend and net`() {
        val month = stats(mixed, includeExcluded = true).monthly.last()
        assertEquals(1500.0, month.income, 1e-9)
        assertEquals(325.0, month.spend, 1e-9)
        assertEquals(1175.0, month.income - month.spend, 1e-9)
    }

    @Test
    fun `toggle off - a flagged transaction's category contributes nothing`() {
        val spends = stats(mixed, includeExcluded = false).categorySpends
        assertNull(spends.firstOrNull { it.category == transfers })
        assertEquals(
            200.0,
            spends.first { it.category == groceries }.amount,
            1e-9,
        )
    }

    @Test
    fun `toggle on - a flagged transaction's category counts`() {
        val spends = stats(mixed, includeExcluded = true).categorySpends
        assertEquals(
            75.0,
            spends.first { it.category == transfers }.amount,
            1e-9,
        )
    }

    @Test
    fun `toggle off - flagged rows drop out of person spend too`() {
        val transactions = listOf(
            tx("100.00", TransactionDirection.DEBIT, person = "Amir"),
            tx("40.00", TransactionDirection.DEBIT, person = "Amir", excluded = true),
        )
        val people = stats(transactions, includeExcluded = false).personSpends
        assertEquals(100.0, people.first { it.person == "Amir" }.amount, 1e-9)
    }

    @Test
    fun `excluded rows in prior months do not skew the average monthly net`() {
        val transactions = listOf(
            tx("300.00", TransactionDirection.CREDIT, month = thisMonth.minusMonths(1)),
            tx("9999.00", TransactionDirection.CREDIT, excluded = true, month = thisMonth.minusMonths(1)),
        )
        assertEquals(300.0, stats(transactions, includeExcluded = false).avgMonthlyNet, 1e-9)
    }

    @Test
    fun `all-excluded month reads as zero activity by default`() {
        val transactions = listOf(
            tx("500.00", TransactionDirection.CREDIT, excluded = true),
            tx("75.00", TransactionDirection.DEBIT, excluded = true),
        )
        val result = stats(transactions, includeExcluded = false)
        val month = result.monthly.last()
        assertEquals(0.0, month.income, 1e-9)
        assertEquals(0.0, month.spend, 1e-9)
        assertTrue(result.categorySpends.isEmpty())
        assertTrue(result.personSpends.isEmpty())
    }

    @Test
    fun `categorySlicesFrom caps at top 4 and rolls the rest into Other`() {
        val spends = listOf(
            CategorySpend(groceries, 600.0),
            CategorySpend(dining, 400.0),
            CategorySpend(transport, 300.0),
            CategorySpend(shopping, 200.0),
            CategorySpend(fuel, 80.0),
            CategorySpend(entertainment, 20.0),
        )
        val slices = categorySlicesFrom(spends)

        assertEquals(5, slices.size)
        assertEquals(listOf("Groceries", "Dining", "Transport", "Shopping", "Other"), slices.map { it.name })
        assertEquals(100.0, slices.last().amount, 1e-9)
        assertEquals(
            listOf(0xFF4CAF50L, 0xFFFF7043L, 0xFF29B6F6L, 0xFFFFCA28L, 0xFF6C757DL),
            slices.map { it.color },
        )
    }

    @Test
    fun `categorySlicesFrom flags only the Other rollup`() {
        val spends = listOf(
            CategorySpend(groceries, 600.0),
            CategorySpend(dining, 400.0),
            CategorySpend(transport, 300.0),
            CategorySpend(shopping, 200.0),
            CategorySpend(fuel, 80.0),
        )
        val slices = categorySlicesFrom(spends)

        assertEquals(listOf(false, false, false, false, true), slices.map { it.isOther })
    }

    @Test
    fun `a real category becomes a donut slice with its own colour`() {
        val slice = CategorySlice("Groceries", 600.0, 0xFF4CAF50L).toDonutSlice("Other")

        assertEquals("Groceries", slice.label)
        assertEquals(600.0, slice.value, 1e-9)
        assertEquals(Color(0xFF4CAF50), slice.color)
        assertFalse(slice.neutral)
    }

    @Test
    fun `the Other rollup becomes a neutral donut slice with no colour of its own`() {
        val slice = CategorySlice("Other", 100.0, 0xFF6C757DL, isOther = true).toDonutSlice("أخرى")

        assertEquals("the screen's own word, not the English one", "أخرى", slice.label)
        assertNull(slice.color)
        assertTrue(slice.neutral)
    }

    @Test
    fun `categorySlicesFrom leaves no Other slice when there are 4 or fewer categories`() {
        val spends = listOf(
            CategorySpend(groceries, 600.0),
            CategorySpend(dining, 400.0),
            CategorySpend(transport, 300.0),
        )
        val slices = categorySlicesFrom(spends)

        assertEquals(3, slices.size)
        assertEquals(listOf("Groceries", "Dining", "Transport"), slices.map { it.name })
        assertTrue(slices.none { it.name == "Other" })
    }

    @Test
    fun `toggle off - categorySlices mirrors categorySpends for the mixed fixture`() {
        val result = stats(mixed, includeExcluded = false)
        assertEquals(2, result.categorySlices.size)
        assertEquals(
            result.categorySpends.map { it.category.name to it.amount },
            result.categorySlices.map { it.name to it.amount },
        )
        assertTrue(result.categorySlices.none { it.name == "Other" })
    }

    @Test
    fun `default date range scopes period figures to this month, same as the old this-month behavior`() {
        val result = stats(mixed, includeExcluded = false)
        assertEquals("This month", result.periodLabel)
        assertEquals(1000.0, result.periodIncome, 1e-9)
        assertEquals(250.0, result.periodSpend, 1e-9)
    }

    @Test
    fun `Last3Months pulls in spend from two months back that ThisMonth would miss`() {
        val transactions = listOf(
            tx("100.00", TransactionDirection.DEBIT, categoryId = groceries.id),
            tx("60.00", TransactionDirection.DEBIT, categoryId = dining.id, month = thisMonth.minusMonths(2)),
            // Outside the 3-month window entirely.
            tx("500.00", TransactionDirection.DEBIT, month = thisMonth.minusMonths(3)),
        )
        val result = computeDashboardStats(
            transactions = transactions,
            rates = noRates,
            baseCurrency = "AED",
            categories = allCategories,
            zone = zone,
            thisMonth = thisMonth,
            dateRange = DashboardDateRange.Last3Months,
        )
        assertEquals("Last 3 months", result.periodLabel)
        assertEquals(160.0, result.periodSpend, 1e-9)
    }

    @Test
    fun `AllTime has no previous period, so no spend-trend insight fires`() {
        val transactions = listOf(
            tx("100.00", TransactionDirection.DEBIT, month = thisMonth.minusMonths(20)),
            tx("200.00", TransactionDirection.CREDIT, month = thisMonth.minusMonths(20)),
        )
        val result = computeDashboardStats(
            transactions = transactions,
            rates = noRates,
            baseCurrency = "AED",
            categories = allCategories,
            zone = zone,
            thisMonth = thisMonth,
            dateRange = DashboardDateRange.AllTime,
        )
        assertEquals("All time", result.periodLabel)
        assertEquals(100.0, result.periodSpend, 1e-9)
        assertTrue(result.insights.none { it is SmartInsight.SpendTrend })
    }

    @Test
    fun `a period with spend but no income yields a NoIncomeSpend insight, not a savings rate`() {
        val transactions = listOf(tx("50.00", TransactionDirection.DEBIT))
        val result = stats(transactions, includeExcluded = false)
        assertTrue(result.insights.any { it is SmartInsight.NoIncomeSpend })
        assertTrue(result.insights.none { it is SmartInsight.SavingsRate })
    }

    @Test
    fun `the biggest debit in the period surfaces as a BiggestExpense insight`() {
        val big = Transaction(
            amount = BigDecimal("300.00"),
            currencyCode = "AED",
            direction = TransactionDirection.DEBIT,
            source = TransactionSource.MANUAL,
            timestampMillis = thisMonth.atDay(10).atStartOfDay(zone).toInstant().toEpochMilli(),
            merchant = "Big Mart",
            categoryId = shopping.id,
        )
        val result = stats(mixed + big, includeExcluded = false)
        val biggest = result.insights.filterIsInstance<SmartInsight.BiggestExpense>().single()
        assertEquals("Big Mart", biggest.merchant)
        assertEquals(300.0, biggest.amount, 1e-9)
    }

    private fun kindTx(amount: String, kind: TransactionKind, direction: TransactionDirection, categoryId: Long? = null) =
        tx(amount, direction, categoryId = categoryId).copy(kind = kind)

    @Test
    fun `a card payment is counted neither as spend nor income`() {
        val transactions = listOf(
            kindTx("200.00", TransactionKind.SPEND, TransactionDirection.DEBIT, categoryId = groceries.id),
            kindTx("3600.00", TransactionKind.CARD_PAYMENT, TransactionDirection.DEBIT),
            kindTx("3600.00", TransactionKind.CARD_PAYMENT, TransactionDirection.CREDIT),
        )
        val result = stats(transactions, includeExcluded = false)
        assertEquals(200.0, result.periodSpend, 1e-9)
        assertEquals(0.0, result.periodIncome, 1e-9)
    }

    @Test
    fun `a refund lowers spend in its category instead of counting as income`() {
        val transactions = listOf(
            kindTx("200.00", TransactionKind.SPEND, TransactionDirection.DEBIT, categoryId = groceries.id),
            kindTx("50.00", TransactionKind.REFUND, TransactionDirection.CREDIT, categoryId = groceries.id),
        )
        val result = stats(transactions, includeExcluded = false)
        assertEquals(150.0, result.periodSpend, 1e-9)
        assertEquals(0.0, result.periodIncome, 1e-9)
        assertEquals(150.0, result.categorySpends.first { it.category == groceries }.amount, 1e-9)
        assertEquals(150.0, result.monthly.last().spend, 1e-9)
    }

    @Test
    fun `an ATM withdrawal counts as spend`() {
        val transactions = listOf(kindTx("500.00", TransactionKind.ATM, TransactionDirection.DEBIT))
        assertEquals(500.0, stats(transactions, includeExcluded = false).periodSpend, 1e-9)
    }
}

/**
 * [computeCryptoPresentation] folds crypto holdings into what the Dashboard
 * shows and how much (if any) counts toward net worth. hideCryptoBalance
 * (visibility) and excludeCryptoFromTotal (accounting) are independent
 * Settings toggles — the key thing these tests pin is that neither implies
 * the other.
 */
class DashboardCryptoPresentationTest {

    private fun asset(usd: Double?, free: String = "1") = AssetBalance(
        asset = "BTC",
        free = BigDecimal(free),
        locked = BigDecimal.ZERO,
        priceUsd = usd?.let { BigDecimal(it) },
        valueUsd = usd?.let { BigDecimal(it) },
        updatedAt = 0,
    )

    private fun wallet(usd: Double?) = WalletBalance(
        walletName = "Spot",
        balanceBtc = BigDecimal.ONE,
        valueUsd = usd?.let { BigDecimal(it) },
        updatedAt = 0,
    )

    private fun presentation(
        assets: List<AssetBalance> = listOf(asset(100.0)),
        wallets: List<WalletBalance> = emptyList(),
        hideZeroBalances: Boolean = false,
        hideCryptoBalance: Boolean = false,
        excludeCryptoFromTotal: Boolean = false,
    ) = computeCryptoPresentation(
        assets = assets,
        wallets = wallets,
        hideZeroBalances = hideZeroBalances,
        hideCryptoBalance = hideCryptoBalance,
        excludeCryptoFromTotal = excludeCryptoFromTotal,
        baseCurrency = "USD",
        ratesFromBase = emptyMap(),
        minVisibleUsd = 0.005,
    )

    @Test
    fun `hideCryptoBalance empties both visible lists regardless of holdings`() {
        val result = presentation(
            assets = listOf(asset(500.0)),
            wallets = listOf(wallet(500.0)),
            hideCryptoBalance = true,
        )
        assertTrue(result.visibleAssets.isEmpty())
        assertTrue(result.visibleWallets.isEmpty())
    }

    @Test
    fun `hideZeroBalances dust filtering still applies when crypto is not hidden`() {
        val result = presentation(
            assets = listOf(asset(500.0), asset(0.001)),
            hideZeroBalances = true,
            hideCryptoBalance = false,
        )
        assertEquals(1, result.visibleAssets.size)
        assertEquals(500.0, result.visibleAssets.first().valueUsd?.toDouble() ?: 0.0, 1e-9)
    }

    @Test
    fun `excludeCryptoFromTotal nulls cryptoInBase and never flags unconverted`() {
        val result = presentation(
            assets = listOf(asset(null)), // unpriced — would normally flag "approximate"
            excludeCryptoFromTotal = true,
        )
        assertNull(result.cryptoInBase)
        assertFalse(result.hasUnconvertedCrypto)
    }

    @Test
    fun `excludeCryptoFromTotal = false computes cryptoInBase normally (regression)`() {
        val result = presentation(assets = listOf(asset(250.0)), excludeCryptoFromTotal = false)
        assertEquals(250.0, result.cryptoInBase ?: 0.0, 1e-9)
    }

    @Test
    fun `an unpriced asset flags hasUnconvertedCrypto only when not excluded`() {
        val included = presentation(assets = listOf(asset(null)), excludeCryptoFromTotal = false)
        assertTrue(included.hasUnconvertedCrypto)

        val excluded = presentation(assets = listOf(asset(null)), excludeCryptoFromTotal = true)
        assertFalse(excluded.hasUnconvertedCrypto)
    }

    @Test
    fun `hiding the section does not by itself exclude crypto from the total`() {
        val result = presentation(
            assets = listOf(asset(300.0)),
            hideCryptoBalance = true,
            excludeCryptoFromTotal = false,
        )
        assertTrue(result.visibleAssets.isEmpty())
        assertEquals(300.0, result.cryptoInBase ?: 0.0, 1e-9)
    }

    @Test
    fun `excluding the total does not by itself hide the section`() {
        val result = presentation(
            assets = listOf(asset(300.0)),
            hideCryptoBalance = false,
            excludeCryptoFromTotal = true,
        )
        assertEquals(1, result.visibleAssets.size)
        assertNull(result.cryptoInBase)
    }

    @Test
    fun `wallet total wins over spot total when wallets are present`() {
        val result = presentation(assets = listOf(asset(100.0)), wallets = listOf(wallet(400.0)))
        assertEquals(400.0, result.cryptoTotalUsd, 1e-9)
        assertEquals(400.0, result.cryptoInBase ?: 0.0, 1e-9)
    }
}

/**
 * [computeAccountsPresentation] folds fiat accounts into what the Dashboard
 * shows and how much (if any) counts toward net worth. hideCreditCardBalance
 * (visibility) and excludeCreditCardFromTotal (accounting) are independent
 * Settings toggles, mirroring [computeCryptoPresentation] — the key thing
 * these tests pin is that neither implies the other.
 */
class DashboardAccountsPresentationTest {

    private fun row(
        type: AccountType,
        balanceInBase: Double?,
        name: String = "Account",
        hiddenFromDashboard: Boolean = false,
        excludeFromTotals: Boolean = false,
    ) = AccountRow(
        account = Account(id = 1, name = name, type = type, currencyCode = "AED", hiddenFromDashboard = hiddenFromDashboard, excludeFromTotals = excludeFromTotals),
        balance = balanceInBase ?: 0.0,
        balanceInBase = balanceInBase,
    )

    @Test
    fun `hideCreditCardBalance drops credit card rows from the visible list`() {
        val result = computeAccountsPresentation(
            accountRows = listOf(row(AccountType.CHECKING, 100.0), row(AccountType.CREDIT_CARD, -50.0)),
            hideCreditCardBalance = true,
            excludeCreditCardFromTotal = false,
        )
        assertEquals(1, result.visibleAccounts.size)
        assertEquals(AccountType.CHECKING, result.visibleAccounts.first().account.type)
    }

    @Test
    fun `hiding credit cards does not by itself exclude them from the total`() {
        val result = computeAccountsPresentation(
            accountRows = listOf(row(AccountType.CHECKING, 100.0), row(AccountType.CREDIT_CARD, -50.0)),
            hideCreditCardBalance = true,
            excludeCreditCardFromTotal = false,
        )
        assertEquals(50.0, result.fiatTotalInBase, 1e-9)
    }

    @Test
    fun `excluding the total does not by itself hide credit cards`() {
        val result = computeAccountsPresentation(
            accountRows = listOf(row(AccountType.CHECKING, 100.0), row(AccountType.CREDIT_CARD, -50.0)),
            hideCreditCardBalance = false,
            excludeCreditCardFromTotal = true,
        )
        assertEquals(2, result.visibleAccounts.size)
        assertEquals(100.0, result.fiatTotalInBase, 1e-9)
    }

    @Test
    fun `neither toggle set keeps everything visible and summed`() {
        val result = computeAccountsPresentation(
            accountRows = listOf(row(AccountType.CHECKING, 100.0), row(AccountType.CREDIT_CARD, -50.0)),
            hideCreditCardBalance = false,
            excludeCreditCardFromTotal = false,
        )
        assertEquals(2, result.visibleAccounts.size)
        assertEquals(50.0, result.fiatTotalInBase, 1e-9)
    }

    @Test
    fun `an account switched out of net worth is still listed but not summed`() {
        val result = computeAccountsPresentation(
            accountRows = listOf(row(AccountType.CHECKING, 100.0), row(AccountType.SAVINGS, 900.0, excludeFromTotals = true)),
            hideCreditCardBalance = false,
            excludeCreditCardFromTotal = false,
        )
        assertEquals(2, result.visibleAccounts.size)
        assertEquals(100.0, result.fiatTotalInBase, 1e-9)
    }

    @Test
    fun `hiddenFromDashboard drops a row from the carousel but not from the total`() {
        val result = computeAccountsPresentation(
            accountRows = listOf(row(AccountType.CHECKING, 100.0), row(AccountType.SAVINGS, 50.0, hiddenFromDashboard = true)),
            hideCreditCardBalance = false,
            excludeCreditCardFromTotal = false,
        )
        assertEquals(1, result.visibleAccounts.size)
        assertEquals(AccountType.CHECKING, result.visibleAccounts.first().account.type)
        assertEquals(150.0, result.fiatTotalInBase, 1e-9)
    }

    @Test
    fun `an unconverted credit card row only flags hasUnconvertedFiat when not excluded`() {
        val included = computeAccountsPresentation(
            accountRows = listOf(row(AccountType.CREDIT_CARD, null)),
            hideCreditCardBalance = false,
            excludeCreditCardFromTotal = false,
        )
        assertTrue(included.hasUnconvertedFiat)

        val excluded = computeAccountsPresentation(
            accountRows = listOf(row(AccountType.CREDIT_CARD, null)),
            hideCreditCardBalance = false,
            excludeCreditCardFromTotal = true,
        )
        assertFalse(excluded.hasUnconvertedFiat)
    }
}

/**
 * [filterAccountFeed] is the pure logic behind the "Recent activity" feed's
 * account-carousel wiring: selecting a card in [com.xemmy.mmbank.ui.components.AccountCarousel]
 * scopes the feed to just that account; "All Accounts" (null) shows everything.
 */
class DashboardFeedFilterTest {

    private fun tx(id: Long, accountId: Long?, timestampMillis: Long) = Transaction(
        id = id,
        accountId = accountId,
        amount = BigDecimal("10.00"),
        currencyCode = "AED",
        direction = TransactionDirection.DEBIT,
        source = TransactionSource.MANUAL,
        timestampMillis = timestampMillis,
    )

    @Test
    fun `null accountId returns every transaction, newest first`() {
        val transactions = listOf(
            tx(1, accountId = 1, timestampMillis = 100),
            tx(2, accountId = 2, timestampMillis = 300),
            tx(3, accountId = null, timestampMillis = 200),
        )
        val feed = filterAccountFeed(transactions, accountId = null, limit = 10)
        assertEquals(listOf(2L, 3L, 1L), feed.map { it.id })
    }

    @Test
    fun `a specific accountId only returns that account's rows`() {
        val transactions = listOf(
            tx(1, accountId = 1, timestampMillis = 100),
            tx(2, accountId = 2, timestampMillis = 300),
            tx(3, accountId = 1, timestampMillis = 200),
        )
        val feed = filterAccountFeed(transactions, accountId = 1, limit = 10)
        assertEquals(listOf(3L, 1L), feed.map { it.id })
    }

    @Test
    fun `limit caps the result even when more rows match`() {
        val transactions = (1..5).map { tx(it.toLong(), accountId = 1, timestampMillis = it.toLong()) }
        val feed = filterAccountFeed(transactions, accountId = 1, limit = 2)
        assertEquals(listOf(5L, 4L), feed.map { it.id })
    }

    @Test
    fun `an account with no transactions yields an empty feed, not a crash`() {
        val transactions = listOf(tx(1, accountId = 1, timestampMillis = 100))
        assertTrue(filterAccountFeed(transactions, accountId = 99, limit = 10).isEmpty())
    }
}

/**
 * [resolveDashboardWindow] and [dashboardPeriodLabel] are the Dashboard's own
 * date-filter presets, anchored on a [YearMonth] (not a live "today") so
 * every preset's window is deterministic under test.
 */
class DashboardDateRangeTest {

    private val thisMonth = YearMonth.of(2026, 6)

    @Test
    fun `ThisMonth resolves to the calendar month`() {
        val window = resolveDashboardWindow(DashboardDateRange.ThisMonth, thisMonth)
        assertEquals(DateWindow(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30)), window)
    }

    @Test
    fun `Last3Months spans this month and the two before it`() {
        val window = resolveDashboardWindow(DashboardDateRange.Last3Months, thisMonth)
        assertEquals(DateWindow(LocalDate.of(2026, 4, 1), LocalDate.of(2026, 6, 30)), window)
    }

    @Test
    fun `Last6Months spans this month and the five before it`() {
        val window = resolveDashboardWindow(DashboardDateRange.Last6Months, thisMonth)
        assertEquals(DateWindow(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 30)), window)
    }

    @Test
    fun `Last12Months spans this month and the eleven before it`() {
        val window = resolveDashboardWindow(DashboardDateRange.Last12Months, thisMonth)
        assertEquals(DateWindow(LocalDate.of(2025, 7, 1), LocalDate.of(2026, 6, 30)), window)
    }

    @Test
    fun `YearToDate starts on January 1st of thisMonth's year`() {
        val window = resolveDashboardWindow(DashboardDateRange.YearToDate, thisMonth)
        assertEquals(DateWindow(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 30)), window)
    }

    @Test
    fun `AllTime is unbounded`() {
        assertNull(resolveDashboardWindow(DashboardDateRange.AllTime, thisMonth))
    }

    @Test
    fun `Custom normalizes a reversed start-end pair`() {
        val reversed = DashboardDateRange.Custom(LocalDate.of(2026, 6, 20), LocalDate.of(2026, 6, 10))
        val window = resolveDashboardWindow(reversed, thisMonth)
        assertEquals(DateWindow(LocalDate.of(2026, 6, 10), LocalDate.of(2026, 6, 20)), window)
    }

    @Test
    fun `labels are human-readable for every preset, and Custom formats its span`() {
        assertEquals("This month", dashboardPeriodLabel(DashboardDateRange.ThisMonth))
        assertEquals("Last 3 months", dashboardPeriodLabel(DashboardDateRange.Last3Months))
        assertEquals("Last 6 months", dashboardPeriodLabel(DashboardDateRange.Last6Months))
        assertEquals("Last 12 months", dashboardPeriodLabel(DashboardDateRange.Last12Months))
        assertEquals("Year to date", dashboardPeriodLabel(DashboardDateRange.YearToDate))
        assertEquals("All time", dashboardPeriodLabel(DashboardDateRange.AllTime))
        val june = DashboardDateRange.Custom(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 10))
        assertEquals("1 Jun – 10 Jun", dashboardPeriodLabel(june, today = LocalDate.of(2026, 12, 23)))
        assertEquals("1 Jun – 10 Jun 2026", dashboardPeriodLabel(june, today = LocalDate.of(2027, 1, 2)))
    }
}

/**
 * [computeSmartInsights] turns a period's raw totals into plain-English
 * observations. Each insight kind is independent and only fires when it has
 * enough signal — these tests pin both the firing conditions and the silence
 * when a condition isn't met.
 */
class DashboardSmartInsightsTest {

    private val groceries = Category(id = 1, name = "Groceries", icon = "🛒", colorHex = "#4CAF50")
    private val dining = Category(id = 2, name = "Dining", icon = "🍽️", colorHex = "#FF7043")
    private val transport = Category(id = 3, name = "Transport", icon = "🚕", colorHex = "#29B6F6")

    private fun insights(
        periodIncome: Double = 0.0,
        periodSpend: Double = 0.0,
        categorySpends: List<CategorySpend> = emptyList(),
        previousPeriodSpend: Double? = null,
        previousCategorySpends: List<CategorySpend> = emptyList(),
        biggestExpense: Pair<String, Double>? = null,
    ) = computeSmartInsights(
        periodIncome, periodSpend, categorySpends, previousPeriodSpend, previousCategorySpends, biggestExpense,
    )

    @Test
    fun `no signal yields no insights`() {
        assertTrue(insights().isEmpty())
    }

    @Test
    fun `spend trend fires negative when spend rose vs the previous period`() {
        val result = insights(periodSpend = 150.0, previousPeriodSpend = 100.0)
        val trend = result.filterIsInstance<SmartInsight.SpendTrend>().single()
        assertEquals(50.0, trend.percentChange, 1e-9)
        assertEquals(InsightTone.NEGATIVE, trend.tone)
    }

    @Test
    fun `spend trend fires positive when spend fell vs the previous period`() {
        val result = insights(periodSpend = 50.0, previousPeriodSpend = 100.0)
        val trend = result.filterIsInstance<SmartInsight.SpendTrend>().single()
        assertEquals(-50.0, trend.percentChange, 1e-9)
        assertEquals(InsightTone.POSITIVE, trend.tone)
    }

    @Test
    fun `spend trend is silent below a 1 percent change`() {
        val result = insights(periodSpend = 100.5, previousPeriodSpend = 100.0)
        assertTrue(result.none { it is SmartInsight.SpendTrend })
    }

    @Test
    fun `spend trend is silent when there is no previous period`() {
        val result = insights(periodSpend = 500.0, previousPeriodSpend = null)
        assertTrue(result.none { it is SmartInsight.SpendTrend })
    }

    @Test
    fun `savings rate is positive when income exceeds spend`() {
        val result = insights(periodIncome = 1000.0, periodSpend = 400.0)
        val rate = result.filterIsInstance<SmartInsight.SavingsRate>().single()
        assertEquals(60.0, rate.ratePercent, 1e-9)
        assertEquals(InsightTone.POSITIVE, rate.tone)
    }

    @Test
    fun `savings rate goes negative when spend exceeds income`() {
        val result = insights(periodIncome = 400.0, periodSpend = 1000.0)
        val rate = result.filterIsInstance<SmartInsight.SavingsRate>().single()
        assertEquals(-150.0, rate.ratePercent, 1e-9)
        assertEquals(InsightTone.NEGATIVE, rate.tone)
    }

    @Test
    fun `zero income with spend yields NoIncomeSpend instead of a savings rate`() {
        val result = insights(periodIncome = 0.0, periodSpend = 250.0)
        assertEquals(250.0, result.filterIsInstance<SmartInsight.NoIncomeSpend>().single().spend, 1e-9)
        assertTrue(result.none { it is SmartInsight.SavingsRate })
    }

    @Test
    fun `top category reports its share of total spend`() {
        val result = insights(
            categorySpends = listOf(
                CategorySpend(groceries, 300.0),
                CategorySpend(dining, 100.0),
            ),
        )
        val top = result.filterIsInstance<SmartInsight.TopCategory>().single()
        assertEquals(groceries, top.category)
        assertEquals(75.0, top.sharePercent, 1e-9)
    }

    @Test
    fun `category spike fires for a category up at least 25 percent, picking the biggest mover`() {
        val result = insights(
            categorySpends = listOf(
                CategorySpend(dining, 130.0), // +30%
                CategorySpend(transport, 200.0), // +100%
            ),
            previousCategorySpends = listOf(
                CategorySpend(dining, 100.0),
                CategorySpend(transport, 100.0),
            ),
        )
        val spike = result.filterIsInstance<SmartInsight.CategorySpike>().single()
        assertEquals(transport, spike.category)
        assertEquals(100.0, spike.percentChange, 1e-9)
        assertEquals(InsightTone.NEGATIVE, spike.tone)
    }

    @Test
    fun `category spike is silent below the 25 percent threshold`() {
        val result = insights(
            categorySpends = listOf(CategorySpend(dining, 110.0)), // +10%
            previousCategorySpends = listOf(CategorySpend(dining, 100.0)),
        )
        assertTrue(result.none { it is SmartInsight.CategorySpike })
    }

    @Test
    fun `unusual charges become insights in their own currency`() {
        val charge = Transaction(
            amount = BigDecimal("74"), currencyCode = "USD", direction = TransactionDirection.DEBIT,
            merchant = "Careem", source = TransactionSource.SMS, timestampMillis = 0L,
        )
        val anomaly = com.xemmy.mmbank.domain.intelligence.SpendAnomalyDetector.Anomaly(
            transaction = charge, merchant = "Careem", amount = BigDecimal("74"),
            usual = BigDecimal("24.00"), ratio = 74.0 / 24.0, currencyCode = "USD",
        )
        val result = computeSmartInsights(0.0, 0.0, emptyList(), null, emptyList(), null, listOf(anomaly))
        val unusual = result.filterIsInstance<SmartInsight.UnusualCharge>().single()
        assertEquals("USD", unusual.currencyCode)
        assertEquals(24.0, unusual.usual, 1e-9)
        assertEquals(InsightTone.NEGATIVE, unusual.tone)
    }

    @Test
    fun `dashboard stats flag an unusual charge in the period, never in the raw ledger view`() {
        val zone = ZoneId.of("UTC")
        val thisMonth = YearMonth.of(2026, 11)
        fun ride(amount: String, date: LocalDate) = Transaction(
            amount = BigDecimal(amount), currencyCode = "AED", direction = TransactionDirection.DEBIT,
            merchant = "Careem", source = TransactionSource.SMS,
            timestampMillis = date.atStartOfDay(zone).plusHours(9).toInstant().toEpochMilli(),
        )
        val history = (1..5).map { ride("24", LocalDate.of(2026, 10, it * 3)) }
        val spike = ride("100", LocalDate.of(2026, 11, 4))
        val stats = computeDashboardStats(
            transactions = history + spike, rates = emptyList(), baseCurrency = "AED",
            categories = emptyList(), zone = zone, thisMonth = thisMonth,
        )
        assertEquals(1, stats.insights.filterIsInstance<SmartInsight.UnusualCharge>().size)
        val raw = computeDashboardStats(
            transactions = history + spike, rates = emptyList(), baseCurrency = "AED",
            categories = emptyList(), includeExcluded = true, zone = zone, thisMonth = thisMonth,
        )
        assertTrue(raw.insights.none { it is SmartInsight.UnusualCharge })
    }

    @Test
    fun `biggest expense passes the merchant and amount through unchanged`() {
        val result = insights(biggestExpense = "Corner Store" to 42.0)
        val biggest = result.filterIsInstance<SmartInsight.BiggestExpense>().single()
        assertEquals("Corner Store", biggest.merchant)
        assertEquals(42.0, biggest.amount, 1e-9)
    }
}

/**
 * [resolveCategory] is the single place a transaction's `categoryId` becomes
 * a real [Category] for the Dashboard/Analytics charts -- both a normal hit
 * and every fallback path matter here, since a wrong fallback would either
 * crash (empty list) or silently mislabel real spend as something else.
 */
class DashboardResolveCategoryTest {

    private val groceries = Category(id = 1, name = "Groceries", icon = "🛒", colorHex = "#4CAF50")
    private val uncategorized = Category(id = 2, name = "Uncategorized", icon = "🏷️", colorHex = "#78909C")
    private val categories = listOf(groceries, uncategorized)

    @Test
    fun `a matching id resolves to its category`() {
        assertEquals(groceries, resolveCategory(groceries.id, categories))
    }

    @Test
    fun `a null id falls back to the seeded Uncategorized category`() {
        assertEquals(uncategorized, resolveCategory(null, categories))
    }

    @Test
    fun `an id with no match falls back to the seeded Uncategorized category`() {
        assertEquals(uncategorized, resolveCategory(999L, categories))
    }

    @Test
    fun `an empty category list falls back to a synthetic Uncategorized rather than throwing`() {
        val result = resolveCategory(null, emptyList())
        assertEquals("Uncategorized", result.name)
    }
}

/** [colorLongFromHex] is the pure-JVM stand-in for the Android-only [com.xemmy.mmbank.ui.components.categoryColor]. */
class DashboardColorLongFromHexTest {

    @Test
    fun `a well-formed hex converts to a full-alpha ARGB Long`() {
        assertEquals(0xFF4CAF50L, colorLongFromHex("#4CAF50"))
    }

    @Test
    fun `a hex with no leading hash still converts correctly`() {
        assertEquals(0xFF4CAF50L, colorLongFromHex("4CAF50"))
    }

    @Test
    fun `a malformed hex falls back to the neutral grey`() {
        assertEquals(0xFF6C757DL, colorLongFromHex("not-a-color"))
    }
}

package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.CategoryFlow
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

internal val UTC = ZoneOffset.UTC

internal fun millisOf(year: Int, month: Int, day: Int): Long =
    LocalDate.of(year, month, day).atTime(12, 0).atZone(UTC).toInstant().toEpochMilli()

internal fun cat(id: Long, name: String, parent: Long? = null, flow: CategoryFlow = CategoryFlow.EXPENSE) =
    Category(id = id, name = name, icon = "x", colorHex = "#000000", parentCategoryId = parent, flow = flow)

internal fun debit(
    amount: String,
    year: Int,
    month: Int,
    categoryId: Long? = null,
    currency: String = "AED",
    kind: TransactionKind = TransactionKind.SPEND,
    excluded: Boolean = false,
    accountId: Long? = null,
) = Transaction(
    amount = BigDecimal(amount),
    currencyCode = currency,
    direction = TransactionDirection.DEBIT,
    source = TransactionSource.MANUAL,
    timestampMillis = millisOf(year, month, 15),
    categoryId = categoryId,
    kind = kind,
    excludeFromStats = excluded,
    accountId = accountId,
)

internal fun credit(
    amount: String,
    year: Int,
    month: Int,
    kind: TransactionKind = TransactionKind.INCOME,
    currency: String = "AED",
    accountId: Long? = null,
) = Transaction(
    amount = BigDecimal(amount),
    currencyCode = currency,
    direction = TransactionDirection.CREDIT,
    source = TransactionSource.MANUAL,
    timestampMillis = millisOf(year, month, 25),
    kind = kind,
    accountId = accountId,
)

/** Six complete months (Jun-Nov 2026) with the given per-month net, income 10,000, spend 8,000 unless set. */
internal fun months(vararg spends: Double, income: Double = 10_000.0): List<MonthFlow> =
    spends.mapIndexed { i, spend ->
        MonthFlow(YearMonth.of(2026, 6 + i), income, spend, spend / 2, spend / 2, 0.0)
    }

internal fun sampleBaselines(
    income: Double = 10_000.0,
    spend: Double = 8_000.0,
    need: Double = 4_000.0,
    monthsList: List<MonthFlow> = months(8_000.0, 8_000.0, 8_000.0, 8_000.0, 8_000.0, 8_000.0),
    history: Int = monthsList.size,
) = MoneyBaselines(
    months = monthsList,
    monthsOfHistory = history,
    medianIncome = income,
    medianSpend = spend,
    medianNeed = need,
    medianWant = spend - need,
    medianUnclassified = 0.0,
    unconvertedRows = 0,
)

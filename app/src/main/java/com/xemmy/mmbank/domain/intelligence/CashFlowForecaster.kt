package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.account.CreditCardStatusCalculator
import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Predicts the next payday from recurring salary-shaped credits and computes
 * how much of the current liquid balance is safe to spend before it arrives,
 * after reserving mandatory bills due in that window. Pure and top-level so
 * it's JVM-testable; the caller (a ViewModel, via [com.xemmy.mmbank.di.AppContainer])
 * supplies the transaction history, liquid balance and mandatory-bill total.
 */
object CashFlowForecaster {

    /** Minimum single-credit amount to be considered a salary/income candidate. */
    const val MIN_INCOME_AMOUNT = 500.0

    /** Fewer qualifying credits than this and no rhythm is trusted. */
    private const val MIN_OCCURRENCES = 2

    private const val DAY_MILLIS = 24L * 60 * 60 * 1000

    /** How early a salary can land (before a weekend or holiday) and still be that payday's. */
    private const val EARLY_PAY_DAYS = 3L

    /** A detected recurring-income rhythm — see [detectIncomePattern]. */
    data class IncomePattern(
        val averageAmount: BigDecimal,
        val currencyCode: String,
        val averageIntervalDays: Long,
        val lastOccurrenceMillis: Long,
        val occurrenceCount: Int,
        /** The latest credit of at least half the average: salary-sized, not a small extra that came in after it. */
        val lastFullPayMillis: Long = lastOccurrenceMillis,
    )

    /** Result of [computeSafeToSpend]. */
    data class SafeToSpendResult(
        val nextPaydayMillis: Long,
        val daysUntilPayday: Int,
        val safeToSpend: BigDecimal,
        val dailyAllowance: BigDecimal,
    )

    /**
     * Detects a recurring income rhythm from real, non-excluded credits >=
     * [MIN_INCOME_AMOUNT] in [currencyCode]. Any qualifying credit counts
     * toward the pattern -- payroll messages rarely repeat an exact merchant
     * name the way subscription charges do (see [SubscriptionRadarEngine]),
     * so this groups by amount threshold and timing only. Returns null when
     * fewer than [MIN_OCCURRENCES] qualifying credits exist.
     */
    fun detectIncomePattern(transactions: List<Transaction>, currencyCode: String): IncomePattern? {
        val credits = transactions
            .filter {
                // Only real income: refunds, cashback and money moved in from
                // the user's own accounts are not paydays.
                LedgerMath.isIncome(it) &&
                    it.currencyCode.equals(currencyCode, ignoreCase = true) &&
                    it.amount.toDouble() >= MIN_INCOME_AMOUNT
            }
            .sortedBy { it.timestampMillis }
        if (credits.size < MIN_OCCURRENCES) return null

        val gaps = credits.zipWithNext { a, b -> (b.timestampMillis - a.timestampMillis) / DAY_MILLIS }
        val averageIntervalDays = (gaps.sum() / gaps.size).coerceAtLeast(1)

        val total = credits.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.amount }
        val average = total.divide(BigDecimal(credits.size), 2, RoundingMode.HALF_UP)

        return IncomePattern(
            averageAmount = average,
            currencyCode = currencyCode.uppercase(),
            averageIntervalDays = averageIntervalDays,
            lastOccurrenceMillis = credits.last().timestampMillis,
            occurrenceCount = credits.size,
            // Always found: the largest credit is never below the average.
            lastFullPayMillis = credits.last { it.amount + it.amount >= average }.timestampMillis,
        )
    }

    /**
     * Next expected payday. [manualPaydayOfMonth] (1-31, the Settings
     * override -- see [com.xemmy.mmbank.domain.model.PaycheckSchedule]) wins
     * over [pattern] when set: the next occurrence of that day of the month
     * on or after [today], or the one after it when that payday's salary is
     * already in (on the day, or up to [EARLY_PAY_DAYS] early) and so has to
     * last until then. Otherwise projects forward from [pattern]'s last
     * occurrence by its average interval. Null when neither is available.
     */
    fun projectNextPayday(
        pattern: IncomePattern?,
        manualPaydayOfMonth: Int?,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): LocalDate? {
        if (manualPaydayOfMonth != null && manualPaydayOfMonth in 1..31) {
            val next = CreditCardStatusCalculator.firstOnOrAfter(manualPaydayOfMonth, today)
            val paidOn = pattern?.let { Instant.ofEpochMilli(it.lastFullPayMillis).atZone(zone).toLocalDate() }
            val alreadyPaid = paidOn != null && !paidOn.isAfter(today) && !paidOn.isBefore(next.minusDays(EARLY_PAY_DAYS))
            return if (alreadyPaid) {
                CreditCardStatusCalculator.clampedDay(YearMonth.from(next).plusMonths(1), manualPaydayOfMonth)
            } else {
                next
            }
        }
        if (pattern == null) return null
        val lastDate = Instant.ofEpochMilli(pattern.lastOccurrenceMillis).atZone(zone).toLocalDate()
        var next = lastDate.plusDays(pattern.averageIntervalDays)
        while (next.isBefore(today)) next = next.plusDays(pattern.averageIntervalDays)
        return next
    }

    /**
     * `SafeToSpend = CurrentLiquidBalance - Sum(MandatoryBillsDueBeforePayday)`,
     * floored at zero, spread evenly across the days remaining until
     * [nextPayday] (today inclusive) for a daily allowance.
     */
    fun computeSafeToSpend(
        currentLiquidBalance: BigDecimal,
        mandatoryBillsDueBeforePayday: BigDecimal,
        nextPayday: LocalDate,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): SafeToSpendResult {
        val daysUntilPayday = ChronoUnit.DAYS.between(today, nextPayday).toInt().coerceAtLeast(1)
        val rawSafeToSpend = currentLiquidBalance - mandatoryBillsDueBeforePayday
        val safeToSpend = if (rawSafeToSpend.signum() < 0) BigDecimal.ZERO else rawSafeToSpend
        val dailyAllowance = safeToSpend.divide(BigDecimal(daysUntilPayday), 2, RoundingMode.HALF_UP)
        return SafeToSpendResult(
            nextPaydayMillis = nextPayday.atStartOfDay(zone).toInstant().toEpochMilli(),
            daysUntilPayday = daysUntilPayday,
            safeToSpend = safeToSpend,
            dailyAllowance = dailyAllowance,
        )
    }
}

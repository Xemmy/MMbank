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

    /** Two credits this close together are one payday paid in parts (basic pay, then allowances). */
    private const val SAME_PAYDAY_DAYS = 5L

    /** The gaps a salary paid once a month leaves, a payday moved for a weekend or a holiday included. */
    private val MONTHLY_GAP_DAYS = 26L..36L

    /** How many of the latest paydays say on which day of the month the salary usually lands. */
    private const val RECENT_PAYDAYS = 7

    /** A detected recurring-income rhythm — see [detectIncomePattern]. */
    data class IncomePattern(
        val averageAmount: BigDecimal,
        val currencyCode: String,
        val averageIntervalDays: Long,
        val lastOccurrenceMillis: Long,
        val occurrenceCount: Int,
        /** The latest credit of at least half the average: salary-sized, not a small extra that came in after it. */
        val lastFullPayMillis: Long = lastOccurrenceMillis,
        /** Every credit of that size, oldest first: what the next payday is read from. */
        val fullPayMillis: List<Long> = listOf(lastFullPayMillis),
    )

    /** Result of [computeSafeToSpend]. */
    data class SafeToSpendResult(
        val nextPaydayMillis: Long,
        /** 0 on payday itself. */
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
        // Never empty: the largest credit is never below the average.
        val fullPays = credits.filter { it.amount + it.amount >= average }.map { it.timestampMillis }

        return IncomePattern(
            averageAmount = average,
            currencyCode = currencyCode.uppercase(),
            averageIntervalDays = averageIntervalDays,
            lastOccurrenceMillis = credits.last().timestampMillis,
            occurrenceCount = credits.size,
            lastFullPayMillis = fullPays.last(),
            fullPayMillis = fullPays,
        )
    }

    /**
     * Next expected payday. [manualPaydayOfMonth] (1-31, the Settings
     * override -- see [com.xemmy.mmbank.domain.model.PaycheckSchedule]) wins
     * over [pattern] when set: the next occurrence of that day of the month
     * on or after [today], or the one after it when that payday's salary is
     * already in (on the day, or up to [EARLY_PAY_DAYS] early) and so has to
     * last until then. Otherwise a salary that lands about once a month is
     * expected on its usual day of the month ([nextMonthlyPayday]), and any other
     * rhythm projects forward from [pattern]'s last occurrence by its average
     * interval. Null when neither is available.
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
        nextMonthlyPayday(pattern.fullPayMillis.map { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }, today)?.let { return it }
        val lastDate = Instant.ofEpochMilli(pattern.lastOccurrenceMillis).atZone(zone).toLocalDate()
        var next = lastDate.plusDays(pattern.averageIntervalDays)
        while (next.isBefore(today)) next = next.plusDays(pattern.averageIntervalDays)
        return next
    }

    /**
     * The next payday of a salary paid once a month, or null when [pays] (oldest first) follow some
     * other rhythm. Counting days from the last salary drifts, because months are 28 to 31 days long:
     * a salary on the 1st would be expected on 31 January and on 3 March. So it is the same day of the
     * month as the recent ones, taking the middle one, which a single early payday doesn't move.
     */
    private fun nextMonthlyPayday(pays: List<LocalDate>, today: LocalDate): LocalDate? {
        val paydays = pays.fold(emptyList<LocalDate>()) { kept, day ->
            val before = kept.lastOrNull()
            if (before != null && ChronoUnit.DAYS.between(before, day) <= SAME_PAYDAY_DAYS) kept else kept + day
        }.takeLast(RECENT_PAYDAYS)
        if (paydays.size < MIN_OCCURRENCES) return null
        if (middle(paydays.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b) }) !in MONTHLY_GAP_DAYS) return null

        val last = paydays.last()
        // How many days after (or before) the last one's day of the month each of them landed.
        val shift = middle(
            paydays.map { day ->
                val months = ChronoUnit.MONTHS.between(YearMonth.from(day), YearMonth.from(last))
                (months - 1..months + 1)
                    .map { ChronoUnit.DAYS.between(last.minusMonths(it), day) }
                    .minBy { kotlin.math.abs(it) }
            },
        )
        return generateSequence(1L) { it + 1 }
            .map { last.plusMonths(it).plusDays(shift) }
            .first { !it.isBefore(today) }
    }

    /** The middle value of [values] when sorted (the lower of the two middle ones). */
    private fun middle(values: List<Long>): Long = values.sorted()[(values.size - 1) / 2]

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
        val daysUntilPayday = ChronoUnit.DAYS.between(today, nextPayday).toInt().coerceAtLeast(0)
        val rawSafeToSpend = currentLiquidBalance - mandatoryBillsDueBeforePayday
        val safeToSpend = if (rawSafeToSpend.signum() < 0) BigDecimal.ZERO else rawSafeToSpend
        val dailyAllowance = safeToSpend.divide(BigDecimal(daysUntilPayday.coerceAtLeast(1)), 2, RoundingMode.HALF_UP)
        return SafeToSpendResult(
            nextPaydayMillis = nextPayday.atStartOfDay(zone).toInstant().toEpochMilli(),
            daysUntilPayday = daysUntilPayday,
            safeToSpend = safeToSpend,
            dailyAllowance = dailyAllowance,
        )
    }
}

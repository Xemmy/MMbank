package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.model.Currencies
import com.xemmy.mmbank.domain.model.Subscription
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** What active subscriptions cost per month and year, per currency, counting parallel `lines`. */
object SubscriptionTotals {

    data class Total(val currency: String, val perMonth: BigDecimal, val perYear: BigDecimal)

    /** What one renewal takes: the price × its parallel [Subscription.lines]. */
    fun perCharge(subscription: Subscription): BigDecimal =
        subscription.averageAmount.multiply(BigDecimal(subscription.lines.coerceAtLeast(1)))

    /**
     * Monthly cost of one row. Month-based cadences are exact (a quarterly 30 is 10 a month);
     * weekly ones spread 365 days of charges over 12 months.
     */
    fun monthly(subscription: Subscription): BigDecimal {
        val charge = perCharge(subscription)
        val months = subscription.cadence.months
        return if (months != null) {
            charge.divide(BigDecimal(months), decimalsOf(subscription), RoundingMode.HALF_UP)
        } else {
            charge.multiply(BigDecimal(DAYS_PER_YEAR))
                .divide(BigDecimal(subscription.cadence.nominalDays * 12), decimalsOf(subscription), RoundingMode.HALF_UP)
        }
    }

    /**
     * Yearly cost of one row: a yearly 140 is 140 (it read 138.08 when the year was taken as
     * twelve 30-day months), a monthly 10 is 120, a weekly 10 is 365/7 charges.
     */
    fun yearly(subscription: Subscription): BigDecimal {
        val charge = perCharge(subscription)
        val months = subscription.cadence.months
        return if (months != null) {
            charge.multiply(BigDecimal(12)).divide(BigDecimal(months), decimalsOf(subscription), RoundingMode.HALF_UP)
        } else {
            charge.multiply(BigDecimal(DAYS_PER_YEAR))
                .divide(BigDecimal(subscription.cadence.nominalDays), decimalsOf(subscription), RoundingMode.HALF_UP)
        }
    }

    private fun decimalsOf(subscription: Subscription): Int = maxOf(2, Currencies.decimals(subscription.currencyCode))

    private const val DAYS_PER_YEAR = 365

    /**
     * True when the bank has not charged for more than one whole extra cycle, so it has probably ended.
     * Such a row is the user's to remove (a scan never deletes one of theirs), but it no longer counts
     * as money going out. A hand-added row with no charges behind it cannot be told, so it never counts
     * as stopped.
     */
    fun probablyStopped(subscription: Subscription, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean =
        subscription.occurrenceCount > 0 && SubscriptionRadarEngine.hasStopped(subscription, nowMillis, zone)

    /** The rows still being charged: not dismissed, ended or [probablyStopped]. */
    fun running(subscriptions: List<Subscription>, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): List<Subscription> =
        subscriptions.filter { it.counts() && !probablyStopped(it, nowMillis, zone) }

    /** Neither removed nor ended by the user. */
    private fun Subscription.counts(): Boolean = !dismissed && endedAtMillis == null

    /** One entry per currency, biggest first. Dismissed and ended rows are ignored. */
    fun byCurrency(subscriptions: List<Subscription>): List<Total> =
        subscriptions.filter { it.counts() }
            .groupBy { it.currencyCode.uppercase() }
            .map { (currency, rows) ->
                Total(
                    currency,
                    rows.fold(BigDecimal.ZERO) { acc, s -> acc + monthly(s) },
                    rows.fold(BigDecimal.ZERO) { acc, s -> acc + yearly(s) },
                )
            }
            .sortedByDescending { it.perMonth }
}

/** Probably stopped / overdue / due this week / later, each soonest first. */
object SubscriptionGroups {

    data class Groups(
        val overdue: List<Subscription>,
        val thisWeek: List<Subscription>,
        val later: List<Subscription>,
        /** No charge for over a whole extra cycle ([SubscriptionTotals.probablyStopped]): asked about, not counted. */
        val stopped: List<Subscription> = emptyList(),
    ) {
        /** What the totals count. */
        val running: List<Subscription> get() = overdue + thisWeek + later
    }

    fun group(subscriptions: List<Subscription>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Groups {
        fun days(s: Subscription) = ChronoUnit.DAYS.between(today, Instant.ofEpochMilli(s.nextDueDateMillis).atZone(zone).toLocalDate())
        val now = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val (stopped, sorted) = subscriptions.sortedBy { it.nextDueDateMillis }
            .partition { SubscriptionTotals.probablyStopped(it, now, zone) }
        return Groups(
            stopped = stopped,
            overdue = sorted.filter { days(it) < 0 },
            thisWeek = sorted.filter { days(it) in 0..7 },
            later = sorted.filter { days(it) > 7 },
        )
    }
}

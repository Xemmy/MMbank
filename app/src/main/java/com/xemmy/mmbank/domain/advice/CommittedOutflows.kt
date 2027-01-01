package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.intelligence.UpcomingPayments
import java.math.BigDecimal

/**
 * Money already spoken for: everything in the Upcoming payments list (bills, subscriptions,
 * card dues, Pay Later, loan instalments) that falls due within a number of days, overdue
 * included. One total, shared by Home's safe-to-spend and the advice engine, so they cannot
 * disagree. Pure and JVM-testable.
 */
object CommittedOutflows {

    /** [unconverted] counts items left out because their currency has no exchange rate. */
    data class Total(val amount: Double, val unconverted: Int)

    /** Items with `daysUntil <= withinDays`. [toBase] converts an amount and its currency, or null. */
    fun dueWithin(
        items: List<UpcomingPayments.Item>,
        withinDays: Long,
        toBase: (BigDecimal, String) -> Double?,
    ): Total {
        var sum = 0.0
        var skipped = 0
        items.filter { it.daysUntil <= withinDays }.forEach { item ->
            val amount = item.amount ?: return@forEach
            val value = toBase(amount, item.currencyCode)
            if (value == null) skipped++ else sum += value
        }
        return Total(sum, skipped)
    }
}

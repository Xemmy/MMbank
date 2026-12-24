package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.model.Bill
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * How many days a bill has left, for the Bills screen and the Plan tab. Which ones to remind about
 * is decided with every other payment, in [com.xemmy.mmbank.domain.notify.PaymentReminders].
 */
object BillReminders {

    /**
     * Calendar days from today until the bill is due, in [zone]: 0 = today, 1 = tomorrow, negative once
     * overdue. Calendar days, not elapsed 24-hour blocks: a due date stored at midnight read
     * "due today" the day before and "overdue by 1d" on the day itself. Matches
     * [UpcomingPayments], so every screen names the same day.
     */
    fun daysUntil(bill: Bill, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long = ChronoUnit.DAYS.between(
        Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate(),
        Instant.ofEpochMilli(bill.nextDueDateMillis).atZone(zone).toLocalDate(),
    )
}

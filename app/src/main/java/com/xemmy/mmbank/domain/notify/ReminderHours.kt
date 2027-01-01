package com.xemmy.mmbank.domain.notify

import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * When reminders may speak (0.201.0). A daily check used to run at whatever hour its switch was
 * turned on, and Android let it drift from there, so "Rent due tomorrow" could come at 3 at night.
 * Every check now asks to be run next at [SEND_AT], and one that still lands in the quiet hours
 * says nothing: the morning's run does. Pure and JVM-testable.
 */
object ReminderHours {

    val SEND_AT: LocalTime = LocalTime.of(9, 0)

    /** From here until [QUIET_UNTIL] no reminder is shown. */
    val QUIET_FROM: LocalTime = LocalTime.of(21, 0)
    val QUIET_UNTIL: LocalTime = LocalTime.of(8, 0)

    fun isQuiet(time: LocalTime): Boolean = time >= QUIET_FROM || time < QUIET_UNTIL

    /** The first [SEND_AT] after [now], on the phone's own clock. */
    fun nextRun(now: ZonedDateTime): ZonedDateTime {
        val today = now.toLocalDate().atTime(SEND_AT).atZone(now.zone)
        return if (now.isBefore(today)) today else now.toLocalDate().plusDays(1).atTime(SEND_AT).atZone(now.zone)
    }
}

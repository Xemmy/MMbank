package com.xemmy.mmbank.data.notify

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import com.xemmy.mmbank.domain.notify.ReminderHours
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Keeps the daily reminder checks at 9 in the morning (0.201.0, [ReminderHours]). A plain daily
 * job runs 24 hours after the last one, so it stays at the hour its switch was turned on and slips
 * later with every run the phone postpones. Here each check sets its own next one ([runNextMorning]).
 *
 * Nothing is scheduled while a reminder's switch is off, so the app keeps its promise of no
 * background work nobody asked for.
 */
object ReminderSchedule {

    /** Starts the check named [name] unless it is already planned; the first one runs right away. */
    fun ensure(context: Context, name: String, worker: Class<out ListenableWorker>) {
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.KEEP, daily(worker).build())
    }

    /** Moves the next run to the coming morning; called by the check itself, as it ends. */
    fun runNextMorning(context: Context, name: String, worker: Class<out ListenableWorker>, now: ZonedDateTime = ZonedDateTime.now()) {
        val next = daily(worker).setNextScheduleTimeOverride(ReminderHours.nextRun(now).toInstant().toEpochMilli()).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.UPDATE, next)
    }

    fun cancel(context: Context, name: String) {
        WorkManager.getInstance(context).cancelUniqueWork(name)
    }

    private fun daily(worker: Class<out ListenableWorker>) = PeriodicWorkRequest.Builder(worker, 1, TimeUnit.DAYS)
}

package com.xemmy.mmbank.data.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.xemmy.mmbank.MMBankApp
import com.xemmy.mmbank.data.prefs.AppPreferences
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.notify.ReminderHours
import com.xemmy.mmbank.util.NotificationPermission
import java.time.LocalTime

/**
 * One daily check behind a switch in Settings → Notifications (0.201.0): what the four of them
 * share. It reads the local database and touches no network; it says nothing while its switch is
 * off, at night ([ReminderHours]) or without the permission, and leaves what it remembers as sent
 * alone then, so the reminder still comes. It always ends well: a missed reminder must never
 * become a retry storm.
 *
 * The class names of its children are stored with the work Android has planned: don't rename or
 * move them.
 */
abstract class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    /** The unique name this check is planned under. */
    protected abstract val workName: String

    protected abstract fun isOn(preferences: AppPreferences): Boolean

    protected abstract suspend fun remind(container: AppContainer)

    final override suspend fun doWork(): Result {
        val container = (applicationContext as? MMBankApp)?.container ?: return Result.success()
        if (!isOn(container.preferences)) return Result.success()
        if (!ReminderHours.isQuiet(LocalTime.now()) && NotificationPermission.granted(applicationContext)) {
            runCatching { remind(container) }.onFailure { container.recordError(workName, it) }
        }
        // Switched off meanwhile: planning the next run would bring the check back.
        if (!isStopped && isOn(container.preferences)) {
            runCatching { ReminderSchedule.runNextMorning(applicationContext, workName, javaClass) }
                .onFailure { container.recordError(workName, it) }
        }
        return Result.success()
    }
}

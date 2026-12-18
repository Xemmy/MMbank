package com.xemmy.mmbank.data.advice

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.xemmy.mmbank.MMBankApp
import com.xemmy.mmbank.util.NotificationPermission
import com.xemmy.mmbank.util.NudgeNotificationHelper
import java.time.LocalDate

/**
 * Opt-in payday "pay yourself first" reminder (Money coach H5, see
 * [com.xemmy.mmbank.domain.advice.PaydayReminder]). Daily periodic work behind its own Settings
 * toggle, off by default; a local DB read, no network. It sends once per pay cycle, and the day is
 * recorded only when the notification can be shown. Fails silently like the other periodic workers.
 */
class PaydayReminderWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as? MMBankApp)?.container ?: return Result.success()
        val prefs = container.preferences
        if (!prefs.paydayRemindersEnabled) return Result.success()
        if (!NotificationPermission.granted(applicationContext)) return Result.success()
        runCatching {
            val today = LocalDate.now()
            val due = container.paydayReminderDue(today) ?: return@runCatching
            NudgeNotificationHelper.postPayday(applicationContext, due.amount, prefs.defaultCurrency)
            prefs.paydayReminderLastSentDay = today.toEpochDay()
        }.onFailure { container.recordError("PaydayReminderWorker", it) }
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "payday_reminder"
    }
}

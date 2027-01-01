package com.xemmy.mmbank.data.advice

import android.content.Context
import androidx.work.WorkerParameters
import com.xemmy.mmbank.data.notify.ReminderWorker
import com.xemmy.mmbank.data.prefs.AppPreferences
import com.xemmy.mmbank.di.AppContainer

/**
 * Opt-in payday "pay yourself first" reminder (Money coach H5, see
 * [com.xemmy.mmbank.domain.advice.PaydayReminder]), once per pay cycle. This is the morning check;
 * a salary captured during the day reminds right then ([AppContainer.sendPaydayReminder] is the
 * one way to send it).
 */
class PaydayReminderWorker(context: Context, params: WorkerParameters) : ReminderWorker(context, params) {

    override val workName get() = WORK_NAME
    override fun isOn(preferences: AppPreferences) = preferences.paydayRemindersEnabled
    override suspend fun remind(container: AppContainer) = container.sendPaydayReminder()

    companion object {
        const val WORK_NAME = "payday_reminder"
    }
}

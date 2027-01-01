package com.xemmy.mmbank.data.bills

import android.content.Context
import androidx.work.WorkerParameters
import com.xemmy.mmbank.data.notify.ReminderWorker
import com.xemmy.mmbank.data.prefs.AppPreferences
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.notify.PaymentReminders

/**
 * The opt-in "Bills and payments due" check: bills, card payments, Pay Later payments and loan
 * payments, a few days before and again on the day ([PaymentReminders]).
 */
class BillReminderWorker(context: Context, params: WorkerParameters) : ReminderWorker(context, params) {

    override val workName get() = WORK_NAME
    override fun isOn(preferences: AppPreferences) = preferences.billRemindersEnabled
    override suspend fun remind(container: AppContainer) = container.paymentAlerts.remind(PaymentReminders.Stream.PAYMENTS)

    companion object {
        const val WORK_NAME = "bill_due_reminders"
    }
}

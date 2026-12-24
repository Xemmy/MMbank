package com.xemmy.mmbank.data.subscription

import android.content.Context
import androidx.work.WorkerParameters
import com.xemmy.mmbank.data.notify.ReminderWorker
import com.xemmy.mmbank.data.prefs.AppPreferences
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.notify.PaymentReminders

/** The opt-in "Subscription renewals" check: once, a few days before each renewal ([PaymentReminders]). */
class SubscriptionReminderWorker(context: Context, params: WorkerParameters) : ReminderWorker(context, params) {

    override val workName get() = WORK_NAME
    override fun isOn(preferences: AppPreferences) = preferences.subscriptionRemindersEnabled
    override suspend fun remind(container: AppContainer) = container.paymentAlerts.remind(PaymentReminders.Stream.SUBSCRIPTIONS)

    companion object {
        const val WORK_NAME = "subscription_renewal_reminders"
    }
}

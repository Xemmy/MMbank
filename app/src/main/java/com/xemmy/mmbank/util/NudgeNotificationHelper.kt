package com.xemmy.mmbank.util

import android.app.NotificationChannel
import com.xemmy.mmbank.R
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import com.xemmy.mmbank.domain.advice.PaydayReminder
import com.xemmy.mmbank.domain.advice.SpendAlert
import com.xemmy.mmbank.domain.notify.AlertKind
import com.xemmy.mmbank.ui.util.asMoney

/**
 * Posts the Money coach's opt-in nudges (H5): the "big spending day" alert and the payday
 * "pay yourself first" reminder, each on its own channel so the user can silence one in the
 * system settings. The words come from the pure [SpendAlert] and [PaydayReminder]. Fails
 * silently on every error, like the other alert helpers.
 */
object NudgeNotificationHelper {
    private const val SPEND_DAY_CHANNEL = "spend_day"
    private const val PAYDAY_CHANNEL = "payday_reminder"

    /** After the weekly digest (9600). One of each at a time: a new one replaces the old. */
    private const val SPEND_DAY_ID = 9700
    private const val PAYDAY_ID = 9710

    fun postSpendDay(context: Context, day: SpendAlert.Day, currencyCode: String) {
        val title = context.getString(R.string.alert_spend_day_title)
        val text = context.getString(
            R.string.alert_spend_day_text,
            day.spentToday.asMoney(currencyCode), day.dailyAverage.asMoney(currencyCode),
        )
        ensureChannel(
            context, SPEND_DAY_CHANNEL, context.getString(R.string.channel_spend_day_name),
            context.getString(R.string.channel_spend_day_about),
        )
        post(context, SPEND_DAY_CHANNEL, SPEND_DAY_ID, AlertKind.SPEND_DAY, title, text)
    }

    fun postPayday(context: Context, amount: Double?, currencyCode: String) {
        val what = amount?.let { context.getString(R.string.alert_payday_move_amount, it.asMoney(currencyCode)) }
            ?: context.getString(R.string.alert_payday_move_savings)
        val title = context.getString(R.string.alert_payday_title)
        val text = context.getString(R.string.alert_payday_text, what)
        ensureChannel(
            context, PAYDAY_CHANNEL, context.getString(R.string.channel_payday_name),
            context.getString(R.string.channel_payday_about),
        )
        post(context, PAYDAY_CHANNEL, PAYDAY_ID, AlertKind.PAYDAY, title, text)
    }

    private fun post(context: Context, channel: String, id: Int, kind: AlertKind, title: String, text: String) {
        if (!NotificationPermission.granted(context)) return
        runCatching {
            val notification = AlertNotifications.build(context, channel, id, kind, title = title, text = text)
            NotificationManagerCompat.from(context).notify(id, notification)
        }
    }

    private fun ensureChannel(context: Context, id: String, name: String, about: String) {
        if (Build.VERSION.SDK_INT < 26) return
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(id) != null) return
            manager.createNotificationChannel(
                NotificationChannel(id, name, NotificationManager.IMPORTANCE_DEFAULT).apply { description = about }
            )
        }
    }
}

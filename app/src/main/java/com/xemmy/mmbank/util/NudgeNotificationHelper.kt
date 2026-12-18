package com.xemmy.mmbank.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.xemmy.mmbank.R
import com.xemmy.mmbank.domain.advice.PaydayReminder
import com.xemmy.mmbank.domain.advice.SpendAlert
import com.xemmy.mmbank.ui.MainActivity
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
        val (title, text) = SpendAlert.message(day) { it.asMoney(currencyCode) }
        ensureChannel(
            context, SPEND_DAY_CHANNEL, "Big spending days",
            "When a day's spending passes twice your usual daily spending.",
        )
        post(context, SPEND_DAY_CHANNEL, SPEND_DAY_ID, title, text)
    }

    fun postPayday(context: Context, amount: Double?, currencyCode: String) {
        val (title, text) = PaydayReminder.message(amount) { it.asMoney(currencyCode) }
        ensureChannel(
            context, PAYDAY_CHANNEL, "Payday reminders",
            "On payday: a reminder to move your savings first.",
        )
        post(context, PAYDAY_CHANNEL, PAYDAY_ID, title, text)
    }

    private fun post(context: Context, channel: String, id: Int, title: String, text: String) {
        if (!NotificationPermission.granted(context)) return
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, notification) }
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

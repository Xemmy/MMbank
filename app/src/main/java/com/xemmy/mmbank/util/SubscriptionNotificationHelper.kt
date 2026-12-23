package com.xemmy.mmbank.util

import android.Manifest
import com.xemmy.mmbank.R
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.xemmy.mmbank.domain.intelligence.SubscriptionReminders
import com.xemmy.mmbank.domain.model.Subscription
import com.xemmy.mmbank.domain.notify.AlertKind
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.asMoney
import com.xemmy.mmbank.ui.util.days

/**
 * Posts the "this subscription renews soon" local notification for the opt-in
 * reminder worker (see
 * [com.xemmy.mmbank.data.subscription.SubscriptionReminderWorker]).
 *
 * Fails silently on every non-fatal condition, the same stance as
 * [BudgetNotificationHelper] and [CategoryBudgetNotificationHelper].
 */
object SubscriptionNotificationHelper {
    private const val CHANNEL_ID = "subscription_renewals"

    /** Offset clear of the budget families (9001 / 9100+), keyed per subscription. */
    private const val NOTIFICATION_ID_BASE = 9200

    fun postRenewalReminder(context: Context, subscription: Subscription, nowMillis: Long) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        ensureChannel(context)

        val days = SubscriptionReminders.daysUntil(subscription, nowMillis)
        val title = when {
            days < 0L -> context.sentence(R.string.alert_sub_overdue, subscription.merchant, Say.of(context).days(-days))
            days == 0L -> context.sentence(R.string.alert_sub_today, subscription.merchant)
            days == 1L -> context.sentence(R.string.alert_sub_tomorrow, subscription.merchant)
            else -> context.sentence(R.string.alert_sub_in_days, subscription.merchant, Say.of(context).days(days))
        }
        val amount = subscription.averageAmount.asMoney(subscription.currencyCode)
        val text = buildString {
            append(context.sentence(R.string.alert_title_amount, title, amount))
            subscription.previousAmount?.let { previous ->
                append(context.sentence(R.string.alert_sub_price_changed, previous.asMoney(subscription.currencyCode)))
            }
        }

        val id = NOTIFICATION_ID_BASE + subscription.id.toInt()
        runCatching {
            val notification = AlertNotifications.build(
                context, CHANNEL_ID, id, AlertKind.SUBSCRIPTION,
                title = title, text = text,
            )
            NotificationManagerCompat.from(context).notify(id, notification)
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.channel_subscription_renewals_name), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.channel_subscription_renewals_about)
            }
        )
    }
}

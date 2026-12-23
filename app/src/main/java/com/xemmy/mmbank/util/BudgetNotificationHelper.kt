package com.xemmy.mmbank.util

import com.xemmy.mmbank.R
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import com.xemmy.mmbank.domain.budget.DailyBudgetAlert
import com.xemmy.mmbank.domain.notify.AlertKind
import com.xemmy.mmbank.ui.util.asMoney

/**
 * Posts the "over today's budget" / "over this month's budget" local notification (see
 * [com.xemmy.mmbank.di.AppContainer]'s post-insert pacing check). Fails
 * silently -- no permission, no channel support, whatever -- same stance as
 * every other background-path integration in this app: a missed notification
 * must never crash or block the capture pipeline.
 */
object BudgetNotificationHelper {
    private const val CHANNEL_ID = "daily_budget_pacing"
    private const val NOTIFICATION_ID = 9001

    /** [merchant] is where the payment that crossed the limit was made; amounts are in [currency]. */
    fun postOverspendAlert(context: Context, merchant: String?, alert: DailyBudgetAlert, currency: String) {
        if (!NotificationPermission.granted(context)) return
        ensureChannel(context)

        val payment = merchant ?: context.getString(R.string.alert_daily_this_payment)
        val (titleRes, text) = when (alert) {
            is DailyBudgetAlert.TodayOver -> R.string.alert_daily_over_title to context.sentence(
                R.string.alert_daily_today_over_text, payment,
                alert.spentToday.asMoney(currency), alert.over.asMoney(currency), alert.allowance.asMoney(currency),
            )
            is DailyBudgetAlert.MonthOver -> R.string.alert_daily_month_over_title to context.sentence(
                R.string.alert_daily_month_over_text, payment,
                alert.spentThisMonth.asMoney(currency), alert.over.asMoney(currency), alert.monthlyBudget.asMoney(currency),
            )
        }
        runCatching {
            val notification = AlertNotifications.build(
                context, CHANNEL_ID, NOTIFICATION_ID, AlertKind.DAILY_BUDGET,
                title = context.getString(titleRes), text = text,
            )
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.channel_daily_budget_name), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.channel_daily_budget_about)
            }
        )
    }
}

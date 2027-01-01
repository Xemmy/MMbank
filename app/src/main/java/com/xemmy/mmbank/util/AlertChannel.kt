package com.xemmy.mmbank.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.annotation.StringRes
import com.xemmy.mmbank.R

/**
 * The phone's own list of MMbank's alerts (system Settings → Notifications), one line per kind the
 * user can silence there. The ids stay as they are: a new id would come back switched on.
 */
enum class AlertChannel(
    val id: String,
    @StringRes private val title: Int,
    @StringRes private val about: Int,
    private val importance: Int = NotificationManager.IMPORTANCE_DEFAULT,
) {
    DAILY_BUDGET("daily_budget_pacing", R.string.channel_daily_budget_name, R.string.channel_daily_budget_about),
    CATEGORY_BUDGET("category_budget", R.string.channel_category_budgets_name, R.string.channel_category_budgets_about),
    SUBSCRIPTIONS("subscription_renewals", R.string.channel_subscription_renewals_name, R.string.channel_subscription_renewals_about),
    PAYMENTS_DUE("bill_due_dates", R.string.channel_bill_due_name, R.string.channel_bill_due_about),
    UNUSUAL_CHARGE("unusual_charge", R.string.channel_unusual_charges_name, R.string.channel_unusual_charges_about),
    WEEKLY_DIGEST(
        "weekly_digest", R.string.channel_weekly_digest_name, R.string.channel_weekly_digest_about,
        NotificationManager.IMPORTANCE_LOW,
    ),
    SPEND_DAY("spend_day", R.string.channel_spend_day_name, R.string.channel_spend_day_about),
    PAYDAY("payday_reminder", R.string.channel_payday_name, R.string.channel_payday_about),
    NEW_PAYMENT("new_payment", R.string.channel_new_payment_name, R.string.channel_new_payment_about),
    ;

    /**
     * Makes the channel, or gives an existing one its name in today's app language. What the user
     * chose for it on the phone (silent, off) is never touched by this.
     */
    fun create(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(id, context.getString(title), importance).apply { description = context.getString(about) },
        )
    }

    companion object {
        /** Renames the channels the phone already has, after an update or a change of language. */
        fun refreshNames(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val known = manager.notificationChannels.mapTo(mutableSetOf()) { it.id }
            entries.filter { it.id in known }.forEach { it.create(context) }
        }
    }
}

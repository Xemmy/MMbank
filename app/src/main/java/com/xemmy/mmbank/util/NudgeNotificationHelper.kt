package com.xemmy.mmbank.util

import android.content.Context
import com.xemmy.mmbank.R
import com.xemmy.mmbank.domain.advice.PaydayReminder
import com.xemmy.mmbank.domain.advice.SpendAlert
import com.xemmy.mmbank.domain.notify.AlertKind
import com.xemmy.mmbank.domain.notify.AlertTag

/**
 * Words the Money coach's opt-in nudges (H5): the "big spending day" alert ([SpendAlert]) and the
 * payday "pay yourself first" reminder ([PaydayReminder]), each on its own channel so the user can
 * silence one in the system settings. One of each at a time: a new one replaces the old.
 */
object NudgeNotificationHelper {

    fun postSpendDay(context: Context, day: SpendAlert.Day, currencyCode: String): Boolean {
        val money = AlertMoney.now(context)
        return AlertNotifications.post(
            context, AlertChannel.SPEND_DAY, AlertTag(AlertKind.SPEND_DAY),
            title = context.getString(R.string.alert_spend_day_title),
            text = context.sentence(
                R.string.alert_spend_day_text,
                money.of(day.spentToday, currencyCode), money.of(day.dailyAverage, currencyCode),
            ),
        )
    }

    fun postPayday(context: Context, amount: Double?, currencyCode: String): Boolean {
        val money = AlertMoney.now(context)
        // With Hide balances on there is no figure to name, so the sentence without one.
        val what = amount?.takeIf { !money.hides }
            ?.let { context.sentence(R.string.alert_payday_move_amount, money.of(it, currencyCode)) }
            ?: context.getString(R.string.alert_payday_move_savings)
        return AlertNotifications.post(
            context, AlertChannel.PAYDAY, AlertTag(AlertKind.PAYDAY),
            title = context.getString(R.string.alert_payday_title), text = context.sentence(R.string.alert_payday_text, what),
        )
    }
}

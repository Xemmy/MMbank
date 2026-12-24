package com.xemmy.mmbank.util

import android.content.Context
import com.xemmy.mmbank.R
import com.xemmy.mmbank.domain.budget.DailyBudgetAlert
import com.xemmy.mmbank.domain.notify.AlertKind
import com.xemmy.mmbank.domain.notify.AlertTag
import com.xemmy.mmbank.ui.util.asMoney

/**
 * Words the "over today's budget" / "over this month's budget" alert (see
 * [com.xemmy.mmbank.di.AppContainer]'s post-insert pacing check). One at a time: a new one
 * replaces the old.
 */
object BudgetNotificationHelper {

    /** [merchant] is where the payment that crossed the limit was made; amounts are in [currency]. */
    fun postOverspendAlert(context: Context, merchant: String?, alert: DailyBudgetAlert, currency: String) {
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
        AlertNotifications.post(
            context, AlertChannel.DAILY_BUDGET, AlertTag(AlertKind.DAILY_BUDGET),
            title = context.getString(titleRes), text = text,
        )
    }
}

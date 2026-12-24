package com.xemmy.mmbank.util

import android.content.Context
import com.xemmy.mmbank.R
import com.xemmy.mmbank.domain.budget.CategoryBudgetCalculator
import com.xemmy.mmbank.domain.notify.AlertKind
import com.xemmy.mmbank.domain.notify.AlertTag
import com.xemmy.mmbank.ui.util.asMoney

/**
 * Words the "this category is near / over its monthly cap" alert (see
 * [com.xemmy.mmbank.di.AppContainer]'s post-insert category-budget check). One per category, so
 * two categories passing their caps show as two alerts, and "over" replaces the same one's "nearly".
 */
object CategoryBudgetNotificationHelper {

    fun postCapAlert(
        context: Context,
        status: CategoryBudgetCalculator.CategoryBudgetStatus,
        currencyCode: String,
    ) {
        val name = "${status.category.icon} ${status.category.name}".trim()
        val title = when (status.state) {
            CategoryBudgetCalculator.BudgetState.OVER -> context.sentence(R.string.alert_cap_over_title, status.category.name)
            else -> context.sentence(R.string.alert_cap_near_title, status.category.name)
        }
        val text = when (status.state) {
            CategoryBudgetCalculator.BudgetState.OVER ->
                context.sentence(
                    R.string.alert_cap_over_text, name,
                    status.spent.asMoney(currencyCode), status.cap.asMoney(currencyCode),
                )
            else ->
                context.sentence(
                    R.string.alert_cap_near_text, name, (status.fraction * 100).toInt(),
                    status.cap.asMoney(currencyCode), status.remaining.asMoney(currencyCode),
                )
        }
        AlertNotifications.post(
            context, AlertChannel.CATEGORY_BUDGET, AlertTag(AlertKind.CATEGORY_CAP, status.category.id.toString()),
            title = title, text = text,
        )
    }
}

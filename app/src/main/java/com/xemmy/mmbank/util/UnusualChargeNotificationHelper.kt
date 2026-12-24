package com.xemmy.mmbank.util

import android.content.Context
import com.xemmy.mmbank.R
import com.xemmy.mmbank.domain.intelligence.SpendAnomalyDetector
import com.xemmy.mmbank.domain.notify.AlertKind
import com.xemmy.mmbank.domain.notify.AlertTag
import java.util.Locale

/**
 * Words the opt-in "unusual charge" alert (see [com.xemmy.mmbank.di.AppContainer]'s post-insert
 * check and [SpendAnomalyDetector]). One per charge.
 */
object UnusualChargeNotificationHelper {

    fun post(context: Context, anomaly: SpendAnomalyDetector.Anomaly) {
        val ratio = String.format(Locale.US, "%.1f×", anomaly.ratio)
        val money = AlertMoney.now(context)
        AlertNotifications.post(
            context, AlertChannel.UNUSUAL_CHARGE, AlertTag(AlertKind.UNUSUAL_CHARGE, anomaly.transaction.id.toString()),
            title = context.sentence(R.string.alert_unusual_title, anomaly.merchant),
            text = context.sentence(
                R.string.alert_unusual_text, money.of(anomaly.amount, anomaly.currencyCode), ratio,
                money.of(anomaly.usual, anomaly.currencyCode),
            ),
            targetId = anomaly.transaction.id,
        )
    }
}

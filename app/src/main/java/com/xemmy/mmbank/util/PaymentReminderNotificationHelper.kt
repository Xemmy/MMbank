package com.xemmy.mmbank.util

import android.content.Context
import com.xemmy.mmbank.domain.intelligence.UpcomingPayments
import com.xemmy.mmbank.domain.notify.PaymentReminderText
import com.xemmy.mmbank.domain.notify.PaymentReminders
import com.xemmy.mmbank.ui.util.Say
import java.time.LocalDate

/** Shows the reminder of a payment about to be due ([PaymentReminderText] has its words). */
object PaymentReminderNotificationHelper {

    fun post(context: Context, item: UpcomingPayments.Item, today: LocalDate, silentUpdate: Boolean = false): Boolean {
        val say = Say.of(context)
        return AlertNotifications.post(
            context,
            if (item.kind == UpcomingPayments.Kind.SUBSCRIPTION) AlertChannel.SUBSCRIPTIONS else AlertChannel.PAYMENTS_DUE,
            PaymentReminders.tagOf(item),
            title = PaymentReminderText.title(item, say),
            text = PaymentReminderText.text(item, today, AlertMoney.now(context), say),
            targetId = item.sourceId.takeIf { it > 0 },
            silentUpdate = silentUpdate,
        )
    }
}

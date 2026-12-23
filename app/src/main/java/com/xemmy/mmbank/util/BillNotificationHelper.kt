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
import com.xemmy.mmbank.domain.account.CardPaymentReminders
import com.xemmy.mmbank.domain.intelligence.BillReminders
import com.xemmy.mmbank.domain.model.Bill
import com.xemmy.mmbank.domain.notify.AlertKind
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.asMoney
import com.xemmy.mmbank.ui.util.days

/**
 * Posts the "this bill is due soon" local notification for the opt-in
 * reminder worker (see [com.xemmy.mmbank.data.bills.BillReminderWorker]).
 *
 * Fails silently on every non-fatal condition, the same stance as
 * [SubscriptionNotificationHelper].
 */
object BillNotificationHelper {
    private const val CHANNEL_ID = "bill_due_dates"

    /** Offset clear of the budget (9001 / 9100+) and subscription (9200+) families, keyed per bill. */
    private const val NOTIFICATION_ID_BASE = 9300

    fun postDueReminder(context: Context, bill: Bill, nowMillis: Long) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        ensureChannel(context)

        val days = BillReminders.daysUntil(bill, nowMillis)
        val title = when {
            days < 0L -> context.sentence(R.string.alert_bill_overdue, bill.name, Say.of(context).days(-days))
            days == 0L -> context.sentence(R.string.alert_bill_today, bill.name)
            days == 1L -> context.sentence(R.string.alert_bill_tomorrow, bill.name)
            else -> context.sentence(R.string.alert_bill_in_days, bill.name, Say.of(context).days(days))
        }
        val amount = bill.amount.asMoney(bill.currencyCode)
        val text = context.sentence(R.string.alert_title_amount, title, amount)

        val id = NOTIFICATION_ID_BASE + bill.id.toInt()
        runCatching {
            val notification = AlertNotifications.build(
                context, CHANNEL_ID, id, AlertKind.BILL, title = title, text = text,
            )
            NotificationManagerCompat.from(context).notify(id, notification)
        }
    }

    /** Offset for credit-card payment reminders, keyed per card account. */
    private const val CARD_NOTIFICATION_ID_BASE = 9400

    /** "ADCB Card due in 3d — AED 1,240.00 left to pay." */
    fun postCardDueReminder(context: Context, reminder: CardPaymentReminders.CardReminder) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val days = reminder.status.daysUntilDue ?: return
        ensureChannel(context)

        val whenText = context.cardDueWhen(days)
        val amount = reminder.status.amountDue.asMoney(reminder.currencyCode)
        val text = context.sentence(R.string.alert_card_text, reminder.accountName, whenText, amount)

        val id = CARD_NOTIFICATION_ID_BASE + reminder.accountId.toInt()
        runCatching {
            val notification = AlertNotifications.build(
                context, CHANNEL_ID, id, AlertKind.CARD_DUE,
                title = context.sentence(R.string.alert_card_title, reminder.accountName, whenText), text = text,
            )
            NotificationManagerCompat.from(context).notify(id, notification)
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.channel_bill_due_name), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.channel_bill_due_about)
            }
        )
    }
}

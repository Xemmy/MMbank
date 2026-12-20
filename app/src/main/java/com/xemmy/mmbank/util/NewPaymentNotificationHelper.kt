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
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.notify.AlertKind
import com.xemmy.mmbank.domain.notify.NewPaymentAlert
import com.xemmy.mmbank.service.CategorizeActionReceiver
import com.xemmy.mmbank.ui.util.asMoney

/**
 * Posts the opt-in "new payment" alert (L7, 0.182.0): a captured payment with no category, with
 * up to two category buttons ([NewPaymentAlert.choices]) handled by [CategorizeActionReceiver],
 * and "More" to the Review list. Fails silently on every error, like the other alert helpers.
 */
object NewPaymentNotificationHelper {
    private const val CHANNEL_ID = "new_payment"

    /** After the nudges (9700+); keyed per transaction so two new payments keep two alerts. */
    private const val NOTIFICATION_ID_BASE = 9800

    fun notificationIdFor(transactionId: Long): Int = NOTIFICATION_ID_BASE + (transactionId % 100).toInt()

    fun post(context: Context, tx: Transaction, choices: List<NewPaymentAlert.Choice>, hideAmount: Boolean) {
        if (!NotificationPermission.granted(context)) return
        runCatching {
            ensureChannel(context)
            val merchant = tx.merchant?.trim().orEmpty()
            val title = if (hideAmount) {
                context.getString(R.string.alert_new_payment_title_hidden, merchant)
            } else {
                context.getString(R.string.alert_new_payment_title, tx.amount.asMoney(tx.currencyCode), merchant)
            }
            val text = context.getString(
                if (choices.isEmpty()) R.string.alert_new_payment_text_open else R.string.alert_new_payment_text,
            )
            val id = notificationIdFor(tx.id)
            val actions = choices.mapIndexed { slot, choice -> action(context, id, slot, tx.id, choice) }
            val notification = AlertNotifications.build(
                context, CHANNEL_ID, id, AlertKind.NEW_PAYMENT, title = title, text = text,
                targetId = tx.id, actions = actions,
                openLabel = context.getString(R.string.alert_new_payment_more),
            )
            NotificationManagerCompat.from(context).notify(id, notification)
        }
    }

    /** Takes the alert away once its payment has been filed. */
    fun cancel(context: Context, notificationId: Int) {
        runCatching { NotificationManagerCompat.from(context).cancel(notificationId) }
    }

    private fun action(
        context: Context,
        notificationId: Int,
        slot: Int,
        transactionId: Long,
        choice: NewPaymentAlert.Choice,
    ): NotificationCompat.Action {
        // Explicit and immutable: only this app's own receiver gets it, and nothing can change it.
        val intent = Intent(context, CategorizeActionReceiver::class.java)
            .setAction(CategorizeActionReceiver.ACTION_FILE)
            .putExtra(CategorizeActionReceiver.EXTRA_TRANSACTION_ID, transactionId)
            .putExtra(CategorizeActionReceiver.EXTRA_CATEGORY_ID, choice.categoryId)
            .putExtra(CategorizeActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        // One request code per alert and button, so a newer alert never rewrites an older one's extras.
        val pending = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + slot,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val label = "${choice.icon} ${choice.name}".trim()
        return NotificationCompat.Action.Builder(0, label, pending)
            // On a locked phone the button asks for the unlock first (Android 12+).
            .setAuthenticationRequired(true)
            .build()
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.channel_new_payment_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = context.getString(R.string.channel_new_payment_about) },
        )
    }
}

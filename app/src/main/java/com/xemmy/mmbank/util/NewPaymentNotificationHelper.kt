package com.xemmy.mmbank.util

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import com.xemmy.mmbank.R
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.notify.AlertKind
import com.xemmy.mmbank.domain.notify.AlertTag
import com.xemmy.mmbank.domain.notify.NewPaymentAlert
import com.xemmy.mmbank.service.CategorizeActionReceiver
import com.xemmy.mmbank.ui.util.asMoney

/**
 * Words the opt-in "new payment" alert (L7, 0.182.0): a captured payment with no category, with
 * up to two category buttons ([NewPaymentAlert.choices]) handled by [CategorizeActionReceiver],
 * and "More" to the Review list. One per payment.
 */
object NewPaymentNotificationHelper {

    private fun tagOf(transactionId: Long) = AlertTag(AlertKind.NEW_PAYMENT, transactionId.toString())

    fun post(context: Context, tx: Transaction, choices: List<NewPaymentAlert.Choice>, hideAmount: Boolean): Boolean {
        val merchant = tx.merchant?.trim().orEmpty()
        val title = if (hideAmount) {
            context.sentence(R.string.alert_new_payment_title_hidden, merchant)
        } else {
            context.sentence(R.string.alert_new_payment_title, tx.amount.asMoney(tx.currencyCode), merchant)
        }
        return AlertNotifications.post(
            context, AlertChannel.NEW_PAYMENT, tagOf(tx.id),
            title = title,
            text = context.getString(
                if (choices.isEmpty()) R.string.alert_new_payment_text_open else R.string.alert_new_payment_text,
            ),
            targetId = tx.id,
            actions = choices.map { action(context, tx.id, it) },
            openLabel = context.getString(R.string.alert_new_payment_more),
        )
    }

    /** Takes the alert away once its payment has been filed. */
    fun cancel(context: Context, transactionId: Long) = AlertNotifications.cancel(context, tagOf(transactionId))

    private fun action(context: Context, transactionId: Long, choice: NewPaymentAlert.Choice): NotificationCompat.Action {
        // Explicit and immutable: only this app's own receiver gets it, and nothing can change it.
        val intent = Intent(context, CategorizeActionReceiver::class.java)
            .setAction(CategorizeActionReceiver.ACTION_FILE)
            // One button per payment and category, so a newer alert never rewrites an older one's.
            .setData(Uri.fromParts("mmbank-alert", "${tagOf(transactionId).text}/${choice.categoryId}", null))
            .putExtra(CategorizeActionReceiver.EXTRA_TRANSACTION_ID, transactionId)
            .putExtra(CategorizeActionReceiver.EXTRA_CATEGORY_ID, choice.categoryId)
        val pending = PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val label = "${choice.icon} ${choice.name}".trim()
        return NotificationCompat.Action.Builder(0, label, pending)
            // On a locked phone the button asks for the unlock first (Android 12+).
            .setAuthenticationRequired(true)
            .build()
    }
}

package com.xemmy.mmbank.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.xemmy.mmbank.MMBankApp
import com.xemmy.mmbank.util.NewPaymentNotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * A category button on the new-payment alert (L7, 0.182.0). Not exported: only the alert's own
 * explicit, immutable PendingIntents reach it. Files the payment under the picked category the
 * way a pick in the app does ([com.xemmy.mmbank.di.AppContainer.fileCategoryChoice]: the row,
 * its Pay Later split, and the shop's rule), then takes the alert away.
 */
class CategorizeActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FILE) return
        val transactionId = intent.getLongExtra(EXTRA_TRANSACTION_ID, -1L)
        val categoryId = intent.getLongExtra(EXTRA_CATEGORY_ID, -1L)
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
        if (transactionId <= 0 || categoryId <= 0) return

        val container = (context.applicationContext as MMBankApp).container
        val pendingResult = goAsync()
        scope.launch {
            try {
                container.fileCategoryChoice(transactionId, categoryId)
            } catch (t: Throwable) {
                container.recordError("CategorizeActionReceiver", t)
            } finally {
                NewPaymentNotificationHelper.cancel(context, notificationId)
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_FILE = "com.xemmy.mmbank.action.FILE_CATEGORY"
        const val EXTRA_TRANSACTION_ID = "com.xemmy.mmbank.extra.TRANSACTION_ID"
        const val EXTRA_CATEGORY_ID = "com.xemmy.mmbank.extra.CATEGORY_ID"
        const val EXTRA_NOTIFICATION_ID = "com.xemmy.mmbank.extra.NOTIFICATION_ID"

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

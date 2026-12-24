package com.xemmy.mmbank.data.notify

import android.content.Context
import com.xemmy.mmbank.data.prefs.AppPreferences
import com.xemmy.mmbank.domain.intelligence.UpcomingPayments
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.notify.PaymentReminders
import com.xemmy.mmbank.domain.notify.PaymentReminders.Stream
import com.xemmy.mmbank.domain.notify.SettledAlerts
import com.xemmy.mmbank.util.AlertNotifications
import com.xemmy.mmbank.util.PaymentReminderNotificationHelper
import java.time.LocalDate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The reminders of payments about to be due (0.201.0): sends the new ones each morning, keeps the
 * words of the ones still in the phone's list true ("due in 3 days" becomes "due in 2 days"), and
 * takes away those whose payment was made. What to say and when is decided by the pure
 * [PaymentReminders] and [SettledAlerts]; this class only reads, shows and remembers.
 */
class PaymentAlerts(
    private val context: Context,
    private val preferences: AppPreferences,
    /** Every real payment still to be made, never Demo's. */
    private val upcoming: suspend () -> List<UpcomingPayments.Item>,
    private val transactions: suspend () -> List<Transaction>,
) {
    /** One at a time: two checks at once would both read "not sent yet". */
    private val lock = Mutex()

    /** The morning's reminders of one switch. */
    suspend fun remind(stream: Stream) = lock.withLock {
        val today = LocalDate.now()
        val items = upcoming()
        val sent = sentOf(stream)
        val new = PaymentReminders.pending(items, stream, sent)
            // Only what was really shown counts as sent.
            .filter { PaymentReminderNotificationHelper.post(context, it.item, today) }
        remember(stream, PaymentReminders.prune(sent + new.map { it.key }, items))

        val showing = AlertNotifications.showing(context)
        val justSaid = new.mapTo(mutableSetOf()) { it.item.key }
        items.filter { it.kind in stream.kinds && it.key !in justSaid && PaymentReminders.stageOf(it) != null }
            .filter { PaymentReminders.tagOf(it) in showing }
            .forEach { PaymentReminderNotificationHelper.post(context, it, today, silentUpdate = true) }
        clear(items)
    }

    /** Takes away the alerts whose payment is made or filed. Reads nothing while none are showing. */
    suspend fun clearSettled() {
        if (AlertNotifications.showing(context).none { it.kind in SettledAlerts.JUDGED }) return
        lock.withLock { clear(upcoming()) }
    }

    private suspend fun clear(items: List<UpcomingPayments.Item>) {
        val showing = AlertNotifications.showing(context).filterTo(mutableSetOf()) { it.kind in SettledAlerts.JUDGED }
        if (showing.isEmpty()) return
        SettledAlerts.find(showing, items, transactions()).forEach { AlertNotifications.cancel(context, it) }
    }

    private fun sentOf(stream: Stream): Set<String> = when (stream) {
        Stream.SUBSCRIPTIONS -> preferences.subscriptionRemindersSent
        Stream.PAYMENTS -> preferences.paymentRemindersSent
    }

    private fun remember(stream: Stream, keys: Set<String>) = when (stream) {
        Stream.SUBSCRIPTIONS -> preferences.subscriptionRemindersSent = keys
        Stream.PAYMENTS -> preferences.paymentRemindersSent = keys
    }
}

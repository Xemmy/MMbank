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
import com.xemmy.mmbank.domain.intelligence.SpendAnomalyDetector
import com.xemmy.mmbank.domain.notify.AlertKind
import com.xemmy.mmbank.ui.util.asMoney
import java.util.Locale

/**
 * Posts the opt-in "unusual charge" notification (see
 * [com.xemmy.mmbank.di.AppContainer]'s post-insert check and
 * [SpendAnomalyDetector]). Fails silently on every error, like the other
 * alert helpers: a missed notification must never touch the capture pipeline.
 */
object UnusualChargeNotificationHelper {
    private const val CHANNEL_ID = "unusual_charge"

    /** After the bill (9300+) and card (9400+) families; keyed per transaction. */
    private const val NOTIFICATION_ID_BASE = 9500

    fun post(context: Context, anomaly: SpendAnomalyDetector.Anomaly) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(context)

        val ratio = String.format(Locale.US, "%.1f", anomaly.ratio)
        val title = context.getString(R.string.alert_unusual_title, anomaly.merchant)
        val text = context.getString(
            R.string.alert_unusual_text, anomaly.amount.asMoney(anomaly.currencyCode), ratio,
            anomaly.usual.asMoney(anomaly.currencyCode),
        )

        val id = NOTIFICATION_ID_BASE + (anomaly.transaction.id % 1000).toInt()
        runCatching {
            val notification = AlertNotifications.build(
                context, CHANNEL_ID, id, AlertKind.UNUSUAL_CHARGE, title = title, text = text,
                targetId = anomaly.transaction.id,
            )
            NotificationManagerCompat.from(context).notify(id, notification)
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.channel_unusual_charges_name), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.channel_unusual_charges_about)
            }
        )
    }
}

package com.xemmy.mmbank.util

import android.Manifest
import com.xemmy.mmbank.R
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.xemmy.mmbank.domain.intelligence.WhatChangedDigest
import com.xemmy.mmbank.domain.intelligence.WhatChangedText
import com.xemmy.mmbank.domain.intelligence.WhatChangedWording
import com.xemmy.mmbank.domain.notify.AlertKind
import com.xemmy.mmbank.ui.util.asMoney

/**
 * Posts the weekly "what changed" notification (see
 * [com.xemmy.mmbank.data.digest.WeeklyDigestWorker]). Fails silently on every
 * error, like the other alert helpers.
 */
object WeeklyDigestNotificationHelper {
    private const val CHANNEL_ID = "weekly_digest"
    private const val NOTIFICATION_ID = 9600

    fun post(context: Context, digest: WhatChangedDigest.Digest, currencyCode: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(context)

        val wording = WhatChangedWording(
            money = { it.asMoney(currencyCode) },
            moneyIn = { amount, code -> amount.asMoney(code) },
            text = { key, args -> context.digestText(key, args) },
        )
        val headline = wording.headline(digest)
        val body = (listOf(headline) + digest.items.map { "• " + wording.item(it) }).joinToString("\n")

        runCatching {
            val notification = AlertNotifications.build(
                context, CHANNEL_ID, NOTIFICATION_ID, AlertKind.WEEKLY_DIGEST,
                title = context.digestText(WhatChangedText.TITLE, emptyList()), text = headline, bigText = body,
                priority = NotificationCompat.PRIORITY_LOW,
            )
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.channel_weekly_digest_name), NotificationManager.IMPORTANCE_LOW).apply {
                description = context.getString(R.string.channel_weekly_digest_about)
            }
        )
    }
}

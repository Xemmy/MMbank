package com.xemmy.mmbank.util

import android.content.Context
import androidx.core.app.NotificationCompat
import com.xemmy.mmbank.domain.intelligence.WhatChangedDigest
import com.xemmy.mmbank.domain.intelligence.WhatChangedText
import com.xemmy.mmbank.domain.intelligence.WhatChangedWording
import com.xemmy.mmbank.domain.notify.AlertKind
import com.xemmy.mmbank.domain.notify.AlertTag

/** Words the weekly "what changed" alert (see [com.xemmy.mmbank.data.digest.WeeklyDigestWorker]). */
object WeeklyDigestNotificationHelper {

    fun post(context: Context, digest: WhatChangedDigest.Digest, currencyCode: String): Boolean {
        val money = AlertMoney.now(context)
        val wording = WhatChangedWording(
            money = { money.of(it, currencyCode) },
            moneyIn = { amount, code -> money.of(amount, code) },
            text = { key, args -> context.digestText(key, args) },
        )
        val headline = wording.headline(digest)
        val body = (listOf(headline) + digest.items.map { "• " + wording.item(it) }).joinToString("\n")
        return AlertNotifications.post(
            context, AlertChannel.WEEKLY_DIGEST, AlertTag(AlertKind.WEEKLY_DIGEST),
            title = context.digestText(WhatChangedText.TITLE, emptyList()), text = headline, bigText = body,
            priority = NotificationCompat.PRIORITY_LOW,
        )
    }
}

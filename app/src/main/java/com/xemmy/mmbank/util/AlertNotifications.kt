package com.xemmy.mmbank.util

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.xemmy.mmbank.R
import com.xemmy.mmbank.data.prefs.AppPreferences
import com.xemmy.mmbank.domain.notify.AlertPrivacy
import com.xemmy.mmbank.domain.notify.AlertTag
import com.xemmy.mmbank.ui.MainActivity
import com.xemmy.mmbank.ui.navigation.AlertRoutes

/**
 * The one way MMbank shows an alert (J1/J2, 0.158.0; [post] since 0.201.0), so every kind gets the
 * same tap, the same lock-screen privacy and the same care:
 * - a tap opens the screen the alert is about ([AlertRoutes]), behind the app lock when it is on;
 * - while App lock or Hide balances is on ([AlertPrivacy]) the alert is secret: kept off a
 *   secure lock screen, shown in full once the phone is unlocked;
 * - nothing is shown without the permission, and a failure never reaches the caller: a missed
 *   alert must not stop a payment from being captured.
 *
 * The helpers keep only their words. The settings are read here, when the alert is posted,
 * because the helpers run from workers with no UI state.
 */
object AlertNotifications {

    /** Alerts are told apart by their [AlertTag]; Android wants a number as well. */
    private const val ID = 1

    /** Shows the alert, in place of an earlier one with the same [tag]. False when it wasn't shown. */
    @SuppressLint("MissingPermission") // asked just above, by NotificationPermission
    fun post(
        context: Context,
        channel: AlertChannel,
        tag: AlertTag,
        title: String,
        text: String,
        bigText: String = text,
        /** The row its screen opens at, when it needs one (the flagged charge's id). */
        targetId: Long? = null,
        priority: Int = NotificationCompat.PRIORITY_DEFAULT,
        /** Buttons that act without opening the app (the new-payment alert's categories). */
        actions: List<NotificationCompat.Action> = emptyList(),
        /** When set, a last button with this label that opens the same screen as a tap. */
        openLabel: String? = null,
        /** For new words on an alert already in the list: no second sound. */
        silentUpdate: Boolean = false,
    ): Boolean {
        if (!NotificationPermission.granted(context)) return false
        return runCatching {
            channel.create(context)
            val notification = build(
                context, channel, tag, title, text, bigText, targetId, priority, actions, openLabel, silentUpdate,
            )
            NotificationManagerCompat.from(context).notify(tag.text, ID, notification)
        }.isSuccess
    }

    /** Takes the alert away: what it was about is done or gone. */
    fun cancel(context: Context, tag: AlertTag) {
        runCatching { NotificationManagerCompat.from(context).cancel(tag.text, ID) }
    }

    /** MMbank's alerts the phone is showing now. */
    fun showing(context: Context): Set<AlertTag> = runCatching {
        context.getSystemService(NotificationManager::class.java)
            ?.activeNotifications.orEmpty()
            .mapNotNullTo(mutableSetOf()) { AlertTag.parse(it.tag) }
    }.getOrDefault(emptySet())

    private fun build(
        context: Context,
        channel: AlertChannel,
        tag: AlertTag,
        title: String,
        text: String,
        bigText: String,
        targetId: Long?,
        priority: Int,
        actions: List<NotificationCompat.Action>,
        openLabel: String?,
        silentUpdate: Boolean,
    ): Notification {
        val intent = Intent(context, MainActivity::class.java)
            // Only tells one alert's tap from another's; MainActivity never reads it.
            .setData(Uri.fromParts("mmbank-alert", tag.text, null))
            .addFlags(MainActivity.OPEN_FLAGS)
            .putExtra(AlertRoutes.EXTRA_KIND, tag.kind.name)
        if (targetId != null) intent.putExtra(AlertRoutes.EXTRA_ID, targetId)
        val open = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, channel.id)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setPriority(priority)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(silentUpdate)
        actions.forEach { builder.addAction(it) }
        if (openLabel != null) builder.addAction(0, openLabel, open)
        if (isPrivate(context)) builder.setVisibility(NotificationCompat.VISIBILITY_SECRET)
        return builder.build()
    }

    private fun isPrivate(context: Context): Boolean = runCatching {
        val prefs = AppPreferences(context.applicationContext)
        AlertPrivacy.isPrivate(prefs.appLockEnabled, prefs.hideBalances)
    }.getOrDefault(true)
}

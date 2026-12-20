package com.xemmy.mmbank.util

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.xemmy.mmbank.R
import com.xemmy.mmbank.data.prefs.AppPreferences
import com.xemmy.mmbank.domain.notify.AlertKind
import com.xemmy.mmbank.domain.notify.AlertPrivacy
import com.xemmy.mmbank.ui.MainActivity
import com.xemmy.mmbank.ui.navigation.AlertRoutes

/**
 * The one way MMbank builds an alert (J1/J2, 0.158.0), so every helper gets the same tap and
 * the same lock-screen privacy:
 * - a tap opens the screen the alert is about ([AlertRoutes]), behind the app lock when it is on;
 * - while App lock or Hide balances is on ([AlertPrivacy]) the alert is secret: kept off a
 *   secure lock screen, shown in full once the phone is unlocked.
 *
 * The helpers keep their own wording, channels, IDs and permission checks. The settings are read
 * here, when the alert is posted, because the helpers run from workers with no UI state.
 */
object AlertNotifications {

    fun build(
        context: Context,
        channelId: String,
        notificationId: Int,
        kind: AlertKind,
        title: String,
        text: String,
        bigText: String = text,
        /** What the alert is about, when its screen needs it (the flagged charge's id). */
        targetId: Long? = null,
        priority: Int = NotificationCompat.PRIORITY_DEFAULT,
        /** Buttons that act without opening the app (the new-payment alert's categories). */
        actions: List<NotificationCompat.Action> = emptyList(),
        /** When set, a last button with this label that opens the same screen as a tap. */
        openLabel: String? = null,
    ): Notification {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(AlertRoutes.EXTRA_KIND, kind.name)
        if (targetId != null) intent.putExtra(AlertRoutes.EXTRA_ID, targetId)
        // Keyed by the notification's own ID, so two alerts of a kind (two unusual charges)
        // keep their own extras instead of the newer one overwriting the older one's tap.
        val open = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setPriority(priority)
            .setContentIntent(open)
            .setAutoCancel(true)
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

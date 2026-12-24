package com.xemmy.mmbank.data.digest

import android.content.Context
import androidx.work.WorkerParameters
import com.xemmy.mmbank.data.notify.ReminderWorker
import com.xemmy.mmbank.data.prefs.AppPreferences
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.intelligence.WhatChangedDigest
import com.xemmy.mmbank.util.WeeklyDigestNotificationHelper
import java.time.LocalDate
import java.time.temporal.IsoFields

/**
 * Opt-in weekly "what changed" notification (see [WhatChangedDigest]). It checks every morning and
 * sends at most once per ISO week ([shouldSend]), so it comes on Monday, or on the first morning
 * after it the phone is on.
 */
class WeeklyDigestWorker(context: Context, params: WorkerParameters) : ReminderWorker(context, params) {

    override val workName get() = WORK_NAME
    override fun isOn(preferences: AppPreferences) = preferences.weeklyDigestNotificationsEnabled

    override suspend fun remind(container: AppContainer) {
        val prefs = container.preferences
        val key = weekKey(LocalDate.now())
        if (!shouldSend(isOn(prefs), prefs.weeklyDigestLastSentKey, key)) return
        val digest = container.buildWeeklyDigest() ?: return
        // Don't mark the week as sent when nothing could be shown.
        if (WeeklyDigestNotificationHelper.post(applicationContext, digest, prefs.defaultCurrency)) {
            prefs.weeklyDigestLastSentKey = key
        }
    }

    companion object {
        const val WORK_NAME = "weekly_digest"

        /** "2026-W45": the ISO week [day] falls in. */
        fun weekKey(day: LocalDate): String =
            "%04d-W%02d".format(java.util.Locale.US, day.get(IsoFields.WEEK_BASED_YEAR), day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))

        /** Opted in, and nothing sent yet this week. */
        fun shouldSend(enabled: Boolean, lastSentKey: String, thisWeekKey: String): Boolean =
            enabled && lastSentKey != thisWeekKey
    }
}

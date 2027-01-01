package com.xemmy.mmbank.ui.widgets

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * Redraws the widgets once the app lock's grace window has run out, so they
 * switch to "Locked" on time instead of at the next 30-minute system refresh.
 * Scheduled by [com.xemmy.mmbank.di.AppContainer.scheduleWidgetLock].
 */
class WidgetLockWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        WidgetRefresher.refreshAll(applicationContext)
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "widget_lock"
    }
}

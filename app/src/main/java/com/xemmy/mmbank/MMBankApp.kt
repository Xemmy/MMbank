package com.xemmy.mmbank

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.diagnostics.Diagnostics

class MMBankApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        installCrashRecorder()
        container = AppContainer(this)
        container.seedDefaultRulesOnce()
        // One-time re-read of old messages for ATM/refund/card-payment wording
        // after the transaction-kind upgrade. A no-op once it has run.
        container.reclassifyLedgerOnce()
        // One-time: existing Pay Later payments take their purchase's category and person.
        container.refileSplitsOnce()
        // One-time: loan payments captured before 0.145.0 get their name, the Loans category and their loan link.
        container.fileLoanPaymentsOnce()
        container.fileTabbyMovesOnce()
        // Re-arms the opt-in reminders that are on. Idempotent (unique work, KEEP).
        container.ensureReminders()
        // Same idempotent re-arm for the opt-in transaction-retention prune.
        container.ensureTransactionRetentionWork()
        container.ensureAutoBackupWork()
        container.startWidgetRefresh()
        container.startAlertCleanup()
        // Whole-app foreground/background transitions drive the opt-in app
        // lock (ProcessLifecycleOwner, unlike Activity onStop, doesn't fire
        // on rotation or intra-app navigation).
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                // The screen lock may have changed while we were away.
                container.refreshLockAvailability()
                container.appLock.onAppForegrounded()
                container.ratesUpdater.start()
                container.launchInApp("AutoBackup.overdue") { container.autoBackup.runIfOverdue() }
            }
            override fun onStop(owner: LifecycleOwner) {
                container.appLock.onAppBackgrounded()
                container.ratesUpdater.stop()
                container.refreshWidgets()
                container.scheduleWidgetLock()
            }
        })
    }

    /**
     * Records any crash's stack trace to a file before the process dies, so it
     * can be reviewed under Settings → Diagnostics after the app restarts.
     */
    private fun installCrashRecorder() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Diagnostics.recordCrash(this, thread.name, throwable)
            previous?.uncaughtException(thread, throwable)
        }
    }
}

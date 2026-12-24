package com.xemmy.mmbank.data.backup

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.xemmy.mmbank.MMBankApp
import kotlinx.coroutines.CancellationException

/**
 * Daily work for the opt-in weekly encrypted backup: does nothing until one is due, then [AutoBackup] saves
 * it. A failure is remembered there (Settings and Home show it) and tried again the next day; nothing is
 * sent over the network.
 */
class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as? MMBankApp)?.container ?: return Result.success()
        try {
            container.autoBackup.run()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            container.recordError("AutoBackupWorker", e)
        }
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "auto_backup"
    }
}

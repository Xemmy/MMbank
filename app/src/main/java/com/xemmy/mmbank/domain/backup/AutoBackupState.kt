package com.xemmy.mmbank.domain.backup

import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.dates

/** What the automatic backup keeps between runs; the app's settings hold it. */
interface AutoBackupMemory {
    var autoBackupEnabled: Boolean
    var autoBackupFolderUri: String
    var autoBackupLastAt: Long
    var autoBackupStatus: String
    var lastBackupAt: Long
}

/** How the automatic backup is doing, for the backup page, the Settings menu and Home. */
data class AutoBackupState(
    val enabled: Boolean = false,
    /** When the last automatic backup was saved (0 = never). */
    val lastAutoAt: Long = 0L,
    /** When the last backup of any kind was saved (0 = never). */
    val lastAnyAt: Long = 0L,
    /** The stored outcome of the last try ([AutoBackupPolicy.SAVED] / [AutoBackupPolicy.FAILED]). */
    val status: String = "",
    val running: Boolean = false,
) {
    /** Why the last try failed, or null when it is off or worked. */
    val failure: SaveFailure?
        get() = status.takeIf { enabled && it.startsWith(AutoBackupPolicy.FAILED) }
            ?.let { SaveFailure.fromStored(it.removePrefix(AutoBackupPolicy.FAILED)) }

    /**
     * Whether Home should say so. One failed try is not news (the memory card was out, the next day works):
     * only when the newest automatic copy is more than a day past its week, or there has never been one.
     */
    fun needsAttention(nowMillis: Long, snoozedUntil: Long = 0L): Boolean =
        failure != null && nowMillis >= snoozedUntil &&
            AutoBackupPolicy.isDue(lastAutoAt, nowMillis, AutoBackupPolicy.INTERVAL_DAYS + LATE_DAYS)

    /** What went wrong and which copy there still is: "There isn't enough free space. … Last one saved: 3 Dec 2026." */
    fun failureText(say: Say = Say.English): String? = failure?.let { why ->
        val last = if (lastAutoAt > 0L) {
            say("auto_backup_last_good", "Last one saved: %1\$s.", say.dates().date(lastAutoAt))
        } else {
            say("auto_backup_none_yet", "None has been saved yet.")
        }
        "${why.text(say)} $last"
    }

    /** The line under the switch on the backup page; null when there is nothing to say yet. */
    fun line(say: Say = Say.English): String? = when {
        !enabled -> null
        running -> say("auto_backup_running", "Saving a backup…")
        failure != null -> null // said at the top of the page, with what to do
        lastAutoAt > 0L -> say("auto_backup_last", "Last automatic backup: %1\$s", say.dates().dateTime(lastAutoAt))
        else -> null
    }

    private companion object {
        const val LATE_DAYS = 2
    }
}

package com.xemmy.mmbank.domain.backup

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Rules for the opt-in automatic encrypted backup: when one is due, what the file is called and which
 * older automatic files to remove. Pure and JVM-testable; the worker does the I/O.
 *
 * Only files named by [fileName] are ever listed for removal, so a backup the user saved by hand into the
 * same folder is never touched.
 */
object AutoBackupPolicy {
    const val INTERVAL_DAYS = 7
    const val KEEP = 4
    const val MIN_PASSWORD_LENGTH = 6

    /** How the last attempt went is stored in English, one of these and then the file name or a [SaveFailure] by name. */
    const val SAVED = "Saved "
    const val FAILED = "Last attempt failed: "
    private const val DAY_MILLIS = 24L * 60 * 60 * 1000
    private const val PREFIX = "mmbank-auto-"
    private const val SUFFIX = ".mmb"
    private const val DAY_LENGTH = 8
    private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")
    /** Storage apps add " (1)" when the name is taken. */
    private val NAME = Regex("""^mmbank-auto-\d{8}-\d{4}( \(\d+\))?\.mmb$""")

    /** Never backed up (0), or the last one is a full interval old. A clock that moved backwards backs up again. */
    fun isDue(lastAutoBackupAt: Long, nowMillis: Long, intervalDays: Int = INTERVAL_DAYS): Boolean =
        lastAutoBackupAt <= 0L ||
            lastAutoBackupAt > nowMillis ||
            nowMillis - lastAutoBackupAt >= intervalDays * DAY_MILLIS

    fun fileName(nowMillis: Long, zone: ZoneId): String =
        PREFIX + STAMP.format(Instant.ofEpochMilli(nowMillis).atZone(zone)) + SUFFIX

    fun isAutoFile(name: String): Boolean = NAME.matches(name)

    /**
     * The automatic files to delete. Kept are the newest [keep] files, and the newest file of each of the
     * newest [keep] days: tapping "Back up now" a few times must not push out the older weeks.
     */
    fun toDelete(names: List<String>, keep: Int = KEEP): List<String> {
        val count = keep.coerceAtLeast(1)
        val newestFirst = names.filter(::isAutoFile).sortedDescending()
        val kept = newestFirst.take(count) + newestFirst.distinctBy(::dayOf).take(count)
        return newestFirst - kept.toSet()
    }

    private fun dayOf(name: String): String = name.removePrefix(PREFIX).take(DAY_LENGTH)

    /** Whether auto backup can be switched on: a folder and a password long enough. */
    fun canEnable(folderUri: String?, password: String): Boolean =
        !folderUri.isNullOrBlank() && password.length >= MIN_PASSWORD_LENGTH
}

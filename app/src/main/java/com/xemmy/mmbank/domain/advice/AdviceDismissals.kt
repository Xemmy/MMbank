package com.xemmy.mmbank.domain.advice

/**
 * Which advice cards the user waved away. A map of advice key to the time it hides until;
 * [FOREVER] (0) means "not for me". Pure; storage is a string (see [encode]) because the
 * preferences hold no maps.
 */
object AdviceDismissals {

    const val FOREVER = 0L
    const val SNOOZE_DAYS = 30L
    private const val DAY_MILLIS = 24L * 60 * 60 * 1000

    fun isHidden(map: Map<String, Long>, key: String, nowMillis: Long): Boolean {
        val until = map[key] ?: return false
        return until == FOREVER || nowMillis < until
    }

    fun snooze(map: Map<String, Long>, key: String, nowMillis: Long, days: Long = SNOOZE_DAYS): Map<String, Long> =
        map + (key to nowMillis + days * DAY_MILLIS)

    fun dismiss(map: Map<String, Long>, key: String): Map<String, Long> = map + (key to FOREVER)

    /** Drops snoozes that have run out, so the stored list does not grow forever. */
    fun prune(map: Map<String, Long>, nowMillis: Long): Map<String, Long> =
        map.filterValues { it == FOREVER || it > nowMillis }

    /** One `key=until` per line. Keys never hold `=` or a line break (see [cleanKey]). */
    fun encode(map: Map<String, Long>): String =
        map.entries.sortedBy { it.key }.joinToString("\n") { "${cleanKey(it.key)}=${it.value}" }

    /** Never throws: unreadable lines are skipped. */
    fun decode(raw: String?): Map<String, Long> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, Long>()
        raw.lineSequence().forEach { line ->
            val i = line.lastIndexOf('=')
            if (i <= 0) return@forEach
            val until = line.substring(i + 1).trim().toLongOrNull() ?: return@forEach
            if (until < 0) return@forEach
            result[line.substring(0, i)] = until
        }
        return result
    }

    /** Advice keys are built from names; make sure a name cannot break the storage format. */
    fun cleanKey(key: String): String = key.replace('=', ' ').replace('\n', ' ').replace('\r', ' ')
}

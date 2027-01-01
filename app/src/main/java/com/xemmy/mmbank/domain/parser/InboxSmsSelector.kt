package com.xemmy.mmbank.domain.parser

/** One message read from the phone's SMS inbox. */
data class InboxSms(val sender: String, val body: String, val timestampMillis: Long)

/**
 * Picks which inbox messages are worth feeding to the parser when the user imports their SMS history:
 * only those inside the window, only ones that mention an amount with a currency (so chats and codes are
 * never read), oldest first so balances build in order, and at most [MAX] of the newest.
 */
object InboxSmsSelector {
    const val DEFAULT_DAYS = 90
    const val MAX = 3000
    private const val DAY_MILLIS = 24L * 60 * 60 * 1000

    fun select(raw: List<InboxSms>, nowMillis: Long, days: Int = DEFAULT_DAYS, max: Int = MAX): List<InboxSms> {
        val since = nowMillis - days.coerceAtLeast(1) * DAY_MILLIS
        return raw.asSequence()
            .filter { it.body.isNotBlank() && it.timestampMillis in since..nowMillis }
            .filter { CaptureLogFormatter.looksFinancial(it.body) }
            .sortedByDescending { it.timestampMillis }
            .take(max.coerceAtLeast(1))
            .sortedBy { it.timestampMillis }
            .toList()
    }
}

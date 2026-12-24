package com.xemmy.mmbank.domain.ledger

/**
 * The captures a transaction row has already absorbed (`transactions.captureCopies`, 0.144.0).
 *
 * Capture dedup lets a row take at most one copy per delivery channel (the SMS inbox, the SMS
 * app's notification, each bank app's push): a second, different message from a channel the
 * row already heard from is a second payment, never a repeat. A row stores its own channel and
 * text in `source`/`sender`/`rawMessage`; every copy merged into it later is remembered here as
 * one line `channel|textHash` ([CaptureDedupPolicy.channelKey], [CaptureText.hash]), with `|O` or
 * `|D` behind it when the copy is one [Half] of a transfer (0.203.4).
 *
 * Bookkeeping for the capture window only (hours to a few days), so it is not backed up.
 */
object CaptureCopies {

    /** At most this many remembered copies; the oldest go first. */
    const val MAX = 8

    /** Two copies are the same when channel and text are; [half] is only what is known about one. */
    class Copy(val channel: String, val textHash: String, val half: Half? = null) {
        override fun equals(other: Any?): Boolean = other is Copy && channel == other.channel && textHash == other.textHash
        override fun hashCode(): Int = 31 * channel.hashCode() + textHash.hashCode()
        override fun toString(): String = "Copy($channel, $textHash, $half)"
    }

    private const val SEPARATOR = '|'
    private const val ORDER_MARK = "O"
    private const val DEDUCTION_MARK = "D"

    fun parse(stored: String?): List<Copy> =
        stored.orEmpty().lineSequence()
            .mapNotNull { line ->
                val half = when (line.substringAfterLast(SEPARATOR).trim()) {
                    ORDER_MARK -> Half.ORDER
                    DEDUCTION_MARK -> Half.DEDUCTION
                    else -> null
                }
                val copy = if (half == null) line else line.substringBeforeLast(SEPARATOR)
                val at = copy.lastIndexOf(SEPARATOR)
                if (at <= 0) return@mapNotNull null
                val channel = copy.substring(0, at).trim()
                if (channel.isEmpty()) null else Copy(channel, copy.substring(at + 1).trim(), half)
            }
            .toList()

    /** The stored form of [copies]; null when there are none. */
    fun encode(copies: List<Copy>): String? =
        copies.takeLast(MAX)
            .joinToString("\n") { copy ->
                val mark = when (copy.half) {
                    Half.ORDER -> "$SEPARATOR$ORDER_MARK"
                    Half.DEDUCTION -> "$SEPARATOR$DEDUCTION_MARK"
                    null -> ""
                }
                "${copy.channel}$SEPARATOR${copy.textHash}$mark"
            }
            .takeIf { it.isNotEmpty() }

    /** [stored] plus [copy], unless that exact copy is already remembered; a half it didn't know is kept. */
    fun append(stored: String?, copy: Copy): String? {
        val current = parse(stored)
        val at = current.indexOf(copy)
        if (at < 0) return encode(current + copy)
        if (current[at].half != null || copy.half == null) return encode(current)
        return encode(current.toMutableList().also { it[at] = copy })
    }

    /**
     * What a payment has heard once another payment is merged into it: [copies] without its [own]
     * text and without doubles, and of two entries for one text the one that knows its half.
     */
    fun merged(copies: List<Copy>, own: Copy): List<Copy> =
        copies.filter { it != own }.groupBy { it }.map { (_, same) -> same.firstOrNull { it.half != null } ?: same.first() }
}

package com.xemmy.mmbank.domain.ledger

/**
 * The captures a transaction row has already absorbed (`transactions.captureCopies`, 0.144.0).
 *
 * Capture dedup lets a row take at most one copy per delivery channel (the SMS inbox, the SMS
 * app's notification, each bank app's push): a second, different message from a channel the
 * row already heard from is a second payment, never a repeat. A row stores its own channel and
 * text in `source`/`sender`/`rawMessage`; every copy merged into it later is remembered here as
 * one line `channel|textHash` ([CaptureDedupPolicy.channelKey], [CaptureText.hash]).
 *
 * Bookkeeping for the capture window only (hours to a few days), so it is not backed up.
 */
object CaptureCopies {

    /** At most this many remembered copies; the oldest go first. */
    const val MAX = 8

    data class Copy(val channel: String, val textHash: String)

    private const val SEPARATOR = '|'

    fun parse(stored: String?): List<Copy> =
        stored.orEmpty().lineSequence()
            .mapNotNull { line ->
                val at = line.lastIndexOf(SEPARATOR)
                if (at <= 0) return@mapNotNull null
                val channel = line.substring(0, at).trim()
                if (channel.isEmpty()) null else Copy(channel, line.substring(at + 1).trim())
            }
            .toList()

    /** The stored form of [copies]; null when there are none. */
    fun encode(copies: List<Copy>): String? =
        copies.takeLast(MAX)
            .joinToString("\n") { "${it.channel}$SEPARATOR${it.textHash}" }
            .takeIf { it.isNotEmpty() }

    /** [stored] plus [copy], unless that exact copy is already remembered. */
    fun append(stored: String?, copy: Copy): String? {
        val current = parse(stored)
        if (copy in current) return encode(current)
        return encode(current + copy)
    }
}

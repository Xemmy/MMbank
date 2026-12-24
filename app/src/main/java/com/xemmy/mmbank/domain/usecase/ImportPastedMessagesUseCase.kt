package com.xemmy.mmbank.domain.usecase

import com.xemmy.mmbank.domain.ledger.CaptureText
import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.IngestResult
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.parser.MessageDateExtractor
import com.xemmy.mmbank.domain.parser.PastedMessageSplitter
import com.xemmy.mmbank.domain.repository.TransactionRepository
import java.time.ZoneId

/**
 * Imports a blob of pasted bank messages — a backlog copied out of the SMS
 * app, typically — as if each had been captured live.
 *
 * Every message goes through the same [IngestCapturedMessageUseCase] the SMS
 * receiver and notification listener use, so rules, categorization and the
 * ignore list all behave identically; this class only decides what to feed it
 * and how to account for what came back.
 *
 * Two things differ from a live capture, both because a pasted message has no
 * arrival time of its own:
 *
 *  - **When it happened** comes from the date the bank printed in the text
 *    ([MessageDateExtractor]), falling back to [now] when there is none.
 *  - **Gate-2 AI forwarding is off** for imports (`forwardOnMiss = false`).
 *    A live capture is one unasked-for message, worth a little AI budget to
 *    read; a paste is a deliberate batch that could be hundreds at once, and
 *    draining the day's budget on it is not what pressing "Import" asks for.
 *    Unreadable messages land in [Summary.unparsed] instead.
 *  - **Duplicate detection** leans on the message text, first verbatim
 *    ([TransactionRepository.findIdByRawMessage]), then with its layout ignored
 *    (in [TransactionRepository.recordParsed]), which is what makes
 *    re-pasting the same backlog a no-op. The ±2-minute sliding window only
 *    runs for messages that state a real clock time; for a date-only or
 *    undated message it would compare fabricated timestamps and could discard
 *    a genuine second purchase of the same amount on the same day.
 */
class ImportPastedMessagesUseCase(
    private val ingest: IngestCapturedMessageUseCase,
    private val transactionRepository: TransactionRepository,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {

    /** What one paste did, in the terms the screen reports back to the user. */
    data class Summary(
        /** New transactions recorded. */
        val imported: Int = 0,
        /** Already in the ledger — same text, or the same purchase captured live. */
        val skippedDuplicates: Int = 0,
        /** Matched a muted template (see the ignore list). */
        val ignored: Int = 0,
        /** No rule recognized these as transactions. */
        val unparsed: Int = 0,
    ) {
        val total: Int get() = imported + skippedDuplicates + ignored + unparsed
    }

    /** [onProgress] hears how many messages are done, out of how many, before each one. */
    suspend operator fun invoke(blob: String, now: Long, onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }): Summary {
        var summary = Summary()
        // Messages repeated inside one paste are the same message, so the
        // first one is imported and the rest report as duplicates -- which is
        // exactly what re-running the whole paste does too.
        val seen = mutableSetOf<String>()

        val messages = PastedMessageSplitter.split(blob)
        for ((index, text) in messages.withIndex()) {
            onProgress(index, messages.size)
            summary = if (!seen.add(CaptureText.key(text)) || transactionRepository.findIdByRawMessage(text) != null) {
                summary.copy(skippedDuplicates = summary.skippedDuplicates + 1)
            } else {
                summary.fold(record(text, now))
            }
        }
        return summary
    }

    /**
     * Imports messages read from the SMS inbox (see [com.xemmy.mmbank.domain.parser.InboxSmsSelector]).
     * Unlike a paste they carry the phone's own sender and arrival time, so dedup uses the time window.
     * Same rules as a live capture, no AI forwarding.
     */
    suspend fun importInbox(
        messages: List<com.xemmy.mmbank.domain.parser.InboxSms>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Summary {
        var summary = Summary()
        val seen = mutableSetOf<String>()
        for ((index, m) in messages.withIndex()) {
            onProgress(index, messages.size)
            summary = if (!seen.add(CaptureText.key(m.body)) || transactionRepository.findIdByRawMessage(m.body) != null) {
                summary.copy(skippedDuplicates = summary.skippedDuplicates + 1)
            } else {
                val message = CapturedMessage(
                    source = TransactionSource.SMS,
                    sender = m.sender,
                    title = null,
                    body = m.body,
                    timestampMillis = m.timestampMillis,
                )
                summary.fold(ingest(message, dedupWindow = true, forwardOnMiss = false))
            }
        }
        return summary
    }

    private suspend fun record(text: String, now: Long): IngestResult {
        val stated = MessageDateExtractor.extract(text, now = now, zone = zone)
        val message = CapturedMessage(
            source = TransactionSource.PASTED,
            sender = null,
            title = null,
            body = text,
            timestampMillis = stated?.epochMillis ?: now,
        )
        return ingest(
            message,
            dedupWindow = stated?.hasTimeOfDay == true,
            // A paste is a deliberate batch, potentially hundreds of messages;
            // it must not drain the day's AI budget behind the user's back.
            forwardOnMiss = false,
        )
    }

    private fun Summary.fold(result: IngestResult): Summary = when (result) {
        is IngestResult.Inserted -> copy(imported = imported + 1)
        is IngestResult.Duplicate -> copy(skippedDuplicates = skippedDuplicates + 1)
        IngestResult.Ignored -> copy(ignored = ignored + 1)
        IngestResult.NoMatch -> copy(unparsed = unparsed + 1)
    }
}

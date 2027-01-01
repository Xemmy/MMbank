package com.xemmy.mmbank.domain.ledger

import com.xemmy.mmbank.domain.intelligence.BillDetector
import com.xemmy.mmbank.domain.model.ReportedBalanceKind
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.paylater.PayLaterProviders
import com.xemmy.mmbank.domain.paylater.TabbyMoney
import com.xemmy.mmbank.util.Digits
import java.math.BigDecimal
import java.util.Locale
import kotlin.math.abs

/**
 * Decides whether a new capture is a copy of a transaction already recorded (Improvement Plan
 * B4; reworked in 0.144.0). The DAO hands over the rows of the same amount, currency and
 * direction near the capture; this pure policy decides which, if any, is the same payment.
 *
 * **Channels.** Dedup exists because one payment reaches the app through several delivery
 * channels: the SMS inbox ([TransactionSource.SMS], whichever bank sent it), the SMS app's
 * notification of that SMS, and the bank's own app push. Every app that posts a notification is
 * its own channel ([channelKey]): Google Messages and the ADCB app are two channels even though
 * both arrive as [TransactionSource.PUSH_NOTIFICATION]. A row hears from each channel once: a
 * second, different message from a channel the row already holds is a second payment (two AED 4
 * Salik gates a minute apart); only an identical redelivery merges ([CaptureCopies] remembers
 * which channels a row has absorbed). "Identical" ignores layout ([CaptureText]).
 *
 * **Halves of a transfer** (0.203.4). A bank can report one transfer as an order and then as a
 * deduction ([TransferHalf]): different texts from one channel for one payment. So a row takes one
 * text per channel *and half*, the two halves may be [TRANSFER_WINDOW_MILLIS] apart, and the row
 * takes what only the other half says ([fromOtherHalf]). A message that is no half is judged by the
 * rules above alone.
 *
 * **Late copies.** A notification carries its delivery time. With mobile data off the bank app's
 * push trails its SMS by hours (with no signal it is the other way round), so beyond
 * [NEAR_WINDOW_MILLIS] a copy must prove it is the same payment: the same printed event time or
 * the same printed balance ([CaptureAnchors], up to [DELAYED_WINDOW_MILLIS]), or the very same
 * text (up to [MIRROR_WINDOW_MILLIS]). A late copy that proves nothing is left as its own row;
 * the Activity review offers it as a possible duplicate ([isPossibleDuplicate]).
 *
 * **Vetoes.** Known card endings that differ, printed balances (same kind) that differ, and
 * printed event times that differ are always two payments.
 *
 * Bill payments (bank SMS + provider receipt, [isBillPair], up to [BILL_WINDOW_MILLIS]) and
 * Tabby installments (receipt + card charge, [isPayLaterReceiptPair], up to
 * [MIRROR_WINDOW_MILLIS]) are two different messages from one channel by nature and keep their
 * own rules, checked first.
 */
object CaptureDedupPolicy {

    /** ±2 minutes: two channels reporting one purchase. */
    const val NEAR_WINDOW_MILLIS: Long = 2 * 60 * 1000

    /** How far apart a bank deduction SMS and the provider's receipt for one bill payment may arrive. */
    const val BILL_WINDOW_MILLIS: Long = 24 * 60 * 60 * 1000

    /**
     * How late a copy with the very same text may trail the first one. The SMS keeps the
     * carrier's send time; a notification carries its delivery time, so an SMS held up by no
     * signal or flight mode arrives with the two clocks hours apart.
     */
    const val MIRROR_WINDOW_MILLIS: Long = 12 * 60 * 60 * 1000

    /**
     * How late a copy may arrive when the bank's printed time or balance ties it to the payment:
     * mobile data off abroad until the next day's Wi-Fi. The widest window the DAO searches.
     */
    const val DELAYED_WINDOW_MILLIS: Long = 72 * 60 * 60 * 1000

    /** How far apart the order and the deduction of one transfer may arrive, or print their time. */
    const val TRANSFER_WINDOW_MILLIS: Long = 15 * 60 * 1000

    /** How far apart the Activity review still offers two captures as a possible duplicate. */
    const val POSSIBLE_WINDOW_MILLIS: Long = 24 * 60 * 60 * 1000

    data class Side(
        val source: TransactionSource,
        val rawMessage: String?,
        val cardEnding: String?,
        val merchant: String? = null,
        /** Bill line already stored on the row (transactions.billRef), if any. */
        val billRef: String? = null,
        /** SMS sender or notifying app package, when known. */
        val sender: String? = null,
        /** Captures already merged into this row (transactions.captureCopies); empty for a new capture. */
        val copies: List<CaptureCopies.Copy> = emptyList(),
        /** The balance the bank printed in this message, if any. */
        val reportedBalance: BigDecimal? = null,
        val reportedBalanceKind: ReportedBalanceKind? = null,
        val direction: TransactionDirection? = null,
    ) {
        val channel: String get() = CaptureDedupPolicy.channelKey(source, sender)

        /** Which half of a transfer this side's own text is; only money going out has halves. */
        val half: Half? by lazy { if (direction == TransactionDirection.DEBIT) TransferHalf.of(rawMessage) else null }

        /** This side's own channel and text. */
        fun ownCopy(): CaptureCopies.Copy = CaptureCopies.Copy(channel, CaptureText.hash(rawMessage), half)

        /**
         * Every channel this row has heard from: its own, then each merged copy. A copy of the
         * row's own text stored before halves were remembered has the row's half.
         */
        fun heardFrom(): List<CaptureCopies.Copy> {
            val own = ownCopy()
            return listOf(own) + copies.map {
                if (it.half == null && own.half != null && it.textHash == own.textHash) {
                    CaptureCopies.Copy(it.channel, it.textHash, own.half)
                } else {
                    it
                }
            }
        }
    }

    /**
     * The delivery channel of a capture: each notifying app is its own channel; every other
     * source (the SMS inbox above all, whichever bank sent the SMS) is one channel. A push with
     * no recorded package (very old rows) is `push`, which [sameChannel] treats as any push.
     */
    fun channelKey(source: TransactionSource, sender: String?): String = when (source) {
        TransactionSource.PUSH_NOTIFICATION ->
            sender?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }?.let { "$PUSH_PREFIX$it" } ?: PUSH
        else -> source.name.lowercase(Locale.ROOT)
    }

    fun sameChannel(a: String, b: String): Boolean =
        a == b || (a == PUSH && b.startsWith(PUSH_PREFIX)) || (b == PUSH && a.startsWith(PUSH_PREFIX))

    /**
     * Whether [incoming] (captured at [incomingAt]) is a copy of the payment [existing] (captured
     * at [existingAt]) records. Both already agree in amount, currency and direction.
     */
    fun isDuplicate(existing: Side, existingAt: Long, incoming: Side, incomingAt: Long): Boolean {
        val gap = abs(existingAt - incomingAt)
        if (gap > DELAYED_WINDOW_MILLIS) return false
        if (isTabbyMove(existing, incoming)) return false
        if (endingsConflict(existing.cardEnding, incoming.cardEnding)) return false
        // A telecom / utility payment arrives as the bank's deduction SMS AND the provider's
        // receipt SMS: same channel, different text, same payment -- unless they name different lines.
        if (gap <= BILL_WINDOW_MILLIS && isBillPair(existing, incoming)) return true
        if (gap <= MIRROR_WINDOW_MILLIS && isPayLaterReceiptPair(existing, incoming)) return true
        if (balancesConflict(existing, incoming)) return false
        val half = halfToMatch(existing, incoming)
        val otherHalf = half != null && half != existing.half
        if (printedTimesConflict(existing, existingAt, incoming, incomingAt, otherHalf)) return false

        // One copy per channel and half: from a channel the row already heard this half from, only a
        // redelivery of that very message (moments later) is the same payment.
        val near = if (otherHalf) TRANSFER_WINDOW_MILLIS else NEAR_WINDOW_MILLIS
        val incomingHash = CaptureText.hash(incoming.rawMessage)
        val heardHere = existing.heardFrom().filter {
            sameChannel(it.channel, incoming.channel) && (half == null || it.half == null || it.half == half)
        }
        if (heardHere.isNotEmpty()) {
            return gap <= near && incomingHash.isNotEmpty() && heardHere.any { it.textHash == incomingHash }
        }

        // A channel, or a half, new to this row.
        if (gap <= near) return true
        if (isAnchoredCopy(existing, existingAt, incoming, incomingAt)) return true
        return gap <= MIRROR_WINDOW_MILLIS && isLateCopyOfSameText(existing, existingAt, incoming, incomingAt)
    }

    /**
     * Whether [existing] already holds [text], as its own message or as a copy merged into it,
     * layout aside ([CaptureText]). For the paste importer, which knows no arrival time.
     */
    fun holdsText(existing: Side, text: String?): Boolean {
        if (CaptureText.same(existing.rawMessage, text)) return true
        if (existing.copies.isEmpty()) return false
        val hash = CaptureText.hash(text)
        return hash.isNotEmpty() && existing.copies.any { it.textHash == hash }
    }

    /** [isDuplicate] for two captures at the same moment. */
    fun isSameTransaction(existing: Side, incoming: Side): Boolean = isDuplicate(existing, 0L, incoming, 0L)

    /**
     * The half [incoming] is to be matched as, or null to judge it as any other message: either side
     * is no half of a transfer, or the two name different people or banks.
     */
    private fun halfToMatch(existing: Side, incoming: Side): Half? =
        incoming.half?.takeIf { existing.half != null && !payeesDiffer(existing, incoming) && !sendersDiffer(existing, incoming) }

    /** Both messages name someone and the two names share no word. */
    private fun payeesDiffer(a: Side, b: Side): Boolean {
        val x = words(a.merchant)
        val y = words(b.merchant)
        return x.isNotEmpty() && y.isNotEmpty() && x.none { it in y }
    }

    private fun words(name: String?): Set<String> =
        name.orEmpty().lowercase(Locale.ROOT).split(NOT_A_WORD).filter { it.isNotEmpty() }.toSet()

    /** Both are SMS from known senders, and not the same one: two banks. */
    private fun sendersDiffer(a: Side, b: Side): Boolean =
        a.source == TransactionSource.SMS && b.source == TransactionSource.SMS &&
            !a.sender.isNullOrBlank() && !b.sender.isNullOrBlank() && !sameSender(a, b)

    /** What a payment takes from the message of its other half; a null field stays as it is. */
    data class OtherHalf(
        val merchant: String?,
        val balance: BigDecimal?,
        val balanceKind: ReportedBalanceKind?,
        /** The time the printed [balance] was true; only ever set with it. */
        val at: Long?,
    )

    /**
     * What the payment [kept] (recorded at [keptAt]) takes from [other], a message merged into it:
     * only when the two are the two halves of a transfer, and null when there is nothing to take.
     * The name, when the payment has none. The printed balance with its time, when the payment's own
     * text is the order and prints none: the balance check compares a printed balance with the
     * account at that payment's time, so the balance never moves alone.
     */
    fun fromOtherHalf(kept: Side, keptAt: Long, other: Side, otherAt: Long): OtherHalf? {
        val half = halfToMatch(kept, other) ?: return null
        if (half == kept.half) return null
        val merchant = other.merchant?.takeIf { it.isNotBlank() && kept.merchant.isNullOrBlank() }
        val takesBalance = kept.half == Half.ORDER && kept.reportedBalance == null && other.reportedBalance != null &&
            abs(keptAt - otherAt) <= TRANSFER_WINDOW_MILLIS
        if (merchant == null && !takesBalance) return null
        return OtherHalf(
            merchant = merchant,
            balance = other.reportedBalance.takeIf { takesBalance },
            balanceKind = other.reportedBalanceKind.takeIf { takesBalance },
            at = otherAt.takeIf { takesBalance },
        )
    }

    /**
     * Looser than [isDuplicate], for the Activity review only (the user confirms): another
     * channel's capture of the same amount within [POSSIBLE_WINDOW_MILLIS] that nothing says is a
     * different payment -- no conflicting card ending, printed balance or printed time, and a
     * channel the row has not heard from yet. This is the late copy that printed nothing to match on.
     */
    fun isPossibleDuplicate(existing: Side, existingAt: Long, incoming: Side, incomingAt: Long): Boolean {
        if (abs(existingAt - incomingAt) > POSSIBLE_WINDOW_MILLIS) return false
        if (isTabbyMove(existing, incoming)) return false
        if (endingsConflict(existing.cardEnding, incoming.cardEnding)) return false
        if (balancesConflict(existing, incoming)) return false
        val half = halfToMatch(existing, incoming)
        val otherHalf = half != null && half != existing.half
        if (printedTimesConflict(existing, existingAt, incoming, incomingAt, otherHalf)) return false
        // Between the two halves of a transfer, an old copy that doesn't say its half doesn't block
        // the offer: the user confirms each merge.
        return existing.heardFrom().none {
            sameChannel(it.channel, incoming.channel) && (half == null || it.half == half || (it.half == null && !otherHalf))
        }
    }

    /**
     * One side is Tabby reporting a top-up or a card payment and the other is not from Tabby: two
     * steps of the user's money, not one payment heard twice.
     */
    private fun isTabbyMove(a: Side, b: Side): Boolean {
        fun moves(s: Side) = TabbyMoney.isTopUp(TransactionDirection.CREDIT, s.rawMessage, s.sender) ||
            TabbyMoney.isCardPayment(TransactionDirection.DEBIT, s.rawMessage, s.sender)
        return (moves(a) || moves(b)) &&
            PayLaterProviders.isProviderSender(a.sender) != PayLaterProviders.isProviderSender(b.sender)
    }

    /**
     * A late copy tied to the payment by what the bank printed: the same balance (and no
     * disagreeing printed time), or the same printed event time.
     */
    private fun isAnchoredCopy(existing: Side, existingAt: Long, incoming: Side, incomingAt: Long): Boolean {
        val a = CaptureAnchors.printedTime(existing.rawMessage, existingAt)
        val b = CaptureAnchors.printedTime(incoming.rawMessage, incomingAt)
        if (CaptureAnchors.timesAgree(a, b)) return true
        return !CaptureAnchors.timesConflict(a, b) && CaptureAnchors.balancesAgree(
            existing.reportedBalance, existing.reportedBalanceKind, incoming.reportedBalance, incoming.reportedBalanceKind,
        )
    }

    /**
     * The very same text (layout aside, [CaptureText]) as a message the row holds, within
     * [MIRROR_WINDOW_MILLIS]. An SMS keeps the carrier's send time, so a notification copy of it
     * can only be later, never earlier.
     */
    private fun isLateCopyOfSameText(existing: Side, existingAt: Long, incoming: Side, incomingAt: Long): Boolean {
        val hash = CaptureText.hash(incoming.rawMessage)
        val heard = existing.heardFrom()
        if (hash.isEmpty() || heard.none { it.textHash == hash }) return false
        val existingSms = existing.source == TransactionSource.SMS
        val incomingSms = incoming.source == TransactionSource.SMS
        if (existingSms != incomingSms) {
            val lag = if (existingSms) incomingAt - existingAt else existingAt - incomingAt
            // A payment with both halves may carry the later half's time ([fromOtherHalf]).
            val bothHalves = heard.any { it.half == Half.ORDER } && heard.any { it.half == Half.DEDUCTION }
            if (lag < -(if (bothHalves) TRANSFER_WINDOW_MILLIS else NEAR_WINDOW_MILLIS)) return false
        }
        return true
    }

    private fun printedTimesConflict(a: Side, aAt: Long, b: Side, bAt: Long, otherHalf: Boolean): Boolean =
        CaptureAnchors.timesConflict(
            CaptureAnchors.printedTime(a.rawMessage, aAt),
            CaptureAnchors.printedTime(b.rawMessage, bAt),
            if (otherHalf) TRANSFER_WINDOW_MILLIS else CaptureAnchors.TIME_TOLERANCE_MILLIS,
        )

    private fun balancesConflict(a: Side, b: Side): Boolean =
        CaptureAnchors.balancesConflict(a.reportedBalance, a.reportedBalanceKind, b.reportedBalance, b.reportedBalanceKind)

    private val NOT_A_WORD = Regex("[^\\p{L}\\p{N}]+")
    private const val PUSH = "push"
    private const val PUSH_PREFIX = "push:"

    /**
     * Both messages are the same provider's payment, exactly one names a line (or both name
     * the same line), and nothing says they are two payments:
     *  - different known card endings are two cards;
     *  - a number-less bank SMS that already took a receipt's line (billRef stored, its own
     *    text names none) is already paired, so another number-less SMS is another line's payment;
     *  - two messages that both name the line and come from the same sender are two payments
     *    (one receipt per payment).
     */
    fun isBillPair(existing: Side, incoming: Side): Boolean {
        val a = BillDetector.providerKey(existing.merchant) ?: return false
        if (a != BillDetector.providerKey(incoming.merchant)) return false
        if (endingsConflict(existing.cardEnding, incoming.cardEnding)) return false
        val existingTextRef = BillDetector.accountRef(existing.rawMessage)
        val existingRef = existing.billRef ?: existingTextRef
        val incomingRef = BillDetector.accountRef(incoming.rawMessage)
        if (existingRef != null && existingTextRef == null && incomingRef == null) return false
        if (existingRef != null && incomingRef != null) {
            return existingRef == incomingRef &&
                !CaptureText.same(existing.rawMessage, incoming.rawMessage) &&
                !(existingTextRef != null && sameSender(existing, incoming))
        }
        // Two number-less bank SMS are two payments (two lines); one numbered + one plain is the pair.
        return existingRef != null || incomingRef != null
    }

    /**
     * A Tabby installment arrives as Tabby's receipt ("We received your first payment of AED
     * 234.00") AND the paying card's charge ("... AED234.00 ... at Tabby"), from whichever bank
     * the card belongs to. One payment when:
     *  - exactly one side is Tabby's receipt (two receipts, or two bank charges, are two payments);
     *  - the other side paid Tabby ([PayLaterProviders.providerOf]);
     *  - the card endings don't conflict;
     *  - a kept receipt has not already absorbed a charge: the repository then copies the card's
     *    ending onto it, and a receipt's own text never names one.
     */
    fun isPayLaterReceiptPair(existing: Side, incoming: Side): Boolean {
        val existingReceipt = PayLaterProviders.isReceipt(existing.rawMessage, existing.sender)
        val incomingReceipt = PayLaterProviders.isReceipt(incoming.rawMessage, incoming.sender)
        if (existingReceipt == incomingReceipt) return false
        val charge = if (existingReceipt) incoming else existing
        if (PayLaterProviders.providerOf(charge.merchant, charge.rawMessage, charge.sender) == null) return false
        if (existingReceipt && !existing.cardEnding.isNullOrBlank()) return false
        return !endingsConflict(existing.cardEnding, incoming.cardEnding)
    }

    private fun sameSender(a: Side, b: Side): Boolean {
        val x = a.sender?.trim().orEmpty()
        val y = b.sender?.trim().orEmpty()
        return x.isNotEmpty() && x.equals(y, ignoreCase = true)
    }

    /** True when both endings are known (digits) and neither is a suffix of the other. */
    internal fun endingsConflict(a: String?, b: String?): Boolean {
        val x = Digits.only(a)
        val y = Digits.only(b)
        if (x.isEmpty() || y.isEmpty()) return false
        return !(x.endsWith(y) || y.endsWith(x))
    }
}

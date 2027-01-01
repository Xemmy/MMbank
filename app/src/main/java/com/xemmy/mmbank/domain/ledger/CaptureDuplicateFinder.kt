package com.xemmy.mmbank.domain.ledger

import com.xemmy.mmbank.domain.intelligence.BillDetector
import com.xemmy.mmbank.domain.model.AssignmentSource
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.parser.MerchantNormalizer
import kotlin.math.abs

/**
 * Payments already recorded twice (0.144.0): one payment that reached the app through two
 * delivery channels (Google Messages and the bank's own app, an SMS and a late push...) and was
 * saved as two rows before capture dedup could tell. Found by replaying the capture-time
 * decision ([CaptureDedupPolicy.isDuplicate]) over the ledger, so the cleanup and live capture
 * agree; the user confirms each merge in Activity.
 *
 * Two tiers: [Tier.DUPLICATE] is what capture would now merge on its own; [Tier.POSSIBLE] is a
 * late copy from another channel that printed nothing to match on
 * ([CaptureDedupPolicy.isPossibleDuplicate]), offered one at a time.
 *
 * A payment the user typed in and the bank then reported is offered too ([typedMatches]), always as
 * [Tier.POSSIBLE] and always keeping the bank's row: capture itself only merges the two within
 * minutes, and a bill's "Log payment" is often followed by the SMS hours later.
 *
 * Skipped on purpose: adjustment and demo rows, two typed rows, rows a feature recorded (they carry
 * a rule name and have their own matching), bill receipts and Tabby receipts (their own cleanups),
 * and a pair where both rows are already linked to a transfer partner (merging would break a link).
 */
object CaptureDuplicateFinder {

    enum class Tier { DUPLICATE, POSSIBLE }

    /** [keep] stays; [remove] is the copy. [key] identifies the pair for "Not a duplicate". */
    data class Match(val keep: Transaction, val remove: Transaction, val tier: Tier) {
        val key: String get() = keyOf(keep.id, remove.id)
    }

    fun keyOf(a: Long, b: Long): String = "${minOf(a, b)}-${maxOf(a, b)}"

    fun find(transactions: List<Transaction>, dismissedKeys: Set<String> = emptySet()): List<Match> {
        val captures = transactions
            .filter { isCapture(it) }
            .sortedWith(compareBy({ it.timestampMillis }, { it.id }))
        val byGroup = captures.groupBy { Triple(it.amount.stripTrailingZeros(), it.currencyCode.uppercase(), it.direction) }
        val used = HashSet<Long>()
        val result = mutableListOf<Match>()
        for (group in byGroup.values) {
            if (group.size < 2) continue
            // Rows already kept, each with the copies absorbed so far (replaying capture order).
            val kept = mutableListOf<Transaction>()
            val pending = mutableListOf<Match>()
            for (row in group.sortedBy { it.id }) {
                val incoming = row.toSide()
                var matched: Transaction? = null
                var tier = Tier.DUPLICATE
                for (candidate in kept) {
                    if (candidate.id in used) continue
                    if (blocked(candidate, row, dismissedKeys)) continue
                    if (CaptureDedupPolicy.isDuplicate(candidate.toSide(), candidate.timestampMillis, incoming, row.timestampMillis)) {
                        matched = candidate
                        break
                    }
                }
                if (matched == null) {
                    for (candidate in kept) {
                        if (candidate.id in used) continue
                        if (blocked(candidate, row, dismissedKeys)) continue
                        if (CaptureDedupPolicy.isPossibleDuplicate(candidate.toSide(), candidate.timestampMillis, incoming, row.timestampMillis)) {
                            matched = candidate
                            tier = Tier.POSSIBLE
                            break
                        }
                    }
                }
                val found = matched
                if (found == null) {
                    kept += row
                    continue
                }
                val keep = preferred(found, row)
                val remove = if (keep.id == found.id) row else found
                used += remove.id
                // The survivor carries everything the removed row had heard, and what the other half
                // of a transfer knows, so a third capture is judged against both.
                val survivor = absorbed(keep, remove)
                kept.removeAll { it.id == found.id }
                kept += survivor
                pending += Match(keep, remove, tier)
            }
            result += resolveChains(pending)
        }
        val gone = result.map { it.remove.id }.toSet()
        result += typedMatches(transactions, captures.filter { it.id !in gone }, dismissedKeys)
        return result.sortedByDescending { it.keep.timestampMillis }
    }

    /**
     * [keep] as it stands once [remove] is merged into it: the captures both have heard, and what
     * the other half of a transfer adds ([CaptureDedupPolicy.fromOtherHalf]). The one version of
     * it, for the search here and the merge in the repository.
     */
    fun absorbed(keep: Transaction, remove: Transaction): Transaction {
        val own = keep.toSide()
        val other = remove.toSide()
        val taken = CaptureDedupPolicy.fromOtherHalf(own, keep.timestampMillis, other, remove.timestampMillis)
        return keep.copy(
            merchant = taken?.merchant ?: keep.merchant,
            reportedBalance = taken?.balance ?: keep.reportedBalance,
            reportedBalanceKind = if (taken?.balance != null) taken.balanceKind else keep.reportedBalanceKind,
            timestampMillis = taken?.at ?: keep.timestampMillis,
            // A row's own channel lives in source/sender, never in the copies.
            captureCopies = CaptureCopies.encode(
                CaptureCopies.merged(
                    CaptureCopies.parse(keep.captureCopies) + other.ownCopy() + CaptureCopies.parse(remove.captureCopies),
                    own.ownCopy(),
                ),
            ),
        )
    }

    /**
     * Each typed payment with the nearest captured one that looks like it: same amount, currency and
     * direction within a day, and either the same account or, when one of them has no account, the same
     * shop. Different accounts mean two payments. Each capture answers for one typed row.
     */
    private fun typedMatches(all: List<Transaction>, captures: List<Transaction>, dismissed: Set<String>): List<Match> {
        val open = captures.filter { it.linkedTransactionId == null && !it.historyOnly }.toMutableList()
        return all.filter(::isTyped).sortedBy { it.timestampMillis }.mapNotNull { typed ->
            val bank = open
                .filter { samePayment(typed, it) && keyOf(typed.id, it.id) !in dismissed }
                .minByOrNull { abs(it.timestampMillis - typed.timestampMillis) }
                ?: return@mapNotNull null
            open.remove(bank)
            Match(keep = bank, remove = typed, tier = Tier.POSSIBLE)
        }
    }

    private fun isTyped(t: Transaction): Boolean =
        !t.isDemo && t.source == TransactionSource.MANUAL && t.matchedRuleName == null &&
            t.linkedTransactionId == null && !t.historyOnly && t.kind != TransactionKind.ADJUSTMENT

    private fun samePayment(typed: Transaction, bank: Transaction): Boolean {
        if (typed.amount.compareTo(bank.amount) != 0 || typed.direction != bank.direction) return false
        if (!typed.currencyCode.equals(bank.currencyCode, ignoreCase = true)) return false
        if (!CaptureDedupPolicy.isPossibleDuplicate(bank.toSide(), bank.timestampMillis, typed.toSide(), typed.timestampMillis)) return false
        if (typed.accountId != null && bank.accountId != null) return typed.accountId == bank.accountId
        return sameShop(typed.merchant, bank.merchant)
    }

    private fun sameShop(a: String?, b: String?): Boolean {
        val biller = BillDetector.providerKey(a)
        if (biller != null && biller == BillDetector.providerKey(b)) return true
        val key = a?.let(MerchantNormalizer::key).orEmpty()
        return key.isNotEmpty() && key == b?.let(MerchantNormalizer::key)
    }

    /** A row removed by a later match was itself a survivor earlier: point those earlier matches at the final survivor. */
    private fun resolveChains(matches: List<Match>): List<Match> {
        val finalKeep = HashMap<Long, Transaction>()
        for (m in matches) finalKeep[m.remove.id] = m.keep
        fun resolve(t: Transaction): Transaction {
            var cur = t
            var hops = 0
            while (hops++ < matches.size) cur = finalKeep[cur.id] ?: break
            return cur
        }
        return matches.map { m -> m.copy(keep = resolve(m.keep)) }.filter { it.keep.id != it.remove.id }
    }

    private fun isCapture(t: Transaction): Boolean =
        !t.isDemo && (t.source == TransactionSource.SMS || t.source == TransactionSource.PUSH_NOTIFICATION) &&
            !t.rawMessage.isNullOrBlank()

    private fun blocked(a: Transaction, b: Transaction, dismissed: Set<String>): Boolean {
        if (keyOf(a.id, b.id) in dismissed) return true
        if (a.linkedTransactionId != null && b.linkedTransactionId != null) return true
        val sa = a.toSide()
        val sb = b.toSide()
        return CaptureDedupPolicy.isBillPair(sa, sb) || CaptureDedupPolicy.isPayLaterReceiptPair(sa, sb)
    }

    private fun Transaction.toSide() = CaptureDedupPolicy.Side(
        source, rawMessage, accountNumberSuffix, merchant, billRef, sender,
        copies = CaptureCopies.parse(captureCopies),
        reportedBalance = reportedBalance, reportedBalanceKind = reportedBalanceKind,
        direction = direction,
    )

    /** The row that stays: transfer-linked, then filed in an account, then the more edited, then the earlier. */
    internal fun preferred(a: Transaction, b: Transaction): Transaction {
        val byLink = (a.linkedTransactionId != null).compareTo(b.linkedTransactionId != null)
        if (byLink != 0) return if (byLink > 0) a else b
        val byAccount = (a.accountId != null).compareTo(b.accountId != null)
        if (byAccount != 0) return if (byAccount > 0) a else b
        val byEdits = editScore(a).compareTo(editScore(b))
        if (byEdits != 0) return if (byEdits > 0) a else b
        return if (a.id <= b.id) a else b
    }

    private fun editScore(t: Transaction): Int =
        (if (t.categorySource == AssignmentSource.USER) 1 else 0) +
            (if (t.personSource == AssignmentSource.USER) 1 else 0) +
            (if (t.kindUserSet) 1 else 0) +
            (if (!t.note.isNullOrBlank()) 1 else 0)
}

package com.xemmy.mmbank.domain.ledger

import com.xemmy.mmbank.domain.model.AssignmentSource
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionSource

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
 * Skipped on purpose: manual, adjustment and demo rows (never a capture), bill receipts and
 * Tabby receipts (their own cleanups), and a pair where both rows are already linked to a
 * transfer partner (merging would break a link).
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
                // The survivor carries the copy it absorbed, so a third capture is judged against both.
                val survivor = keep.copy(
                    captureCopies = CaptureCopies.append(keep.captureCopies, remove.toSide().ownCopy()),
                )
                kept.removeAll { it.id == found.id }
                kept += survivor
                pending += Match(keep, remove, tier)
            }
            result += resolveChains(pending)
        }
        return result.sortedByDescending { it.keep.timestampMillis }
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

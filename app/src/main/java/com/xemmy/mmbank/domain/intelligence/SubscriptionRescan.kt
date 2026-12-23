package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.model.Subscription
import com.xemmy.mmbank.domain.model.SubscriptionCadence
import com.xemmy.mmbank.domain.model.SubscriptionLink
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.parser.MerchantNormalizer
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/**
 * One full re-evaluation of the subscription table: given what is stored, the
 * user's links and the ledger, decides which rows to write and which to drop.
 * Pure, so every rule is covered by a JVM test.
 *
 * - **A charge linked to a row belongs only to that row.** A user-owned row
 *   (hand-added, edited, or with any linked charge) recomputes its count, last
 *   seen and next due from its own linked charges and keeps what was typed
 *   (name, amount, cadence). Only a price change the bank's own charges show
 *   moves the amount (see [repricedRows]); the old one is kept as previous. Several rows at one merchant, even with the same
 *   amount on the same card, therefore never merge.
 * - **Detection only sees unlinked charges**, and detected rows keep their id
 *   and dismissed flag when the radar finds them again, matched by brand key
 *   and currency so a changed bank spelling does not create a duplicate.
 * - **A detected row that is not found again, and was not dismissed, is
 *   removed**, so a cancelled subscription stops showing as "overdue" forever.
 *   A series more than one full cycle overdue counts as not found, even though
 *   its old charges are still in the ledger.
 * - **A row the user said ended stays as it is** ([Subscription.endedAtMillis]) and
 *   keeps its old charges out of detection. A charge made after that moment means it
 *   did not end, so the row runs again instead of a second one appearing.
 * - **A user-owned row answers to its own name and to the names on its linked
 *   charges**, so "My Netflix" goes on collecting what the bank calls "NFLX".
 */
object SubscriptionRescan {

    data class Result(
        /** Rows to insert (id 0) or replace (same id). */
        val upserts: List<Subscription>,
        val deleteIds: List<Long>,
        /** Links to add: an unambiguous new charge of a user-owned row (see [autoAttach]). */
        val newLinks: List<SubscriptionLink>,
        val created: Int,
        val updated: Int,
        val removed: Int,
    )

    /** Brand key when the normalizer has one, else the plain lower-cased name. */
    fun keyOf(merchant: String?): String =
        merchant?.let { MerchantNormalizer.key(it).ifEmpty { it.trim().lowercase() } }.orEmpty()

    /** A new charge may auto-join a user-owned row only within this fraction of its amount. */
    private const val ATTACH_TOLERANCE = 0.05

    private const val DAY_MILLIS = 24L * 60 * 60 * 1000

    /**
     * Whether removing the user's own [row] would only bring it back: its charges are still in the
     * ledger, so once the row and its links are gone the next scan finds the series again. Such a row
     * is dismissed instead (it keeps its charges, and any new ones, out of detection); one with
     * nothing behind it can really be deleted.
     */
    fun wouldComeBack(row: Subscription, links: List<SubscriptionLink>, ledger: List<Transaction>): Boolean {
        val ownIds = links.filter { it.subscriptionId == row.id }.map { it.transactionId }.toSet()
        val key = keyOf(row.merchant)
        return ledger.any { tx ->
            tx.id in ownIds || (
                tx.direction == TransactionDirection.DEBIT && tx.kind == TransactionKind.SPEND && !tx.excludeFromStats &&
                    tx.currencyCode.equals(row.currencyCode, ignoreCase = true) &&
                    within(tx.amount, row.averageAmount) &&
                    keyOf(tx.merchant) == key
                )
        }
    }

    /**
     * The charges [row] stands for, oldest first: its links when it has any; for a detected row the
     * series the radar would build today, else what matches by name and amount. A hand-added row with
     * no link stands for none (its name may be anything).
     */
    fun chargesBehind(
        row: Subscription,
        links: List<SubscriptionLink>,
        ledger: List<Transaction>,
        zone: ZoneId = ZoneId.systemDefault(),
        fxTolerance: (Transaction) -> Double = { SubscriptionRadarEngine.LOOSE_VARIANCE_THRESHOLD },
    ): List<Transaction> {
        val ownIds = links.filter { it.subscriptionId == row.id }.map { it.transactionId }.toSet()
        if (ownIds.isNotEmpty()) return ledger.filter { it.id in ownIds }.sortedBy { it.timestampMillis }
        if (row.isManual) return emptyList()
        val taken = links.map { it.transactionId }.toSet()
        val key = keyOf(row.merchant)
        val pool = ledger.filter {
            it.kind == TransactionKind.SPEND && !it.excludeFromStats && it.direction == TransactionDirection.DEBIT &&
                it.id !in taken && keyOf(it.merchant) == key
        }
        val scan = SubscriptionRadarEngine.scan(pool, zone, emptySet(), fxTolerance)
        val series = (scan.active + scan.possible)
            .filter { it.subscription.currencyCode.equals(row.currencyCode, ignoreCase = true) }
            .minByOrNull { (it.subscription.averageAmount - row.averageAmount).abs() }
        return (series?.charges ?: SubscriptionLinks.similar(ledger, links, row)).sortedBy { it.timestampMillis }
    }

    fun plan(
        stored: List<Subscription>,
        links: List<SubscriptionLink>,
        ledger: List<Transaction>,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        never: Set<String> = emptySet(),
        fxTolerance: (Transaction) -> Double = { SubscriptionRadarEngine.LOOSE_VARIANCE_THRESHOLD },
    ): Result {
        val real = ledger.filter {
            it.kind == TransactionKind.SPEND && !it.excludeFromStats && it.direction == TransactionDirection.DEBIT
        }
        val byId = real.associateBy { it.id }
        val storedIds = stored.map { it.id }.toSet()
        // A link to a vanished row is ignored.
        val liveLinks = links.filter { it.subscriptionId in storedIds }
        val linkedByRow = liveLinks.groupBy { it.subscriptionId }
        val userOwned = stored.filter { it.isManual || linkedByRow.containsKey(it.id) }
        val userOwnedIds = userOwned.map { it.id }.toSet()
        val brands = userOwned.associate { row ->
            row.id to buildSet {
                add(keyOf(row.merchant))
                linkedByRow[row.id].orEmpty().forEach { link -> byId[link.transactionId]?.let { add(keyOf(it.merchant)) } }
                remove("")
            }
        }
        val detectedStored = stored.filter { it.id !in userOwnedIds }

        // Unambiguous new charges join the one user-owned row they obviously belong to.
        val linkedTxIds = liveLinks.map { it.transactionId }.toMutableSet()
        val attached = autoAttach(userOwned, brands, linkedByRow, byId, real.filter { it.id !in linkedTxIds })
        linkedTxIds += attached.map { it.transactionId }
        val allLinkedByRow = (liveLinks + attached).groupBy { it.subscriptionId }

        val upserts = mutableListOf<Subscription>()
        var updated = 0

        // Detection on what no user-owned row claims, minus anything a user-owned row already covers.
        val pool = real.filter { it.id !in linkedTxIds }
        val scan = SubscriptionRadarEngine.scan(pool, zone, never, fxTolerance)
        val found = (scan.active + scan.possible)
            .filterNot { SubscriptionRadarEngine.hasStopped(it.subscription, nowMillis, zone) }
        val detected = found.map { it.subscription }
            .filterNot { d -> userOwned.any { covers(it, brands.getValue(it.id), d) } }

        // A new price on an owned row's series updates that row instead of adding a second one.
        val repriced = repricedRows(userOwned, brands, allLinkedByRow, byId, found)
        val repricedLinks = repriced.flatMap { (rowId, series) -> series.charges.map { SubscriptionLink(it.id, rowId) } }

        // User-owned rows follow their own charges.
        for (row in userOwned) {
            val series = repriced[row.id]
            val charges = (allLinkedByRow[row.id].orEmpty().mapNotNull { byId[it.transactionId] } + series?.charges.orEmpty())
                .sortedBy { it.timestampMillis }
            val priced = if (series == null) {
                row
            } else {
                row.copy(averageAmount = series.subscription.averageAmount, previousAmount = row.averageAmount)
            }
            val next = recompute(priced, charges, nowMillis, zone).copy(isManual = true, merchantKey = keyOf(row.merchant))
            if (next != row) {
                upserts += next
                updated++
            }
        }

        val available = detectedStored.toMutableList()
        val keep = mutableSetOf<Long>()
        var created = 0
        for (d in detected) {
            if (repriced.values.any { it.subscription === d }) continue
            val key = keyOf(d.merchant)
            val match = available
                .filter { keyOf(it.merchant) == key && it.currencyCode.equals(d.currencyCode, ignoreCase = true) }
                .minByOrNull { (it.averageAmount - d.averageAmount).abs() }
            if (match == null) {
                upserts += d.copy(merchantKey = key)
                created++
            } else {
                available.remove(match)
                keep += match.id
                val next = d.copy(id = match.id, dismissed = match.dismissed, endedAtMillis = match.endedAtMillis, merchantKey = key)
                if (next != match) {
                    upserts += next
                    updated++
                }
            }
        }
        // Stored detected rows not found again: dismissed ones stay (so they are not re-detected as new).
        val gone = detectedStored.filter { it.id !in keep && !it.dismissed && it.endedAtMillis == null }
        return Result(upserts, gone.map { it.id }, attached + repricedLinks, created, updated, gone.size)
    }

    /**
     * Owned rows (by id) whose series went on at a new price: the only owned row with that brand,
     * currency and cadence (twins are ambiguous), and the only series whose newer charges start about
     * one cycle after the row's last charge. A second plan running in parallel overlaps the row's
     * charges instead. The row's amount must be what the bank really took last, so an amount typed
     * for another reason (your half of a shared plan) is never overwritten. Only the charges since
     * the row's last one are returned: an older one may have been detached by hand (see [autoAttach]).
     */
    private fun repricedRows(
        userOwned: List<Subscription>,
        brands: Map<Long, Set<String>>,
        linkedByRow: Map<Long, List<SubscriptionLink>>,
        byId: Map<Long, Transaction>,
        found: List<SubscriptionRadarEngine.Found>,
    ): Map<Long, SubscriptionRadarEngine.Found> {
        val matches = mutableListOf<Pair<Long, SubscriptionRadarEngine.Found>>()
        for (series in found) {
            val s = series.subscription
            val row = userOwned.filter {
                keyOf(s.merchant) in brands.getValue(it.id) &&
                    it.currencyCode.equals(s.currencyCode, ignoreCase = true) &&
                    it.cadence == s.cadence
            }.onlyFit() ?: continue
            if (row.dismissed || row.lines != s.lines || within(s.averageAmount, row.averageAmount)) continue
            val ownLast = linkedByRow[row.id].orEmpty()
                .mapNotNull { byId[it.transactionId] }
                .maxByOrNull { it.timestampMillis }
            val lastMillis = maxOf(ownLast?.timestampMillis ?: 0L, row.lastSeenMillis)
            val (before, after) = series.charges.partition { it.timestampMillis <= lastMillis }
            val firstNew = after.firstOrNull() ?: continue
            val knownOld = listOfNotNull(ownLast, before.lastOrNull())
            if (knownOld.isEmpty() || knownOld.any { !within(it.amount, row.averageAmount) }) continue
            val gapDays = (firstNew.timestampMillis - lastMillis) / DAY_MILLIS
            if (abs(gapDays - s.cadence.nominalDays) > SubscriptionRadarEngine.toleranceDays(s.cadence)) continue
            matches += row.id to series.copy(charges = after)
        }
        return matches.groupBy({ it.first }, { it.second })
            .filterValues { it.size == 1 }
            .mapValues { it.value.single() }
    }

    /** The only row that fits; an ended one gives way to the one still running (a cancelled line and its twin). */
    private fun List<Subscription>.onlyFit(): Subscription? = filter { it.endedAtMillis == null }.singleOrNull() ?: singleOrNull()

    private fun covers(owned: Subscription, brands: Set<String>, detected: Subscription): Boolean =
        keyOf(detected.merchant) in brands &&
            owned.currencyCode.equals(detected.currencyCode, ignoreCase = true) &&
            (
                within(detected.averageAmount, owned.averageAmount) ||
                    // Unlinked charges from before a price change are still this row's series.
                    (
                        owned.previousAmount?.let { within(detected.averageAmount, it) } == true &&
                            detected.lastSeenMillis <= owned.lastSeenMillis
                        )
                )

    private fun within(amount: BigDecimal, reference: BigDecimal): Boolean {
        val ref = reference.toDouble()
        return ref > 0.0 && abs(amount.toDouble() - ref) / ref <= ATTACH_TOLERANCE
    }

    /**
     * A charge newer than everything the row already owns, with the same brand
     * key, currency and (within 5%) amount, joins the row when it is the only
     * user-owned row that fits. With identical twins the match is ambiguous, so
     * the charge stays unlinked for the user to place. "Newer" matters: a charge
     * the user detached by hand is older than the row's latest and stays out.
     */
    private fun autoAttach(
        userOwned: List<Subscription>,
        brands: Map<Long, Set<String>>,
        linkedByRow: Map<Long, List<SubscriptionLink>>,
        byId: Map<Long, Transaction>,
        unlinked: List<Transaction>,
    ): List<SubscriptionLink> {
        if (userOwned.isEmpty()) return emptyList()
        val floor = userOwned.associate { row ->
            val newest = linkedByRow[row.id].orEmpty()
                .mapNotNull { byId[it.transactionId]?.timestampMillis }
                .maxOrNull() ?: 0L
            row.id to maxOf(newest, row.lastSeenMillis)
        }
        return unlinked.mapNotNull { tx ->
            // The name last: reading it is the slow part, and almost every charge is older than the row's latest.
            val fits = userOwned.filter { row ->
                tx.timestampMillis > floor.getValue(row.id) &&
                    row.currencyCode.equals(tx.currencyCode, ignoreCase = true) &&
                    within(tx.amount, row.averageAmount) &&
                    keyOf(tx.merchant) in brands.getValue(row.id)
            }
            fits.onlyFit()?.let { SubscriptionLink(tx.id, it.id) }
        }
    }

    /** Count, last seen and next due from the row's own charges; with none, the typed date rolls forward once past. */
    private fun recompute(row: Subscription, charges: List<Transaction>, nowMillis: Long, zone: ZoneId): Subscription {
        if (charges.isEmpty()) {
            if (row.endedAtMillis != null) return row
            return row.copy(nextDueDateMillis = rollForward(row.nextDueDateMillis, row.cadence, nowMillis, zone, row.anchorDay))
        }
        return row.copy(
            occurrenceCount = charges.size,
            // Never back in time: a charge the user took off this row would count as new again and rejoin it.
            lastSeenMillis = maxOf(row.lastSeenMillis, charges.last().timestampMillis),
            nextDueDateMillis = SubscriptionRadarEngine.nextDue(charges, row.cadence, zone),
            // Charged again after the user said it ended: it is running.
            endedAtMillis = row.endedAtMillis?.takeIf { ended -> charges.last().timestampMillis <= ended },
        )
    }

    internal fun rollForward(dueMillis: Long, cadence: SubscriptionCadence, nowMillis: Long, zone: ZoneId, anchorDay: Int = 0): Long {
        if (dueMillis >= nowMillis || dueMillis <= 0L) return dueMillis
        var due = Instant.ofEpochMilli(dueMillis).atZone(zone)
        var steps = 0
        while (due.toInstant().toEpochMilli() < nowMillis && steps < 1000) {
            due = cadence.months?.let { stepMonths(due, it, anchorDay) } ?: due.plusDays(cadence.nominalDays)
            steps++
        }
        return due.toInstant().toEpochMilli()
    }

    private fun stepMonths(due: java.time.ZonedDateTime, months: Int, anchorDay: Int): java.time.ZonedDateTime {
        val next = due.plusMonths(months.toLong())
        if (anchorDay <= 0) return next
        return next.withDayOfMonth(minOf(anchorDay, next.toLocalDate().lengthOfMonth()))
    }
}

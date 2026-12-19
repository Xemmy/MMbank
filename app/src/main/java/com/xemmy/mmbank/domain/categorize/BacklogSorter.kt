package com.xemmy.mmbank.domain.categorize

import com.xemmy.mmbank.domain.advice.MonthlyClose
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.CategoryMigrationMapping
import com.xemmy.mmbank.domain.model.SpendingCategory
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.parser.MerchantCategorizer
import java.math.BigDecimal
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/**
 * Sorts the payments that were captured with no category, using the shop list. Pure.
 *
 * It only reads rows that are plainly waiting: real (not Demo), no category, no AI suggestion
 * waiting for a yes, a debit that is not a transfer, card payment or balance correction, not part
 * of a Pay Later split (those take the purchase's category) and not in a month the user closed.
 * Rows are grouped by shop, so the user decides once per shop, not once per payment.
 */
object BacklogSorter {

    /** One shop with the category the shop list would give it. */
    class Group(
        /** Lower-cased merchant text the rows share. */
        val merchantKey: String,
        /** The merchant as the first row spells it, for the card's title. */
        val merchant: String,
        val type: MerchantType,
        val confidence: DirectoryConfidence,
        val categoryId: Long,
        val categoryName: String,
        val transactionIds: List<Long>,
        /** Total per currency, so two currencies are never added together. */
        val totals: Map<String, BigDecimal>,
    ) {
        val count: Int get() = transactionIds.size
    }

    class Plan(
        /** Biggest first (most payments, then the larger total). */
        val groups: List<Group>,
        /** Waiting rows the shop list could not place (they stay in the review inbox). */
        val unplacedRows: Int,
        /** Rows left out on purpose: Pay Later splits and closed months. */
        val heldBackRows: Int,
    ) {
        val placedRows: Int get() = groups.sumOf { it.count }
    }

    /** Rows this sorter may look at, before the shop list is asked. */
    fun isWaiting(tx: Transaction): Boolean =
        !tx.isDemo &&
            tx.categoryId == null &&
            !tx.needsCategoryApproval &&
            tx.direction == TransactionDirection.DEBIT &&
            tx.kind != TransactionKind.TRANSFER &&
            tx.kind != TransactionKind.CARD_PAYMENT &&
            tx.kind != TransactionKind.ADJUSTMENT &&
            !tx.merchant.isNullOrBlank()

    /**
     * @param splitIds ids of every purchase and payment row of a Pay Later plan.
     * @param closedMonths keys of closed months ("2026-11", [MonthlyClose.key]).
     */
    fun plan(
        transactions: List<Transaction>,
        categories: List<Category>,
        splitIds: Set<Long>,
        closedMonths: Set<String>,
        zone: ZoneId,
    ): Plan {
        val byName = categories.associateBy { it.name.trim().lowercase() }
        var held = 0
        var unplaced = 0
        val buckets = LinkedHashMap<String, Bucket>()
        for (tx in transactions) {
            if (!isWaiting(tx)) continue
            val month = YearMonth.from(Instant.ofEpochMilli(tx.timestampMillis).atZone(zone))
            if (tx.id in splitIds || MonthlyClose.key(month) in closedMonths) {
                held++
                continue
            }
            val merchant = tx.merchant!!.trim()
            val placed = placement(merchant, tx.rawMessage, byName)
            if (placed == null) {
                unplaced++
                continue
            }
            val (hit, category) = placed
            val key = merchant.lowercase() + "|" + hit.type.name
            val bucket = buckets.getOrPut(key) { Bucket(merchant.lowercase(), merchant, hit, category) }
            bucket.ids += tx.id
            bucket.totals.merge(tx.currencyCode, tx.amount.abs(), { a, b -> a.add(b) })
        }
        val groups = buckets.values.map { it.toGroup() }
            .sortedWith(
                compareByDescending<Group> { it.count }
                    .thenByDescending { g -> g.totals.values.fold(BigDecimal.ZERO, { a, b -> a.add(b) }) }
                    .thenBy { it.merchantKey },
            )
        return Plan(groups, unplaced, held)
    }

    /**
     * What the shop list (offline) makes of a merchant: the hit and the user's category for it, or
     * null when it cannot place it. A weak match is no guess, and a loan stays a loan. Also what
     * the AI fallback uses to decide that the offline step failed.
     */
    internal fun placement(
        merchant: String,
        rawMessage: String?,
        categoriesByName: Map<String, Category>,
    ): Pair<DirectoryHit, Category>? {
        val hit = MerchantDirectoryMatcher.match(merchant, rawMessage)
        val spending = hit?.category
        if (hit == null || hit.confidence == DirectoryConfidence.LOW || spending == null ||
            MerchantCategorizer.categorize(merchant, rawMessage) == SpendingCategory.LOANS
        ) {
            return null
        }
        val name = CategoryMigrationMapping.ENUM_TO_CATEGORY_NAME[spending]
        val category = name?.let { categoriesByName[it.trim().lowercase()] } ?: return null
        return hit to category
    }

    /** "CARREFOUR ×23": the card's title line. */
    fun title(group: Group): String = if (group.count == 1) group.merchant else "${group.merchant} ×${group.count}"

    private class Bucket(
        val key: String,
        val merchant: String,
        val hit: DirectoryHit,
        val category: Category,
    ) {
        val ids = ArrayList<Long>()
        val totals = LinkedHashMap<String, BigDecimal>()

        fun toGroup() = Group(
            merchantKey = key,
            merchant = merchant,
            type = hit.type,
            confidence = hit.confidence,
            categoryId = category.id,
            categoryName = category.name,
            transactionIds = ids.toList(),
            totals = totals.toMap(),
        )
    }
}

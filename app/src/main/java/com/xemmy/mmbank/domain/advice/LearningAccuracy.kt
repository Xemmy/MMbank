package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.domain.model.AssignmentSource
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.Transaction
import java.time.LocalDate
import java.time.ZoneId

/**
 * Who filed the last 90 days of spending: MMbank on its own (merchant keywords, what it learned from
 * the user, an accepted AI suggestion), the user, a Pay Later plan, or nobody yet. Shows how much of the
 * categorising the app now does alone, and how much is still left to the user.
 */
data class LearningAccuracy(
    val byApp: Int,
    val byUser: Int,
    val byPlan: Int,
    val unfiled: Int,
    /** Of [byApp], the part learned from the user's earlier choices (the rest are keyword guesses). */
    val learned: Int,
    /** Of [byApp], the part filed by the bundled shop list (a known brand, so no keyword guess or learning was needed). */
    val fromShopList: Int = 0,
) {
    val total: Int get() = byApp + byUser + byPlan + unfiled

    /** Share of rows that have a category (filed by anyone), 0..1; 1 when there are no rows. */
    val filedShare: Double get() = if (total == 0) 1.0 else (total - unfiled).toDouble() / total

    companion object {
        const val WINDOW_DAYS = 90L
        const val MIN_ROWS = 10

        fun compute(
            transactions: List<Transaction>,
            categories: Map<Long, Category>,
            today: LocalDate,
            zone: ZoneId,
        ): LearningAccuracy? {
            val since = today.minusDays(WINDOW_DAYS).atStartOfDay(zone).toInstant().toEpochMilli()
            var app = 0
            var user = 0
            var plan = 0
            var unfiled = 0
            var learned = 0
            var shopList = 0
            transactions.forEach { tx ->
                if (tx.timestampMillis < since || !LedgerMath.isSpend(tx)) return@forEach
                val category = tx.categoryId?.let { categories[it] }
                if (category == null || SpendKindResolver.isUncategorizedBucket(category)) {
                    unfiled++
                    return@forEach
                }
                when (tx.categorySource) {
                    AssignmentSource.USER -> user++
                    AssignmentSource.PLAN -> plan++
                    AssignmentSource.LEARNED -> { app++; learned++ }
                    AssignmentSource.DIRECTORY -> { app++; shopList++ }
                    AssignmentSource.KEYWORD, AssignmentSource.AI -> app++
                    // Has a category but no recorded decider (older rows): treat as the user's.
                    AssignmentSource.DEFAULT -> user++
                }
            }
            val result = LearningAccuracy(app, user, plan, unfiled, learned, shopList)
            return if (result.total < MIN_ROWS) null else result
        }
    }
}

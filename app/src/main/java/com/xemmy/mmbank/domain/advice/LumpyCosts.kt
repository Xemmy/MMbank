package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.Transaction
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** A big bill that comes round every few months, and when the next one is due. */
data class LumpyCost(
    val categoryName: String,
    /** A typical payment, in the base currency (charges days apart count as one payment, e.g. rent cheques). */
    val amount: Double,
    val nextDue: LocalDate,
    val daysUntil: Long,
    val intervalDays: Int,
)

/**
 * Finds payments that are big and regular but not monthly (school terms, yearly insurance, car
 * registration, rent paid in cheques) from the user's own history, so the coach can suggest
 * setting money aside before the next one. Pure.
 */
object LumpyCosts {

    const val MIN_AMOUNT = 1_500.0
    /** Charges this close together are one payment (a cheque run, an instalment split). */
    const val SAME_PAYMENT_DAYS = 10L
    const val MIN_INTERVAL_DAYS = 60L
    const val MAX_INTERVAL_DAYS = 400L
    /** Every gap must be within this share of the typical gap, or the pattern is not regular enough to forecast. */
    const val REGULARITY = 0.30
    const val LOOKAHEAD_DAYS = 150L

    fun detect(
        transactions: List<Transaction>,
        categories: Map<Long, Category>,
        toBase: (Transaction) -> Double?,
        today: LocalDate,
        zone: ZoneId,
    ): List<LumpyCost> {
        val byCategory = HashMap<Long, MutableList<Pair<LocalDate, Double>>>()
        transactions.forEach { tx ->
            val sign = LedgerMath.spendSign(tx)
            val id = tx.categoryId
            if (sign == 0 || id == null) return@forEach
            val value = toBase(tx) ?: return@forEach
            val date = Instant.ofEpochMilli(tx.timestampMillis).atZone(zone).toLocalDate()
            if (date.isAfter(today)) return@forEach
            byCategory.getOrPut(id) { ArrayList() }.add(date to sign * value)
        }
        return byCategory.mapNotNull { (id, rows) ->
            val category = categories[id] ?: return@mapNotNull null
            if (SpendKindResolver.isUncategorizedBucket(category)) return@mapNotNull null
            forecast(category.name, rows, today)
        }.sortedBy { it.daysUntil }
    }

    private fun forecast(name: String, rows: List<Pair<LocalDate, Double>>, today: LocalDate): LumpyCost? {
        // Merge charges close together into one payment, then keep the big ones.
        val payments = ArrayList<Pair<LocalDate, Double>>()
        rows.sortedBy { it.first }.forEach { (date, value) ->
            val last = payments.lastOrNull()
            if (last != null && ChronoUnit.DAYS.between(last.first, date) <= SAME_PAYMENT_DAYS) {
                payments[payments.lastIndex] = date to (last.second + value)
            } else {
                payments.add(date to value)
            }
        }
        val big = payments.filter { it.second >= MIN_AMOUNT }
        if (big.size < 2) return null
        val gaps = big.zipWithNext { a, b -> ChronoUnit.DAYS.between(a.first, b.first) }
        val typicalGap = MoneyBaselines.median(gaps.map { it.toDouble() })
        if (typicalGap < MIN_INTERVAL_DAYS || typicalGap > MAX_INTERVAL_DAYS) return null
        if (gaps.any { Math.abs(it - typicalGap) > typicalGap * REGULARITY }) return null
        val next = big.last().first.plusDays(Math.round(typicalGap))
        val daysUntil = ChronoUnit.DAYS.between(today, next)
        if (daysUntil < 0 || daysUntil > LOOKAHEAD_DAYS) return null
        return LumpyCost(name, MoneyBaselines.median(big.map { it.second }), next, daysUntil, typicalGap.toInt())
    }
}

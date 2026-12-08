package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.parser.MerchantNormalizer
import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.domain.model.Transaction
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** One payer's share of income over the window, in the base currency. */
data class IncomeSource(val name: String, val total: Double, val share: Double)

/**
 * Where income comes from: credits over the last complete months, grouped by who paid
 * (the merchant, brand-normalised like subscriptions). Credits with no payer text are
 * grouped as "Other". Uses [LedgerMath] so refunds and transfers are not income.
 */
data class IncomeSources(val sources: List<IncomeSource>, val months: Int, val total: Double) {
    /** The biggest payer, or null with no income. */
    val top: IncomeSource? get() = sources.firstOrNull()

    companion object {
        const val WINDOW_MONTHS = 6
        const val OTHER = "Other"

        fun compute(
            transactions: List<Transaction>,
            toBase: (Transaction) -> Double?,
            today: LocalDate,
            zone: ZoneId,
        ): IncomeSources {
            val current = YearMonth.from(today)
            val oldest = current.minusMonths(WINDOW_MONTHS.toLong())
            val totals = LinkedHashMap<String, Double>()
            val names = HashMap<String, String>()
            val months = HashSet<YearMonth>()
            transactions.forEach { tx ->
                if (!LedgerMath.isIncome(tx)) return@forEach
                val month = YearMonth.from(Instant.ofEpochMilli(tx.timestampMillis).atZone(zone).toLocalDate())
                if (month.isBefore(oldest) || !month.isBefore(current)) return@forEach
                val value = toBase(tx) ?: return@forEach
                if (value <= 0.0) return@forEach
                val raw = tx.merchant?.trim().orEmpty()
                val key = if (raw.isEmpty()) OTHER.lowercase() else MerchantNormalizer.key(raw).ifEmpty { raw.lowercase() }
                names.putIfAbsent(key, if (raw.isEmpty()) OTHER else raw)
                totals.merge(key, value, Double::plus)
                months += month
            }
            val total = totals.values.sum()
            val sources = totals.entries
                .sortedByDescending { it.value }
                .map { IncomeSource(names.getValue(it.key), it.value, if (total > 0.0) it.value / total else 0.0) }
            return IncomeSources(sources, months.size, total)
        }
    }
}

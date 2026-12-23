package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.parser.MessageAmountMask
import com.xemmy.mmbank.util.AmountInput
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId

/**
 * Search used by the charge pickers: free text over merchant, SMS text and note,
 * a numeric query over the amount, and an inclusive date range.
 */
object ChargeFilter {

    private val NUMBER = Regex("\\d+(\\.\\d*)?")
    private val SPACES = Regex("\\s+")

    /** A query that is only a number ("39.99", "40", "1,200") searches amounts, not text. */
    fun numericQuery(query: String): String? {
        val q = AmountInput.ascii(query).trim().replace(",", "")
        return q.takeIf { it.isNotEmpty() && it.matches(NUMBER) }
    }

    /** What was typed and which days were chosen, worked out once: [matches] then runs over every payment. */
    class Search(query: String = "", from: LocalDate? = null, to: LocalDate? = null, zone: ZoneId = ZoneId.systemDefault()) {
        private val text = query.trim().lowercase()
        private val number = numericQuery(text)
        private val since = from?.startMillis(zone)
        private val until = to?.plusDays(1)?.startMillis(zone)

        fun matches(tx: Transaction): Boolean = when {
            since != null && tx.timestampMillis < since -> false
            until != null && tx.timestampMillis >= until -> false
            text.isEmpty() -> true
            number != null -> amountMatches(tx.amount, number)
            else -> listOfNotNull(tx.merchant, tx.rawMessage, tx.note).any { it.lowercase().contains(text) }
        }

        private fun LocalDate.startMillis(zone: ZoneId): Long = atStartOfDay(zone).toInstant().toEpochMilli()
    }

    fun matches(
        tx: Transaction,
        query: String = "",
        from: LocalDate? = null,
        to: LocalDate? = null,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean = Search(query, from, to, zone).matches(tx)

    /** "39.99" matches 39.99 exactly (any scale); "40" or "40." is a prefix of the plain amount, so 40.00 and 40.50 match. */
    private fun amountMatches(amount: BigDecimal, number: String): Boolean {
        val plain = amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()
        if (plain.startsWith(number)) return true
        val typed = number.toBigDecimalOrNull() ?: return false
        return typed.compareTo(amount) == 0
    }

    /**
     * A short single-line excerpt of the SMS for list rows, or null with none.
     * With a [figureMask] (Hide balances on) its money figures are replaced
     * first, so cutting the line can never leave part of an amount showing.
     */
    fun snippet(tx: Transaction, max: Int = 90, figureMask: String? = null): String? {
        val raw = tx.rawMessage?.replace(SPACES, " ")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val text = if (figureMask == null) raw else MessageAmountMask.mask(raw, figureMask)
        return if (text.length <= max) text else text.take(max - 1).trimEnd() + "…"
    }

    /** Quick date ranges for the charge search chips; null bounds are open. */
    enum class Preset {
        ALL, THIS_MONTH, LAST_3_MONTHS, THIS_YEAR;

        fun range(today: LocalDate): Pair<LocalDate?, LocalDate?> = when (this) {
            ALL -> null to null
            THIS_MONTH -> today.withDayOfMonth(1) to today
            LAST_3_MONTHS -> today.minusMonths(3) to today
            THIS_YEAR -> today.withDayOfYear(1) to today
        }
    }
}

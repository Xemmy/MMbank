package com.xemmy.mmbank.domain.cashback

import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionKind
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * What the user spends in each rewards bucket in a normal month, from their own payments, so the
 * Rewards page opens with real figures instead of twelve empty boxes. The average of the last
 * complete months (at most [WINDOW_MONTHS]); the month in progress would pull it down.
 *
 * Only payments a card could earn on count: rent, loans, fees, cash withdrawals and transfers are
 * left out. Pure and JVM-testable.
 */
object CashbackSpendEstimator {

    const val WINDOW_MONTHS = 3

    data class Estimate(
        /** Whole AED a month by [CashbackCategory.key]; only buckets with something in them. */
        val byKey: Map<String, BigDecimal>,
        /** How many complete months the figures rest on; 0 when there is none yet. */
        val months: Int,
    ) {
        companion object { val NONE = Estimate(emptyMap(), 0) }
    }

    fun estimate(
        transactions: List<Transaction>,
        categories: List<Category>,
        toAed: (Transaction) -> Double?,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Estimate {
        val byId = categories.associateBy { it.id }
        fun monthOf(tx: Transaction) = YearMonth.from(Instant.ofEpochMilli(tx.timestampMillis).atZone(zone))
        val counting = transactions.filter { LedgerMath.affectsSpend(it) }
        val first = counting.minOfOrNull(::monthOf) ?: return Estimate.NONE
        val last = YearMonth.from(today).minusMonths(1)
        val months = (ChronoUnit.MONTHS.between(first, last) + 1).coerceIn(0L, WINDOW_MONTHS.toLong()).toInt()
        if (months == 0) return Estimate.NONE
        val start = last.minusMonths(months - 1L)

        val totals = HashMap<String, Double>()
        counting.forEach { tx ->
            val month = monthOf(tx)
            if (month < start || month > last) return@forEach
            val key = bucketFor(tx, tx.categoryId?.let(byId::get), byId) ?: return@forEach
            val value = toAed(tx) ?: return@forEach
            totals.merge(key, value * LedgerMath.spendSign(tx), Double::plus)
        }
        val averages = totals
            .mapValues { (_, total) -> BigDecimal(total / months).setScale(0, RoundingMode.HALF_UP) }
            .filterValues { it.signum() > 0 }
        return Estimate(averages, months)
    }

    /**
     * The rewards bucket [tx] belongs to, or null when no card earns on it. The shop decides first
     * (LuLu has its own bucket whatever category the user gave it), then the category, then whether it
     * was paid in another currency.
     */
    fun bucketFor(tx: Transaction, category: Category?, byId: Map<Long, Category> = emptyMap()): String? {
        if (tx.kind == TransactionKind.ATM || tx.loanAccountId != null) return null
        val merchant = tx.merchant.orEmpty().lowercase()
        val names = listOfNotNull(category?.name, category?.parentCategoryId?.let(byId::get)?.name).map { it.lowercase() }
        if (NOT_A_PURCHASE.containsMatchIn(merchant) || names.any(NOT_A_PURCHASE::containsMatchIn)) return null
        MERCHANTS.firstOrNull { (pattern, _) -> pattern.containsMatchIn(merchant) }?.let { return it.second }
        val foreign = !tx.currencyCode.equals("AED", ignoreCase = true)
        for (name in names) {
            val key = CATEGORIES.firstOrNull { (pattern, _) -> pattern.containsMatchIn(name) }?.second ?: continue
            // The subscription and travel buckets are for other currencies; in dirhams both earn like any shop.
            return if (key in FOREIGN_ONLY && !foreign) CashbackCatalog.GENERAL_RETAIL else key
        }
        return if (foreign) CashbackCatalog.TRAVEL_FX else CashbackCatalog.GENERAL_RETAIL
    }

    private val FOREIGN_ONLY = setOf(CashbackCatalog.USD_SUBSCRIPTIONS, CashbackCatalog.TRAVEL_FX)

    private val NOT_A_PURCHASE = Regex(
        """\bloans?\b|\bemi\b|mortgage|\brent\b|\brental\b|\bfees?\b|transfer|\bcash\b(?!back)|\batm\b|""" +
            """\btax(es)?\b|\bfines?\b|donation|charity|zakat|instal?lment""",
    )

    // First match wins, so the food-delivery arm of a shop comes before the shop.
    private val MERCHANTS: List<Pair<Regex, String>> = listOf(
        Regex("""talabat|deliveroo|zomato|noon food|careem food|keeta|restaurant|\bcafe\b|café|coffee|starbucks|pizza|burger|shawarma|bakery|mcdonald|\bkfc\b""") to
            CashbackCatalog.DINING_DELIVERY,
        Regex("""\blulu\b""") to CashbackCatalog.GROCERIES_LULU,
        Regex("""carrefour|spinneys|waitrose|union ?coop|choithrams|supermarket|hypermarket|grocer|instashop|noon minutes""") to
            CashbackCatalog.GROCERIES_CARREFOUR,
        Regex("""\badnoc\b|\benoc\b|\beppco\b|petrol|\bfuel\b|\bsalik\b""") to CashbackCatalog.FUEL_SALIK,
        Regex("""\bdewa\b|\bsewa\b|\baddc\b|\bdu\b|etisalat|\be&|\bempower\b""") to CashbackCatalog.UTILITIES_TELECOM,
        Regex("""\bvox\b|cinema|\bnovo\b|theme ?park""") to CashbackCatalog.CINEMA_ENTERTAINMENT,
        Regex("""\bshein\b|namshi|ounass|6thstreet""") to CashbackCatalog.ONLINE_FASHION,
        Regex("""\btemu\b|aliexpress|\bebay\b""") to CashbackCatalog.FOREIGN_ONLINE,
        Regex("""amazon(?! ?prime| ?web)|\bnoon\b""") to CashbackCatalog.AMAZON_NOON,
    )

    private val CATEGORIES: List<Pair<Regex, String>> = listOf(
        Regex("""dining|restaurant|deliver|coffee|food""") to CashbackCatalog.DINING_DELIVERY,
        Regex("""grocer|supermarket""") to CashbackCatalog.GROCERIES_CARREFOUR,
        Regex("""fuel|petrol|salik|parking""") to CashbackCatalog.FUEL_SALIK,
        Regex("""utilit|telecom|phone|internet|electric|water""") to CashbackCatalog.UTILITIES_TELECOM,
        Regex("""entertain|cinema""") to CashbackCatalog.CINEMA_ENTERTAINMENT,
        Regex("""subscription|streaming""") to CashbackCatalog.USD_SUBSCRIPTIONS,
        Regex("""travel|flight|hotel""") to CashbackCatalog.TRAVEL_FX,
    )
}

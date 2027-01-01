package com.xemmy.mmbank.domain.account

import com.xemmy.mmbank.domain.model.Currencies
import com.xemmy.mmbank.domain.model.ExchangeRateOnDay
import java.math.BigDecimal
import java.math.MathContext

/**
 * What the app does with a table of exchange rates (quote per 1 base) besides converting: completing
 * the provider's, turning one around for a new default currency, and deciding when it is out of date.
 */
object RateTable {

    /** The provider's rates change once a day; half a day keeps one a day whatever time the app is opened. */
    const val MAX_AGE_MILLIS = 12L * 60 * 60 * 1000

    /** [ratesFromBase] with the dollar's rate for the coins kept at a dollar (the provider has no USDT). */
    fun complete(base: String, ratesFromBase: Map<String, BigDecimal>): Map<String, BigDecimal> {
        val dollar = if (base.equals("USD", ignoreCase = true)) BigDecimal.ONE else ratesFromBase["USD"]
        if (dollar == null || dollar.signum() <= 0) return ratesFromBase
        return Currencies.DOLLAR_COINS.associateWith { dollar } + ratesFromBase
    }

    /**
     * The same rates seen from [to] instead of [from], so a new default currency has rates at once,
     * offline too. Empty when [to] itself has no rate.
     */
    fun rebase(from: String, to: String, ratesFromBase: Map<String, BigDecimal>): Map<String, BigDecimal> {
        val pivot = ratesFromBase[to]?.takeIf { it.signum() > 0 } ?: return emptyMap()
        return (ratesFromBase + (from to BigDecimal.ONE))
            .filter { (code, rate) -> code != to && rate.signum() > 0 }
            .mapValues { (_, rate) -> rate.divide(pivot, MathContext.DECIMAL64) }
    }

    /** [rebase] for the recorded days: only the days on which [to] had a rate can be turned around. */
    fun rebase(history: List<ExchangeRateOnDay>, from: String, to: String): List<ExchangeRateOnDay> =
        history.filter { it.baseCode == from }.groupBy { it.day }.flatMap { (day, rows) ->
            rebase(from, to, rows.associate { it.quoteCode to it.rate }).map { (quote, rate) -> ExchangeRateOnDay(to, quote, day, rate) }
        }

    /**
     * Whether to ask the provider now. Never when everything the user has ([inUse]) is in [base]: the
     * app then has no reason to go online. A time in the future means the phone's clock was wrong.
     */
    fun isDue(base: String, inUse: Collection<String>, fetchedAt: Long?, now: Long, maxAge: Long = MAX_AGE_MILLIS): Boolean {
        if (inUse.none { !it.equals(base, ignoreCase = true) && it.isNotBlank() }) return false
        return fetchedAt == null || now - fetchedAt !in 0 until maxAge
    }
}

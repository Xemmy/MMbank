package com.xemmy.mmbank.ui.util

import com.xemmy.mmbank.domain.model.Currencies
import java.math.BigDecimal
import com.xemmy.mmbank.domain.parser.MessageAmountMask
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Currency
import java.util.Locale

/**
 * Decimal places to show for [currencyCode]: ISO-4217 default for fiat (JPY 0,
 * KWD 3), up to 8 for crypto tickers (trailing zeros trimmed by [asMoney]),
 * 2 for anything unrecognised.
 */
fun fractionDigitsFor(currencyCode: String): Int {
    if (currencyCode in Currencies.CRYPTO) return 8
    return try {
        Currency.getInstance(currencyCode).defaultFractionDigits.let { if (it < 0) 2 else it }
    } catch (_: IllegalArgumentException) {
        2
    }
}


fun Double.asMoney(currencyCode: String): String {
    val max = fractionDigitsFor(currencyCode)
    val min = if (max > 2 && currencyCode in Currencies.CRYPTO) 2 else max
    val nf = java.text.NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = min
        maximumFractionDigits = max
        roundingMode = java.math.RoundingMode.HALF_UP
    }
    return "${withMinus(nf.format(this))} $currencyCode"
}

/** The minus every other amount in the app has ("−", not "-"), and none on a figure that rounds to 0. */
private fun withMinus(number: String): String = when {
    !number.startsWith("-") -> number
    number.none { it in '1'..'9' } -> number.drop(1)
    else -> "−" + number.drop(1)
}

/**
 * Whole-currency-unit rendering (cents rounded off) for compact stat tiles
 * — e.g. the Dashboard's Income/Spent/Net — where a full 2-decimal figure
 * plus the drawn AED glyph doesn't reliably fit a narrow column. Display
 * only: the underlying amount stays full-precision everywhere else.
 */
fun Double.asMoneyWhole(currencyCode: String): String =
    "${withMinus(String.format(Locale.US, "%,.0f", this))} $currencyCode"

/**
 * Ways to write an amount where room is short, the full one first: "1,234.50 AED", then
 * "1,235 AED". A coin has only the full one, since rounding it would leave nothing.
 */
fun moneyTexts(amount: Double, currencyCode: String): List<String> =
    if (currencyCode in Currencies.CRYPTO) listOf(amount.asMoney(currencyCode))
    else listOf(amount.asMoney(currencyCode), amount.asMoneyWhole(currencyCode)).distinct()

/** What the hide-balances toggle shows instead of any amount. */
const val AMOUNT_MASK = "••••••"

/**
 * A bank message as a screen shows it: with Hide balances on ([hidden]) its money figures
 * are masked like every other amount, while card endings, dates and references stay readable.
 */
fun messageText(message: String, hidden: Boolean): String =
    if (hidden) MessageAmountMask.mask(message, AMOUNT_MASK) else message

/** All maskable money rendering goes through this so the eye toggle works everywhere. */
fun Double.asMoneyOrMask(currencyCode: String, hidden: Boolean): String =
    if (hidden) AMOUNT_MASK else asMoney(currencyCode)

/** [asMoneyWhole] variant of [asMoneyOrMask], for compact stat tiles. */
fun Double.asMoneyWholeOrMask(currencyCode: String, hidden: Boolean): String =
    if (hidden) AMOUNT_MASK else asMoneyWhole(currencyCode)

fun BigDecimal.asMoney(currencyCode: String): String =
    toDouble().asMoney(currencyCode)

/**
 * [asMoneyOrMask] for the exact type. Account balances are computed in
 * BigDecimal (see [com.xemmy.mmbank.domain.account.AccountBalanceCalculator]),
 * so they reach the UI without ever passing through a Double.
 */
fun BigDecimal.asMoneyOrMask(currencyCode: String, hidden: Boolean): String =
    if (hidden) AMOUNT_MASK else asMoney(currencyCode)

/** The numeral and ISO-code halves of a rendered money string, for split styling. */
data class MoneyParts(val numeral: String, val currencyCode: String?)

/**
 * Splits a display string like "+1,234.56 AED" into its numeral half (sign
 * included) and trailing currency code, so the code can render smaller and
 * lighter than the figures. Strings without a trailing code — the ••••••
 * hide-balances mask, quantities, plain text — come back whole with a null code.
 */
fun splitMoneyDisplay(display: String): MoneyParts {
    val spaceAt = display.lastIndexOf(' ')
    if (spaceAt <= 0) return MoneyParts(display, null)
    val tail = display.substring(spaceAt + 1)
    return if (Currencies.isCode(tail)) {
        MoneyParts(display.substring(0, spaceAt), tail)
    } else {
        MoneyParts(display, null)
    }
}

/**
 * Splits a numeral like "+1,234.56" or "≈ 129,289.66" into its leading
 * sign/approximation prefix and the digits, so a drawn currency symbol can
 * slot between them ("-Đ85.00") the way banking apps place it. Strings that
 * start with a digit (or contain none at all) come back with an empty prefix.
 */
fun splitLeadingSign(numeral: String): Pair<String, String> {
    val firstDigit = numeral.indexOfFirst { it.isDigit() }
    return if (firstDigit <= 0) "" to numeral
    else numeral.substring(0, firstDigit) to numeral.substring(firstDigit)
}

/** Crypto quantities keep full precision instead of 2-decimal money formatting. */
fun BigDecimal.asQuantity(): String = stripTrailingZeros().toPlainString()

/** Calendar day a timestamp falls on, in [zone] — the Activity feed's day-pill grouping key. */
fun Long.toLocalDate(zone: ZoneId = ZoneId.systemDefault()): LocalDate =
    Instant.ofEpochMilli(this).atZone(zone).toLocalDate()

/**
 * A day's heading in a list of payments: "Today · 10 Jul", "Yesterday · 9 Jul", then the date
 * ("3 Jul"), with the year for days outside this year ("3 Jul 2025").
 */
fun dayPillLabel(day: LocalDate, today: LocalDate = LocalDate.now(), say: Say = Say.English): String {
    val date = say.dates().short(day, today)
    return when (day) {
        today -> say("day_today", "Today · %1\$s", date)
        today.minusDays(1) -> say("day_yesterday", "Yesterday · %1\$s", date)
        else -> date
    }
}

/**
 * Converts amounts into the app's base currency using Forex rates fetched with
 * that base ("how many quote units per 1 base unit").
 */
object CurrencyMath {

    /** @param ratesFromBase quoteCode -> rate, where the map's base is [baseCurrency]. */
    fun toBase(
        amount: Double,
        fromCurrency: String,
        baseCurrency: String,
        ratesFromBase: Map<String, Double>,
    ): Double? = when {
        fromCurrency.equals(baseCurrency, ignoreCase = true) -> amount
        else -> ratesFromBase[fromCurrency.uppercase()]
            ?.takeIf { it != 0.0 }
            ?.let { amount / it }
    }
}

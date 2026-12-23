package com.xemmy.mmbank.ui.designsystem

import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.util.AMOUNT_MASK
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.asMoneyOrMask
import com.xemmy.mmbank.ui.util.asMoneyWholeOrMask
import com.xemmy.mmbank.ui.util.fractionDigitsFor
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

/** Which semantic money colour an amount takes. Mapped to MMTheme.colors in [MoneyText]. */
enum class MoneyTone { IN, OUT, NEUTRAL }

/** Credits are [MoneyTone.IN], spending is [MoneyTone.OUT], everything else is neutral. */
fun moneyToneFor(kind: TransactionKind): MoneyTone = when (kind) {
    TransactionKind.INCOME, TransactionKind.REFUND, TransactionKind.CASHBACK -> MoneyTone.IN
    TransactionKind.SPEND, TransactionKind.ATM -> MoneyTone.OUT
    TransactionKind.TRANSFER, TransactionKind.CARD_PAYMENT, TransactionKind.ADJUSTMENT -> MoneyTone.NEUTRAL
}

internal const val MINUS = "−"

/** "+" for credits, "−" for debits, nothing for internal moves; adjustments follow the amount's own sign. */
fun moneySignFor(kind: TransactionKind, amount: Double): String = when (kind) {
    TransactionKind.INCOME, TransactionKind.REFUND, TransactionKind.CASHBACK -> "+"
    TransactionKind.SPEND, TransactionKind.ATM -> MINUS
    TransactionKind.TRANSFER, TransactionKind.CARD_PAYMENT -> ""
    TransactionKind.ADJUSTMENT -> if (amount < 0) MINUS else "+"
}

/** Grouped magnitude with the currency's fraction digits (crypto trims to a 2-digit minimum). */
fun formatMoneyNumber(amount: Double, currencyCode: String): String {
    val max = fractionDigitsFor(currencyCode)
    val min = if (max > 2) 2 else max
    val nf = NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = min
        maximumFractionDigits = max
        roundingMode = RoundingMode.HALF_UP
    }
    return nf.format(abs(amount))
}

/**
 * The string [MoneyText] hands to AmountText: "−46.12 AED", or the mask when
 * [hidden]. The trailing code is what AmountText splits off (and replaces
 * with the drawn Dirham symbol for AED).
 */
fun moneyDisplayString(amount: Double, currencyCode: String, kind: TransactionKind, hidden: Boolean): String {
    if (hidden) return AMOUNT_MASK
    return moneySignFor(kind, amount) + formatMoneyNumber(amount, currencyCode) + " " + currencyCode
}

/**
 * Tile-sized magnitude: whole units below a million ("4,464"), then three
 * significant digits with a suffix ("1.06M", "10.6M", "1.2B").
 */
fun compactMoneyNumber(amount: Double): String {
    val a = abs(amount)
    val whole = BigDecimal.valueOf(a).setScale(0, RoundingMode.HALF_UP)
    if (whole < BigDecimal(1_000_000)) {
        return NumberFormat.getIntegerInstance(Locale.US).apply { roundingMode = RoundingMode.HALF_UP }.format(a)
    }
    val (scaled, suffix) = if (a >= 1e9) BigDecimal.valueOf(a / 1e9) to "B" else BigDecimal.valueOf(a / 1e6) to "M"
    val rounded = scaled.round(java.math.MathContext(3, RoundingMode.HALF_UP)).stripTrailingZeros()
    return rounded.toPlainString() + suffix
}

/** [moneyDisplayString] with [compactMoneyNumber] for 0-2 decimal currencies; crypto keeps its precision. */
fun moneyDisplayStringCompact(amount: Double, currencyCode: String, kind: TransactionKind, hidden: Boolean): String {
    if (hidden) return AMOUNT_MASK
    val number = if (fractionDigitsFor(currencyCode) > 2) formatMoneyNumber(amount, currencyCode) else compactMoneyNumber(amount)
    return moneySignFor(kind, amount) + number + " " + currencyCode
}

private data class UnitNames(val majorOne: String, val majorMany: String, val minorOne: String, val minorMany: String, val arabic: String)

private val UNIT_NAMES = mapOf(
    "AED" to UnitNames("dirham", "dirhams", "fils", "fils", "درهم"),
    "USD" to UnitNames("dollar", "dollars", "cent", "cents", "دولار"),
    "EUR" to UnitNames("euro", "euros", "cent", "cents", "يورو"),
    "GBP" to UnitNames("pound", "pounds", "penny", "pence", "جنيه إسترليني"),
)

/** "spent 46 dirhams": what happened to [spoken], the amount as it is read out. */
private fun spokenMove(kind: TransactionKind, spoken: String, say: Say): String = when (kind) {
    TransactionKind.SPEND -> say("spoken_spend", "spent %1\$s", spoken)
    TransactionKind.ATM -> say("spoken_atm", "withdrew %1\$s", spoken)
    TransactionKind.INCOME -> say("spoken_income", "received %1\$s", spoken)
    TransactionKind.REFUND -> say("spoken_refund", "refunded %1\$s", spoken)
    TransactionKind.CASHBACK -> say("spoken_cashback", "earned cashback of %1\$s", spoken)
    TransactionKind.TRANSFER -> say("spoken_transfer", "transferred %1\$s", spoken)
    TransactionKind.CARD_PAYMENT -> say("spoken_card_payment", "paid card with %1\$s", spoken)
    TransactionKind.ADJUSTMENT -> say("spoken_adjustment", "adjusted by %1\$s", spoken)
}

private fun plural(n: Long, one: String, many: String) = "$n ${if (n == 1L) one else many}"

/**
 * Spoken form for TalkBack, e.g. "spent 46 dirhams 12 fils". In English, known two-decimal
 * currencies read in major and minor units; anything else reads "<number> <CODE>". In Arabic the
 * figure is read with the currency's name ("46.12 درهم"), which needs no plural forms.
 * Hidden amounts read "amount hidden" and never leak the figure.
 */
fun moneyContentDescription(
    amount: Double,
    currencyCode: String,
    kind: TransactionKind,
    hidden: Boolean,
    say: Say = Say.English,
): String {
    if (hidden) return say("spoken_hidden", "amount hidden")
    return spokenMove(kind, spokenAmount(amount, currencyCode, say), say)
}

/**
 * Spoken form of a figure that is no movement of money: a balance, a price, a total. "101,312
 * dirhams", or "minus 23 dirhams 5 fils" when [amount] is below zero.
 */
fun moneyFigureDescription(amount: Double, currencyCode: String, hidden: Boolean, say: Say = Say.English): String {
    if (hidden) return say("spoken_hidden", "amount hidden")
    val spoken = spokenAmount(amount, currencyCode, say)
    return if (amount < 0) say("spoken_minus", "minus %1\$s", spoken) else spoken
}

private fun spokenAmount(amount: Double, currencyCode: String, say: Say): String {
    val names = UNIT_NAMES[currencyCode]
    if (say.rightToLeft) return "${formatMoneyNumber(amount, currencyCode)} ${names?.arabic ?: currencyCode}"
    if (names == null || fractionDigitsFor(currencyCode) != 2) return "${formatMoneyNumber(amount, currencyCode)} $currencyCode"
    val cents = BigDecimal.valueOf(abs(amount)).setScale(2, RoundingMode.HALF_UP).movePointRight(2).toLong()
    val major = cents / 100
    val minor = cents % 100
    return when {
        major == 0L && minor == 0L -> "0 ${names.majorMany}"
        major == 0L -> plural(minor, names.minorOne, names.minorMany)
        minor == 0L -> plural(major, names.majorOne, names.majorMany)
        else -> plural(major, names.majorOne, names.majorMany) + " " + plural(minor, names.minorOne, names.minorMany)
    }
}

/**
 * Plain money string for running text (sentences, captions, summary lines)
 * where a coloured [MoneyText] cannot be embedded. Keeps the amount's own sign
 * and the app-wide number format; the mask when [hidden].
 */
fun moneyLabel(amount: Double, currencyCode: String, hidden: Boolean = false): String =
    amount.asMoneyOrMask(currencyCode, hidden)

/** [moneyLabel] for exact balances held as BigDecimal. */
fun moneyLabel(amount: BigDecimal, currencyCode: String, hidden: Boolean = false): String =
    amount.asMoneyOrMask(currencyCode, hidden)

/** "2,329.00 – 5,101.88 AED": the currency once, and one amount when both ends are the same. */
fun moneyRangeLabel(low: BigDecimal, high: BigDecimal, currencyCode: String, hidden: Boolean = false): String {
    val top = moneyLabel(high, currencyCode, hidden)
    return if (hidden || moneyLabel(low, currencyCode) == top) top else "${formatMoneyNumber(low.toDouble(), currencyCode)} – $top"
}

/** [moneyLabel] rounded to whole units, for compact stat tiles. */
fun moneyLabelWhole(amount: Double, currencyCode: String, hidden: Boolean = false): String =
    amount.asMoneyWholeOrMask(currencyCode, hidden)

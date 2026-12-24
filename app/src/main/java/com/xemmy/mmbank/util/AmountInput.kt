package com.xemmy.mmbank.util

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Parses an amount the way people type it, in either locale convention:
 * "1,250.50", "12,50", "1.250,50", "2 000", " -300 ".
 *
 * The old per-screen `replace(",", "")` turned the decimal comma "12,50"
 * into 1250 -- a x100 error saved silently. The rule here: whichever of
 * `,` / `.` appears LAST is the decimal mark when both are present; a lone
 * comma followed by one or two digits is a decimal comma; a comma followed
 * by exactly three digits (or repeated commas) is a thousands separator.
 *
 * Every helper reads what an Arabic keyboard types first ([ascii]): "١٢٫٥"
 * is 12.5, the same as "12.5".
 *
 * Null for blank or unparseable input.
 */
object AmountInput {

    /** Invisible direction marks an RTL keyboard or a paste can put around a number. */
    private val DIRECTION_MARKS = setOf(
        '\u200E', '\u200F', '\u061C',
        '\u202A', '\u202B', '\u202C', '\u202D', '\u202E',
        '\u2066', '\u2067', '\u2068', '\u2069',
    )

    /**
     * [raw] as a plain ASCII number: Arabic-Indic digits folded ([Digits.fold]),
     * the Arabic decimal mark "٫" as ".", the Arabic thousands mark "٬" and
     * comma "،" as ",", the Arabic percent sign "٪" as "%", and direction
     * marks removed. Everything else is left as typed.
     */
    fun ascii(raw: String): String {
        val folded = Digits.fold(raw)
        return buildString(folded.length) {
            for (c in folded) {
                when (c) {
                    in DIRECTION_MARKS -> Unit
                    '\u066B' -> append('.')
                    '\u066C', '\u060C' -> append(',')
                    '\u066A' -> append('%')
                    else -> append(c)
                }
            }
        }
    }

    fun parse(raw: String): BigDecimal? {
        var s = ascii(raw).trim()
            .replace(" ", "").replace(" ", "").replace(" ", "").replace("'", "")
        if (s.isEmpty()) return null
        val lastComma = s.lastIndexOf(',')
        val lastDot = s.lastIndexOf('.')
        s = when {
            lastComma >= 0 && lastDot >= 0 ->
                if (lastComma > lastDot) s.replace(".", "").replace(',', '.')
                else s.replace(",", "")
            lastComma >= 0 -> {
                val commas = s.count { it == ',' }
                val fractionDigits = s.length - lastComma - 1
                if (commas == 1 && fractionDigits in 1..2) s.replace(',', '.')
                else s.replace(",", "")
            }
            lastDot >= 0 && s.count { it == '.' } > 1 -> s.replace(".", "")
            else -> s
        }
        return s.toBigDecimalOrNull()
    }

    /** A stored amount as the text its field starts with, every decimal kept: "100", "12.345". */
    fun fieldText(value: BigDecimal): String =
        if (value.signum() == 0) "0" else value.stripTrailingZeros().toPlainString()

    /**
     * [value] as the text an amount field starts with: rounded to cents, no
     * grouping, no exponent -- "2976.43", never "2976.4300000000003" or
     * "1.2E7". Empty when [value] is not finite.
     */
    fun fieldText(value: Double): String {
        if (!value.isFinite()) return ""
        val cents = BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP)
        // Android's stripTrailingZeros leaves a zero as "0.00"; say "0" on every runtime.
        return if (cents.signum() == 0) "0" else cents.stripTrailingZeros().toPlainString()
    }

    /** A typed whole number (a day of the month, a count, a limit); null when blank or not a whole number. */
    fun wholeNumber(raw: String): Int? = ascii(raw).trim().toIntOrNull()

    /**
     * A typed percentage: "8", "8%", "7,5" or "٧٫٥٪" -> 8.0 / 8.0 / 7.5 / 7.5.
     * Null when blank, not a number, or not finite.
     */
    fun percent(raw: String): Double? =
        ascii(raw).trim().removeSuffix("%").trim().replace(',', '.')
            .toDoubleOrNull()?.takeIf { it.isFinite() }
}

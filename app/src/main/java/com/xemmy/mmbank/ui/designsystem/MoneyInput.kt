package com.xemmy.mmbank.ui.designsystem

import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.util.AmountInput
import java.math.BigDecimal

/** Shown under a money field that holds something that isn't an amount. */
const val MONEY_FIELD_HINT = "Enter an amount like 125.50"

private val PLAIN_AMOUNT = Regex("""^\d*\.?\d+$|^\d+\.$""")
/** "1,250,000" and the Indian "12,50,000" (lakh) grouping. */
private val GROUPED_AMOUNT = Regex("""^(?:\d{1,2}(,\d{2})+,\d{3}|\d{1,3}(,\d{3})+)(\.\d+)?$""")
/** "12,50" and "1.250,50": a number pad set to a European language has a comma and no point. */
private val COMMA_AMOUNT = Regex("""^(?:\d+|\d{1,3}(\.\d{3})+),\d{1,2}$""")

/** ASCII digits, and the Arabic decimal/thousands marks as "." and ",", from an Arabic keypad. */
private fun asciiAmount(text: String): String = AmountInput.ascii(text)

/**
 * Parses what a person typed into an amount. Accepts "125.50", ".5", "1,250.50", "12,50",
 * "1,00,000" and Arabic-Indic digits, read the same way as everywhere else ([AmountInput.parse]);
 * returns null for blank, negative, signed, or otherwise unparseable text.
 */
fun parseMoneyInput(text: String): BigDecimal? {
    val t = asciiAmount(text.trim())
    if (t.isEmpty()) return null
    val cleaned = when {
        GROUPED_AMOUNT.matches(t) -> t.replace(",", "")
        PLAIN_AMOUNT.matches(t) -> t
        COMMA_AMOUNT.matches(t) -> t.replace(".", "").replace(',', '.')
        else -> return null
    }
    return cleaned.toBigDecimalOrNull()
}

/**
 * Live input filter for the decimal keypad: keeps digits, thousands commas and a
 * single decimal point, dropping everything else (pasted text, spaces, signs).
 */
fun sanitizeMoneyInput(text: String): String {
    val sb = StringBuilder()
    var seenDot = false
    for (c in asciiAmount(text)) {
        if (c in '0'..'9' || c == ',') {
            sb.append(c)
        } else if (c == '.' && !seenDot) {
            sb.append(c)
            seenDot = true
        }
    }
    return sb.toString()
}

/** [sanitizeMoneyInput] for a balance, which can be below zero: a minus in front is kept. */
fun sanitizeSignedMoneyInput(text: String): String {
    val first = text.firstOrNull { !it.isWhitespace() && it.category != CharCategory.FORMAT }
    return (if (first == '-' || first == '\u2212') "-" else "") + sanitizeMoneyInput(text)
}

/** The ± button of a balance field: "12" to "-12" and back; an empty field gets its minus first. */
fun flipSign(text: String): String = if (text.startsWith("-")) text.drop(1) else "-$text"

/**
 * The error to show under a money field, or null when it's fine. Blank is fine
 * unless [required]; callers pass `required = false` until the field is touched.
 */
fun moneyFieldError(
    text: String,
    maxFractionDigits: Int = 2,
    required: Boolean = false,
    allowZero: Boolean = false,
    say: Say = Say.English,
): String? {
    if (text.isBlank()) return if (required) say("money_field_hint", MONEY_FIELD_HINT) else null
    val value = parseMoneyInput(text) ?: return say("money_field_hint", MONEY_FIELD_HINT)
    if (value.signum() <= 0 && !allowZero) return say("money_field_zero", "Amount must be greater than 0")
    if (value.scale() > maxFractionDigits) {
        return if (maxFractionDigits == 0) {
            say("money_field_whole", "Use a whole number")
        } else {
            say("money_field_decimals", "Use at most %1\$s decimal places", maxFractionDigits.toString())
        }
    }
    return null
}

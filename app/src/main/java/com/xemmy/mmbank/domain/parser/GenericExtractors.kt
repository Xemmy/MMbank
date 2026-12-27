package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.model.Currencies
import com.xemmy.mmbank.domain.model.TransactionDirection
import java.math.BigDecimal

/**
 * Generic fallback extraction for signature-routed messages: when a rule is
 * selected by plain-text signature instead of a regex capture pattern, these
 * shared extractors recover the amount/currency and (best-effort) merchant
 * from the raw text.
 *
 * Both functions expect [TextNormalizer]-normalized input (ASCII digits,
 * collapsed whitespace), which is what [TransactionParser] matches against.
 */
object GenericExtractors {

    /**
     * Amount plus the currency token found next to it (null if unrecognizable). [start] and [end]
     * are the first and last character of the two together.
     */
    data class ExtractedAmount(val amount: BigDecimal, val currencyCode: String?, val start: Int = 0, val end: Int = 0)

    internal val CUR = MessageCurrencies.ANY

    // "Plausible" number: optional thousands separators, at most 3 decimals.
    // The WHOLE guard after each use rejects longer decimal tails instead
    // of silently truncating them, and [hasItsDecimals] the third decimal of a
    // currency that has two ("AED 46.123" is a rate, "KWD 46.123" an amount).
    internal const val NUM = "${AmountPatterns.INTEGER}(?:\\.\\d{1,3})?"

    /** Whether [number] has no more decimals than an amount in [currencyCode] can have. */
    internal fun hasItsDecimals(number: BigDecimal, currencyCode: String?): Boolean =
        number.scale() <= maxOf(2, currencyCode?.let(Currencies::decimals) ?: 2)

    // One flexible pattern for every currency-adjacent layout seen in the
    // reference notifications: "AED 38.47", "AED187.64" (non-spaced),
    // "38.47 AED" (trailing currency), "1,234.56" thousands. A bare number
    // with no adjacent currency is deliberately NOT plausible — signature
    // routing must never guess.
    private val AMOUNT = Regex(
        "(?<cur1>$CUR)(?![A-Za-z])\\s?(?<amt1>$NUM)${AmountPatterns.WHOLE}" +
            "|(?<amt2>$NUM)${AmountPatterns.WHOLE}\\s?(?<cur2>$CUR)(?![A-Za-z])",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Returns the first plausible currency-adjacent amount in text order, or
     * null when none exists. Zero and negative values are not plausible
     * (a fabricated zero-amount transaction is worse than an unparsed message),
     * so scanning continues past them.
     */
    fun extractAmount(text: String): ExtractedAmount? = amounts(text).firstOrNull()

    /** Every plausible amount of [text], in text order. */
    fun amounts(text: String): Sequence<ExtractedAmount> = sequence {
        var from = 0
        while (from < text.length) {
            val match = AMOUNT.find(text, from) ?: break
            from = match.range.last + 1
            val trailing = match.rangeOrNull("amt2")
            if (trailing != null && currencyIsForTheNextNumber(text, trailing, match.range.last)) {
                from = trailing.last + 1
                continue
            }
            val raw = match.groupOrNull("amt1") ?: match.groupOrNull("amt2") ?: continue
            val amount = raw.replace(",", "").toBigDecimalOrNull() ?: continue
            if (amount.signum() <= 0) continue
            val currency = (match.groupOrNull("cur1") ?: match.groupOrNull("cur2"))
                ?.let(CurrencyNormalizer::normalize)
            if (!hasItsDecimals(amount, currency)) continue
            yield(ExtractedAmount(amount, currency, match.range.first, match.range.last))
        }
    }

    /** A number right after the currency, but not a date or a time ("50 AED 24/12/2026"). */
    private val NUMBER_NEXT = Regex("^\\s?${AmountPatterns.INTEGER}(?<cents>\\.\\d{1,3})?(?!\\d|[/:\\-]\\d)(?<own>\\s?(?:$CUR)(?![A-Za-z]))?", RegexOption.IGNORE_CASE)
    private val DATE_BEFORE = Regex("\\d[/:\\-]$")

    /**
     * "Card No 4321XXXX1234 AED 88.00", "24/12/2026 AED 88.00": the whole number at [number] is a card
     * ending or part of a date, and the currency that ends at [currencyEnd] belongs to the figure after it.
     */
    internal fun currencyIsForTheNextNumber(text: String, number: IntRange, currencyEnd: Int): Boolean {
        if ('.' in text.substring(number)) return false
        val next = NUMBER_NEXT.find(text.substring(currencyEnd + 1)) ?: return false
        return ParseGuards.isIdentifierAmount(text, number) ||
            DATE_BEFORE.containsMatchIn(text.substring(0, number.first).takeLast(3)) ||
            // "50 USD 183.65 AED" is two figures, each with its own currency after it.
            (next.groupOrNull("cents") != null && next.groupOrNull("own") == null)
    }

    private val NUMBER_ENDS = Regex("(?<![\\d.,/:\\-])(?<number>${AmountPatterns.INTEGER}(?:\\.\\d{1,3})?)\\s?$")
    private val OWN_CURRENCY = Regex("^\\s?(?:$CUR)(?![A-Za-z])(?!\\s?\\d)", RegexOption.IGNORE_CASE)

    /**
     * The same from the other side: in "50 USD 183.65 AED" the currency that starts at [currencyStart]
     * belongs to the 50, because the number after it, ending at [numberEnd], has its own.
     */
    internal fun currencyIsForTheNumberBefore(text: String, currencyStart: Int, numberEnd: Int): Boolean {
        if (!OWN_CURRENCY.containsMatchIn(text.substring(numberEnd + 1))) return false
        val before = NUMBER_ENDS.find(text.substring(0, currencyStart))?.rangeOrNull("number") ?: return false
        return !ParseGuards.isIdentifierAmount(text, before)
    }

    private val CREDIT_DIRECTION_KEYWORDS = Regex(
        "(?<!will be\\s)(?<!to be\\s)(?<!be\\s)\\b(?:received|incoming|deposited)\\b(?!\\s+by\\b)",
        RegexOption.IGNORE_CASE,
    )
    private val DEBIT_DIRECTION_KEYWORDS = Regex("\\b(?:paid|purchased|sent|spent|debited|deducted|withdrawn|charged)\\b", RegexOption.IGNORE_CASE)

    /**
     * Direction implied by explicit wording in [text], for signature-routed
     * rules whose direction is otherwise a single static default regardless
     * of content (e.g. "Binance Mastercard" defaults to DEBIT, but a message
     * that actually says "received" must still credit the account). Returns
     * null when neither vocabulary is present, so the caller keeps the rule's
     * own default; when both appear, the earlier keyword in the text wins.
     */
    fun detectDirectionOverride(text: String): TransactionDirection? {
        val creditAt = CREDIT_DIRECTION_KEYWORDS.find(text)?.range?.first
        val debitAt = DEBIT_DIRECTION_KEYWORDS.find(text)?.range?.first
        return when {
            creditAt == null && debitAt == null -> null
            debitAt == null || (creditAt != null && creditAt < debitAt) -> TransactionDirection.CREDIT
            else -> TransactionDirection.DEBIT
        }
    }

    // Merchant clause: text trailing " at " / " to " up to the next sentence,
    // clause or line boundary. The lookahead also stops before trailing status
    // verbs ("was successful", "is confirmed"), attached-card phrases ("with
    // your ... Mastercard"), dates ("on 12/06") and reference codes, per the
    // notification shapes this scraper exists for.
    private val MERCHANT_CLAUSE = Regex(
        "(?:^|\\s)(?:at|to)\\s+(?<merchant>[^.,;:!?\\n]{2,40}?)" +
            "(?=\\s+(?:was|is|has|had|will|were|with|using|via|ref|txn)\\b|\\s+on\\s+\\d|[.,;:!?\\n]|$)",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Best-effort merchant extraction. Primary: the first " at "/" to " clause.
     * Fallbacks: the prominent app header / vendor label — the notification
     * [title] when the merchant IS the title (the 99123.jpg Binance Mastercard
     * shape: title "CARREFOUR-MAF MKT MALL", body "AED187.64 with Binance
     * Mastercard ••8642"), else a leading "Vendor Label: …" segment. Returns
     * null when nothing usable is found — merchant failure is non-fatal for
     * signature routing.
     */
    fun extractMerchant(text: String, title: String? = null): String? {
        MERCHANT_CLAUSE.find(text)
            ?.groupOrNull("merchant")
            ?.let(::clean)
            ?.let { return it }

        // Digits in a header candidate usually mean it is an amount/date
        // fragment ("Transaction of AED 38.47"), not a vendor label.
        title?.trim()
            ?.takeIf { it.length in 2..40 && it.any { c -> c.isLetter() } && it.none { c -> c.isDigit() } }
            ?.let { return clean(it) }

        val header = text.substringBefore(':', missingDelimiterValue = "").trim()
        if (header.length in 2..40 && header.any { it.isLetter() } && header.none { it.isDigit() }) {
            return clean(header)
        }
        return null
    }

    // Card/account suffix markers: "*208", "••8642", "•• 8642", "XXX520001"
    // after a marker. Kept separate from the regex rules' ACCTAIL because
    // signature-routed messages never run a regex at all.
    private val ACCOUNT_SUFFIX = Regex("[*•]+\\s?(?<suffix>[Xx]*\\d{3,20})")

    /** Account/card number suffix ("8642" from "••8642"), or null. */
    fun extractAccountSuffix(text: String): String? =
        ACCOUNT_SUFFIX.find(text)?.groupOrNull("suffix")?.takeIf { it.isNotBlank() }

    private fun clean(raw: String): String? = raw
        .trim()
        .trimEnd('.', ',', '-', ':', '!', '?')
        .trim()
        .takeIf { it.length >= 2 }
}

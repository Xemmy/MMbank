package com.xemmy.mmbank.domain.parser

/**
 * Hides the money figures in a bank message, for the screens that show the
 * raw SMS while Hide balances is on. Only the figures change: the words, the
 * currency, card endings, dates, times, one-time codes and reference numbers
 * stay readable, so the user can still tell which message it was.
 *
 * A number is a money figure when
 *  - a currency is right before or after it: "AED 125.50", "125.50 AED",
 *    "Dhs.40", "$9.99", "د.إ ١٢٥٫٥٠", "125 درهم";
 *  - a balance, limit or amount word comes shortly before it:
 *    "Avl bal: 1,234", "الرصيد المتوفر 106494.95", "Amt 125";
 *  - or, anywhere, it has exactly two decimals ("125.50") or thousands
 *    groups ("20,000", "1,00,000").
 *
 * A number right after a card or account marker ("XXX1234", "**1234",
 * "ending 1234", "a/c 1234", "card 4321", "Ref: 12,345") is an id and stays,
 * and so do the pieces of a date or time ("12.12.2026", "10:30").
 *
 * Arabic-Indic digits and separators are read like ASCII ones, and the text
 * keeps its own digits wherever nothing is hidden. A plain whole number with
 * no currency or balance word near it ("spent 50") is left alone: without
 * that context it can't be told apart from a code or a count.
 */
object MessageAmountMask {

    const val DEFAULT_MASK = "••••••"

    private const val INTEGER = AmountPatterns.INTEGER

    // Known codes, symbols and Arabic names only, letter-fenced so a word that
    // merely contains a code ("Mrs", "hours") is never a currency. "TRY" is
    // left out on purpose: "try 2 hours later" would lose its "2".
    private const val CURRENCY =
        "(?:(?<![A-Za-z])(?:USDT|USDC|USD|EUR|GBP|SAR|AED|DHS|DH|EGP|KWD|QAR|OMR|BHD|JOD|LBP|IQD|INR|RS|PKR|PHP" +
            "|JPY|CNY|CHF|CAD|AUD|THB|MYR|SGD|HKD|NZD|SEK|NOK|DKK|ZAR|RUB|KRW|IDR|VND|BDT|LKR|NPR|PLN|CZK|BRL|MXN" +
            "|BTC|ETH)(?![A-Za-z])" +
            "|[$€£₹₺¥]|ر\\.\\s?س|د\\.\\s?إ|ج\\.\\s?م|د\\.\\s?ك|ر\\.\\s?ق|ر\\.\\s?ع|د\\.\\s?ب|د\\.\\s?ا|ل\\.\\s?ل" +
            "|ريال|درهم|دراهم|جنيه|دينار|دولار)"

    // A card ending or an id right after its marker is never a figure.
    private const val NOT_AN_ID =
        "(?<![*xX#•])" +
            "(?<!(?<![A-Za-z])(?:ending|ending with|ending in|ends with|card|card no|no|number|a/c|acc|acct|account" +
            "|ref|ref no)[\\s:.]{1,2})"

    /** Not the tail of a longer number, a date or a time, and not an id. */
    private const val BEFORE = "(?<!\\d)(?<!\\d[.,:/])$NOT_AN_ID"

    /** Not followed by more digits, or by another date/time piece. */
    private const val AFTER = "(?!\\d)(?![.,:/]\\d)"

    // Next to a currency or a balance word any written amount counts: Western
    // and Indian groups, a European "1.234,56" and a decimal comma ("12,50").
    private const val FIGURE = "(?:$INTEGER|\\d{1,3}(?:\\.\\d{3})+)(?:[.,]\\d+)?"

    // Spaces (also no-break and narrow ones), direction marks and a colon.
    private const val GAP = "[\\s\\u00A0\\u202F\\u200E\\u200F\\u061C:]{0,3}"

    private const val FIGURE_WORD =
        "(?:(?<![A-Za-z])(?:available|avail|avl|balance|bal|limit|amount|amt)(?![A-Za-z])" +
            "|رصيد|الحد|المتاح|المتوفر|المتبقي|مبلغ)"

    // Each pattern's group 1 is the figure to hide; every other group is non-capturing.
    private val PATTERNS = listOf(
        "$CURRENCY\\.?$GAP[-+]?\\s?($BEFORE$FIGURE$AFTER)",
        "($BEFORE$FIGURE$AFTER)$GAP$CURRENCY",
        "$FIGURE_WORD[^\\d\\n/]{0,12}?($BEFORE$FIGURE$AFTER)",
        "($BEFORE$INTEGER\\.\\d{2}$AFTER)",
        "($BEFORE(?=\\d{1,3},\\d{2})$INTEGER(?:\\.\\d+)?$AFTER)",
    ).map { Regex(it, RegexOption.IGNORE_CASE) }

    /** [message] with each money figure replaced by [mask]; unchanged when it has none. */
    fun mask(message: String, mask: String = DEFAULT_MASK): String {
        if (message.isEmpty()) return message
        val folded = fold(message)
        val figures = PATTERNS
            .flatMap { pattern -> pattern.findAll(folded).mapNotNull { it.groups[1]?.range }.toList() }
            .sortedBy { it.first }
        if (figures.isEmpty()) return message
        val merged = mutableListOf<IntRange>()
        for (range in figures) {
            val last = merged.lastOrNull()
            if (last != null && range.first <= last.last + 1) {
                merged[merged.lastIndex] = last.first..maxOf(last.last, range.last)
            } else {
                merged += range
            }
        }
        return buildString {
            var at = 0
            for (range in merged) {
                append(message, at, range.first)
                append(mask)
                at = range.last + 1
            }
            append(message, at, message.length)
        }
    }

    /**
     * Arabic-Indic digits and the Arabic decimal and thousands separators as
     * ASCII, one character for one, so a match's indices fit [mask]'s input.
     */
    private fun fold(text: String): String = buildString(text.length) {
        for (c in text) {
            append(
                when (c) {
                    in '٠'..'٩' -> '0' + (c - '٠')
                    in '۰'..'۹' -> '0' + (c - '۰')
                    '٫' -> '.'
                    '٬' -> ','
                    else -> c
                },
            )
        }
    }
}

package com.xemmy.mmbank.domain.parser

/**
 * Normalizes captured message text before regex matching so a single set of
 * patterns can handle mixed-language bank messages:
 *  - Arabic-Indic (٠١٢٣٤٥٦٧٨٩) and Eastern Arabic-Indic (۰۱۲۳۴۵۶۷۸۹) digits -> ASCII
 *  - Arabic decimal (٫) -> '.' and Arabic thousands separator (٬) -> ','
 *  - Strips characters nobody sees: direction marks that banks embed in RTL messages, and
 *    zero-width spaces and joiners. On the phone "OTP" followed by one is not the word "OTP".
 *  - Collapses runs of whitespace, including non-breaking and other Unicode spaces
 */
object TextNormalizer {

    private val INVISIBLE = Regex("[\\u200b-\\u200f\\u061c\\u00ad\\u202a-\\u202e\\u2060-\\u2069\\ufeff]")
    // Java's \s misses NBSP and the other Unicode spaces banks put between
    // "AED" and the amount, which broke every "AED\s*123" pattern.
    private val WHITESPACE = Regex("[\\s\\u0085\\u00a0\\u1680\\u2000-\\u200a\\u2028\\u2029\\u202f\\u205f\\u3000]+")

    /** [text] without the characters nobody sees. */
    fun withoutInvisible(text: String): String = text.replace(INVISIBLE, "")

    fun normalize(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '٠'..'٩' -> sb.append(('0' + (ch - '٠')))   // ٠-٩
                in '۰'..'۹' -> sb.append(('0' + (ch - '۰')))   // ۰-۹
                '٫' -> sb.append('.')                                     // ٫ arabic decimal
                '٬' -> sb.append(',')                                     // ٬ arabic thousands
                else -> sb.append(ch)
            }
        }
        return withoutInvisible(sb.toString())
            .replace(WHITESPACE, " ")
            .trim()
    }
}

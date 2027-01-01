package com.xemmy.mmbank.domain.categorize

import com.xemmy.mmbank.util.Digits
import java.text.Normalizer

/**
 * Turns the noisy merchant string a bank prints into plain lowercase word tokens the shop list
 * can be looked up by: `SP * SHOPNAME`, `CARREFOUR MOE 1234 DUBAI AE`, `PAYPAL *NETFLIX`,
 * `Starbucks LLC`, `مطعم الشام`.
 *
 * Pure. Never rewrites what is stored: the matcher calls it on a copy.
 */
object MerchantCleaner {

    class Cleaned(
        /** Word tokens, lowercase, accents and Arabic letter variants folded, digits dropped. */
        val tokens: List<String>,
        /** The payment processor that stood in front ("paypal", "sp"), when one did. */
        val paidVia: String?,
    ) {
        val text: String get() = tokens.joinToString(" ")
    }

    /** A processor prefix is only dropped when `*` follows, so "Google Play" keeps "google". */
    private val PROCESSOR_STAR = Regex(
        """^\s*(sp|sq|paypal|checkout\.com|paytabs|tap|gpay|google|amzn mktp|amazon mktpl?|mkp)\s*\*\s*""",
        RegexOption.IGNORE_CASE,
    )

    /** Payment-rail words banks put in front of the merchant. */
    private val LEADING_NOISE = setOf(
        "pos", "purchase", "purch", "card", "ecom", "ecomm", "tfr", "pmt", "payment", "debit",
        "credit", "visa", "mastercard", "www", "http", "https", "online", "txn", "trx",
    )

    /** Place names and company suffixes banks put at the end, dropped from the tail only. */
    private val TRAILING_NOISE = setOf(
        "dubai", "dxb", "auh", "abu", "dhabi", "abudhabi", "sharjah", "shj", "ajman", "rak",
        "alain", "fujairah", "uaq", "ae", "uae", "are", "دبي", "ابوظبي", "الشارقه",
        "llc", "fze", "fzco", "fz", "fzc", "ltd", "est", "co", "trading", "inc", "l", "c",
        "branch", "br",
    )

    fun clean(raw: String?): Cleaned {
        if (raw.isNullOrBlank()) return Cleaned(emptyList(), null)
        var text = raw.trim()
        var via: String? = null
        PROCESSOR_STAR.find(text)?.let {
            via = it.groupValues[1].lowercase()
            text = text.substring(it.range.last + 1)
        }
        val tokens = tokenize(text).toMutableList()
        while (tokens.size > 1 && tokens.first() in LEADING_NOISE) tokens.removeAt(0)
        while (tokens.size > 1 && tokens.last() in TRAILING_NOISE) tokens.removeAt(tokens.lastIndex)
        return Cleaned(tokens, via)
    }

    /** The same folding the shop list's own entries go through, so both sides compare equal. */
    fun tokenize(text: String): List<String> {
        val folded = fold(Digits.fold(text)).lowercase()
        val out = ArrayList<String>()
        val word = StringBuilder()
        for (c in folded) {
            if (c.isLetter()) word.append(c) else {
                // An apostrophe joins ("mcdonald's" -> "mcdonalds"); anything else splits.
                if (c == '\'' || c == '’') continue
                if (word.isNotEmpty()) { out += word.toString(); word.clear() }
            }
        }
        if (word.isNotEmpty()) out += word.toString()
        return out
    }

    private fun fold(text: String): String {
        val noAccents = Normalizer.normalize(text, Normalizer.Form.NFD)
            .filterNot { Character.getType(it) == Character.NON_SPACING_MARK.toInt() }
        return buildString(noAccents.length) {
            for (c in noAccents) {
                when (c) {
                    'أ', 'إ', 'آ' -> append('ا')
                    'ة' -> append('ه')
                    'ى' -> append('ي')
                    'ـ' -> Unit
                    else -> append(c)
                }
            }
        }
    }
}

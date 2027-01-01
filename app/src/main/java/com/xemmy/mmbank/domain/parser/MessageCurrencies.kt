package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.model.Currencies

/**
 * The currencies a message can name: the one list behind the built-in rules, the amount and balance
 * readers, the masker and the statement import (0.201.2). They had seven lists of their own, so a
 * purchase in baht was read and its message explained as "not a currency MMbank reads yet", and one
 * in Georgian lari or Philippine pesos was not read at all.
 *
 * Only known codes, symbols and Arabic names count, so a stray 3-letter word is never money. The
 * usual codes are read in any case ("Aed 50"); the rest of the world's only in capitals, and never
 * the ones that are also words or common abbreviations ([WORDS]).
 */
object MessageCurrencies {

    /** Read in any case. Dh, Dhs and "Dhs." are how the dirham is often written. */
    private const val USUAL =
        "USDT|USDC|USD|EUR|GBP|SAR|AED|EGP|KWD|QAR|OMR|BHD|JOD|LBP|IQD|INR|PKR|JPY|CNY|CHF|CAD|AUD" +
            "|THB|MYR|SGD|HKD|NZD|SEK|NOK|DKK|ZAR|RUB|KRW|IDR|VND|BDT|LKR|NPR|PLN|CZK|BRL|MXN|DHS?\\.?"

    /** Codes that capitals alone don't tell from a word: "TOP 10", "BOB", "ADNOC STN 123". */
    private val WORDS = setOf("ALL", "BAM", "BOB", "COP", "CUP", "MOP", "PEN", "SOS", "STN", "TOP", "TRY", "WST")

    private val REST: String = run {
        val usual = USUAL.split('|').toSet()
        (Currencies.MONEY + "BGN" + "SYP").distinct().filter { it !in usual && it !in WORDS }.joinToString("|")
    }

    /** "S$ 50" is Singapore's dollar and "R$ 50" Brazil's real; a sign alone is the best known money with it. */
    private const val SIGNS = "(?<![A-Za-z])(?:US|HK|NZ|NT|S|A|C|R)[$]|[$€£₹₺¥]"

    /** Arabic abbreviations and names; a name with its country comes before the bare one. */
    private const val ARABIC =
        "ر\\.\\s?س|د\\.\\s?إ|ج\\.\\s?م|د\\.\\s?ك|ر\\.\\s?ق|ر\\.\\s?ع|د\\.\\s?ب|د\\.\\s?ا|ل\\.\\s?ل" +
            "|ريال\\s+(?:قطري|عماني|يمني)|ريال|درهم\\s+مغربي|درهم|جنيه\\s+[إا]سترليني|جنيه" +
            "|دينار\\s+(?:كويتي|بحريني|[أا]ردني|عراقي|تونسي)|دولار|يورو|ليرة\\s+تركية|روبية\\s+(?:هندية|باكستانية)"

    // The look-ahead lets everything but a word in capitals fail on its first letters.
    private val REST_IN_CAPITALS = "(?-i:(?=[A-Z]{3})(?:$REST))"

    /** One currency, fenced at the start: for a pattern read with IGNORE_CASE, before `(?![A-Za-z])`. */
    val ANY: String = "(?<![A-Za-z])(?:$USUAL|TRY|$REST_IN_CAPITALS)|$SIGNS|$ARABIC"

    /** [ANY] for text nobody checked for money first: "try 2 hours later" keeps its 2. */
    val ANY_IN_PROSE: String = "(?<![A-Za-z])(?:$USUAL|$REST_IN_CAPITALS|(?-i:TRY))|$SIGNS|$ARABIC"

    /** Every code [ANY] reads, for a text that is searched for a bare code. */
    val CODES: Set<String> = (USUAL.substringBeforeLast('|').split('|') + "TRY" + REST.split('|')).toSet()
}

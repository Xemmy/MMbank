package com.xemmy.mmbank.domain.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import java.util.Currency
import java.util.Locale

/**
 * The currencies the app offers, and what counts as a currency code: one list and one rule for every
 * form (0.197.0). Seven forms used to take a typed code, each with its own rule, and a mistyped one
 * was saved quietly and then never converted.
 */
object Currencies {

    /** 3-5 capital letters: ISO 4217 (AED) plus crypto tickers, notably USDT (4) and MATIC (5). */
    const val MIN_LENGTH = 3
    const val MAX_LENGTH = 5

    /** Crypto tickers: shown with up to 8 decimals, and never a default currency. */
    val CRYPTO: Set<String> = linkedSetOf(
        "USDT", "USDC", "BTC", "ETH", "BNB", "SOL", "XRP", "ADA", "DOGE", "MATIC", "BUSD", "DOT", "LTC", "TRX",
    )

    /** Decimals of an amount in [code]: 2 for most money, 3 for the Kuwaiti dinar, none for the yen, 8 for a coin. */
    fun decimals(code: String): Int {
        if (code in CRYPTO) return 8
        return try {
            Currency.getInstance(code).defaultFractionDigits.let { if (it < 0) 2 else it }
        } catch (_: IllegalArgumentException) {
            2
        }
    }

    /**
     * [amount] as it is kept in [code]: never cut shorter than the currency itself is (1.255 KWD stays
     * 1.255), and never shorter than cents, which some messages print even for a currency without them.
     */
    fun rounded(amount: BigDecimal, code: String): BigDecimal =
        amount.setScale(maxOf(2, decimals(code)), RoundingMode.HALF_UP)

    /** Coins kept at one US dollar, so the dollar's exchange rate is theirs too. */
    val DOLLAR_COINS: Set<String> = setOf("USDT", "USDC", "BUSD")

    /** Money in use today that the rate provider quotes. An old code can still be typed. */
    val MONEY: List<String> = (
        "AED AFN ALL AMD AOA ARS AUD AWG AZN BAM BBD BDT BHD BIF BMD BND BOB BRL BSD BTN BWP BYN BZD CAD CDF CHF " +
            "CLP CNY COP CRC CUP CVE CZK DJF DKK DOP DZD EGP ERN ETB EUR FJD FKP GBP GEL GHS GIP GMD GNF GTQ GYD HKD " +
            "HNL HTG HUF IDR ILS INR IQD IRR ISK JMD JOD JPY KES KGS KHR KMF KRW KWD KYD KZT LAK LBP LKR LRD LSL LYD " +
            "MAD MDL MGA MKD MMK MNT MOP MRU MUR MVR MWK MXN MYR MZN NAD NGN NIO NOK NPR NZD OMR PAB PEN PGK PHP PKR " +
            "PLN PYG QAR RON RSD RUB RWF SAR SBD SCR SDG SEK SGD SHP SLE SOS SRD SSP STN SYP SZL THB TJS TMT TND TOP " +
            "TRY TTD TWD TZS UAH UGX USD UYU UZS VES VND VUV WST XAF XCD XCG XOF XPF YER ZAR ZMW ZWG"
        ).split(" ")

    /** Listed before the alphabet starts. */
    private val COMMON = listOf("AED", "USD", "EUR", "GBP", "SAR", "INR", "EGP", "TRY")

    /** Names a phone may not know (new codes on an old Android, and coins): English, Arabic. */
    private val OWN_NAMES: Map<String, Pair<String, String>> = mapOf(
        "SLE" to ("Sierra Leonean Leone" to "ليون سيراليوني"),
        "MRU" to ("Mauritanian Ouguiya" to "أوقية موريتانية"),
        "STN" to ("São Tomé & Príncipe Dobra" to "دوبرا ساو تومي وبرينسيبي"),
        "VES" to ("Venezuelan Bolívar" to "بوليفار فنزويلي"),
        "XCG" to ("Caribbean Guilder" to "غيلدر كاريبي"),
        "ZWG" to ("Zimbabwe Gold" to "ذهب زيمبابوي"),
        "USDT" to ("Tether" to "تيذر"),
        "USDC" to ("USD Coin" to "يو إس دي كوين"),
        "BTC" to ("Bitcoin" to "بيتكوين"),
        "ETH" to ("Ethereum" to "إيثيريوم"),
        "BNB" to ("BNB" to "بي إن بي"),
        "SOL" to ("Solana" to "سولانا"),
        "XRP" to ("XRP" to "إكس آر بي"),
        "ADA" to ("Cardano" to "كاردانو"),
        "DOGE" to ("Dogecoin" to "دوجكوين"),
        "MATIC" to ("Polygon" to "بوليجون"),
        "BUSD" to ("Binance USD" to "بينانس دولار"),
        "DOT" to ("Polkadot" to "بولكادوت"),
        "LTC" to ("Litecoin" to "لايتكوين"),
        "TRX" to ("Tron" to "ترون"),
    )

    /** What people type that is in no name: abbreviations and signs. */
    private val ALSO_CALLED: Map<String, String> = mapOf(
        "AED" to "dhs dh uae الامارات",
        "USD" to "$ usa",
        "EUR" to "€",
        "GBP" to "£ uk",
        "SAR" to "ksa sr السعودية",
        "INR" to "₹ rs",
        "PKR" to "rs",
    )

    private val ARABIC = Locale.forLanguageTag("ar")

    /** Whether [text] is a code exactly as it is stored. */
    fun isCode(text: String): Boolean = text.length in MIN_LENGTH..MAX_LENGTH && text.all { it in 'A'..'Z' }

    /** The code in [text] ("  usdt " is USDT), or null when it can't be one. */
    fun codeIn(text: String): String? = text.trim().uppercase(Locale.ROOT).takeIf(::isCode)

    /** "United Arab Emirates Dirham" / "درهم إماراتي", or null when nobody knows [code]. */
    fun name(code: String, locale: Locale): String? {
        OWN_NAMES[code]?.let { (english, arabic) -> return if (locale.language == "ar") arabic else english }
        val name = runCatching { Currency.getInstance(code).getDisplayName(locale) }.getOrNull()
        return name?.takeIf { it.isNotBlank() && !it.equals(code, ignoreCase = true) }
    }

    /** One currency to choose, and the [words] it is found by: its name and countries, in both languages. */
    data class Entry(val code: String, val name: String?, private val words: List<String>) {
        /** How well this answers one word: 0 its own code, 1 the start of it, 2 of a word, 3 inside one; null = not. */
        internal fun score(word: String): Int? {
            val typed = code.lowercase(Locale.ROOT)
            return when {
                typed == word -> 0
                typed.startsWith(word) -> 1
                words.any { it.startsWith(word) } -> 2
                word.length >= 3 && words.any { word in it } -> 3
                else -> null
            }
        }
    }

    /** Every currency with its name in the language of [locale]. A few hundred look-ups: not for the drawing thread. */
    fun catalogue(locale: Locale, also: List<String> = emptyList()): List<Entry> {
        val places = countries(locale)
        return (MONEY + CRYPTO + also.filter(::isCode)).distinct().map { code ->
            val text = listOfNotNull(name(code, locale), name(code, Locale.US), name(code, ARABIC), ALSO_CALLED[code]) + places[code].orEmpty()
            Entry(code, name(code, locale), text.flatMap(::wordsOf).distinct())
        }
    }

    enum class Group {
        YOURS, COMMON, ALL;

        /** The heading's key in a list that also holds the codes themselves: ALL is the Albanian lek. */
        val listKey: String get() = "group-$name"
    }

    /** What the list shows with nothing typed: the user's own first, the usual ones, then everything by code. */
    fun groups(catalogue: List<Entry>, mine: List<String>): List<Pair<Group, List<Entry>>> {
        val byCode = catalogue.associateBy { it.code }
        val yours = mine.distinct().mapNotNull(byCode::get)
        val common = COMMON.mapNotNull(byCode::get) - yours.toSet()
        val rest = catalogue - yours.toSet() - common.toSet()
        return listOf(Group.YOURS to yours, Group.COMMON to common, Group.ALL to rest).filter { it.second.isNotEmpty() }
    }

    /** What [query] finds, best first: every word must match; the user's own win a tie. */
    fun search(catalogue: List<Entry>, mine: List<String>, query: String): List<Entry> {
        val asked = wordsOf(query)
        if (asked.isEmpty()) return emptyList()
        return catalogue
            .mapNotNull { entry -> asked.map { entry.score(it) ?: return@mapNotNull null }.max().let { entry to it } }
            .sortedWith(compareBy({ it.second }, { it.first.code !in mine }))
            .map { it.first }
    }

    /**
     * The code typed into the search box when it is one the list doesn't have, offered as it is: an old
     * currency (BGN), or any code when nothing else was [found]. "Euro" and "rupee" are words, not codes.
     */
    fun unlisted(catalogue: List<Entry>, found: List<Entry>, query: String): String? {
        val code = codeIn(query) ?: return null
        if (catalogue.any { it.code == code }) return null
        return code.takeIf { found.isEmpty() || isOldMoney(it) }
    }

    private fun isOldMoney(code: String): Boolean = runCatching { Currency.getInstance(code) }.isSuccess

    /** Currency code to the names of the countries that pay with it, so "Thailand" finds THB. */
    private fun countries(locale: Locale): Map<String, List<String>> =
        Locale.getISOCountries().mapNotNull { country ->
            val place = Locale("", country)
            val code = runCatching { Currency.getInstance(place)?.currencyCode }.getOrNull() ?: return@mapNotNull null
            code to setOf(place.getDisplayCountry(locale), place.getDisplayCountry(Locale.US), place.getDisplayCountry(ARABIC))
        }.groupBy({ it.first }, { it.second }).mapValues { (_, names) -> names.flatten() }

    /** Lower case, without accents, Arabic vowel signs or hamzas, split at the spaces. */
    private fun wordsOf(text: String): List<String> =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(MARKS, "")
            .replace('ة', 'ه').replace('ى', 'ي').replace('ٱ', 'ا')
            .lowercase(Locale.ROOT)
            .split(BETWEEN_WORDS)
            .filter { it.isNotEmpty() }

    private val MARKS = Regex("[\\p{Mn}ـ]")
    private val BETWEEN_WORDS = Regex("[\\s,&()\\-]+")
}

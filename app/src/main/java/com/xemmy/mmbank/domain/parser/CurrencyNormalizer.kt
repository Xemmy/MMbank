package com.xemmy.mmbank.domain.parser

/** Maps currency symbols and localized abbreviations to ISO 4217 codes. */
object CurrencyNormalizer {

    private val SYMBOLS = mapOf(
        "$" to "USD",
        "US$" to "USD",
        "HK$" to "HKD",
        "NZ$" to "NZD",
        "NT$" to "TWD",
        "S$" to "SGD",
        "A$" to "AUD",
        "C$" to "CAD",
        "R$" to "BRL",
        "€" to "EUR",
        "£" to "GBP",
        "₹" to "INR",
        "₺" to "TRY",
        "¥" to "JPY",
        // Common Arabic currency abbreviations
        "ر.س" to "SAR",
        "ريال" to "SAR",
        "د.إ" to "AED",
        "درهم" to "AED",
        "ج.م" to "EGP",
        "جنيه" to "EGP",
        "د.ك" to "KWD",
        "د.ب" to "BHD",
        "ر.ق" to "QAR",
        "ر.ع" to "OMR",
        "د.ا" to "JOD",
        "ل.ل" to "LBP",
        // Names, with their country where the word alone means another one's money
        "ريال قطري" to "QAR",
        "ريال عماني" to "OMR",
        "ريال يمني" to "YER",
        "درهم مغربي" to "MAD",
        "جنيه إسترليني" to "GBP",
        "جنيه استرليني" to "GBP",
        "دينار كويتي" to "KWD",
        "دينار بحريني" to "BHD",
        "دينار أردني" to "JOD",
        "دينار اردني" to "JOD",
        "دينار عراقي" to "IQD",
        "دينار تونسي" to "TND",
        "دولار" to "USD",
        "يورو" to "EUR",
        "ليرة تركية" to "TRY",
        "روبية هندية" to "INR",
        "روبية باكستانية" to "PKR",
    )

    private val SPACES = Regex("\\s+")

    /** Returns an ISO-ish uppercase code, or null if the token is unrecognizable. */
    fun normalize(raw: String): String? {
        val token = raw.trim().replace(SPACES, " ")
        if (token.isEmpty()) return null
        SYMBOLS[token.uppercase()]?.let { return it }
        // Tolerate spacing variants of dotted Arabic abbreviations, e.g. "ر . س"
        SYMBOLS[token.replace(" ", "")]?.let { return it }
        // Tether and USD Coin are currencies of their own for Binance and card
        // apps, not a typo of USD.
        if (token.equals("USDT", ignoreCase = true) || token.equals("USDC", ignoreCase = true)) return token.uppercase()
        // "Dhs"/"Dh"/"Dhs." are common Latin spellings of the dirham.
        if (token.removeSuffix(".").uppercase() in setOf("DHS", "DH")) return "AED"
        if (token.length == 3 && token.all { it.isLetter() }) return token.uppercase()
        return null
    }
}

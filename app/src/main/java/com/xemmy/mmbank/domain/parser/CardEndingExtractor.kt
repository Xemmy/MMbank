package com.xemmy.mmbank.domain.parser

/**
 * Pulls a card/account **ending** (the last 3–4 digits) out of a notification
 * body, for the card-ending routing tier in [TransactionParser].
 *
 * Some issuers post a merchant-side spend notification that carries no verb
 * keyword and no stable signature — only the card it was charged to, e.g.
 * "AED34.85 with Tabby Cash Card ••7316". [GenericExtractors.extractAccountSuffix]
 * already scrapes such suffixes for signature-routed messages, but this tier
 * needs a focused, marker-anchored extractor so that a random 4-digit run
 * elsewhere in the text (a year, an amount) is never mistaken for a card.
 *
 * Recognized markers (case-insensitive), each immediately followed by 3–4
 * digits: bullet runs ("••7316", "•7316"), asterisks ("*7316"), and the words
 * "ending"/"ending in" ("ending 7316"). Expects [TextNormalizer] output, which
 * preserves the bullet/asterisk markers and message case.
 */
object CardEndingExtractor {

    private val CARD_ENDING = Regex(
        "(?:[•·]+|\\*+|(?<![A-Za-z])ending(?:\\s+in)?\\s+)\\s?(?<ending>\\d{3,4})(?![A-Za-z0-9_])",
        RegexOption.IGNORE_CASE,
    )

    /** The card ending ("7316"), or null when the text carries no card marker. */
    fun extract(text: String): String? =
        CARD_ENDING.find(text)?.groupOrNull("ending")?.takeIf { it.isNotBlank() }
}

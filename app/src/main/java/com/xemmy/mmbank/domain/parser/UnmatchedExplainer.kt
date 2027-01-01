package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.model.TransactionDirection

/**
 * Says *why* a message that looks financial produced no transaction (backlog
 * B.3 #13), so a miss reads as "XYZ isn't a currency I know yet" instead of a
 * bare "no match". Pure and best-effort: it re-runs the same cheap checks the
 * parser's guards use on the text, and never decides anything -- the parser's
 * verdict stands; this only describes it.
 *
 * Reasons, most specific first:
 *  - [Reason.NOT_A_PAYMENT]: declined / blocked / one-time-code wording, which
 *    built-in rules skip on purpose.
 *  - [Reason.ONLY_AN_OFFER]: every figure is an advert's ("5% back on every AED 100").
 *  - [Reason.NOT_PAID_YET]: a reminder of a payment, or a refund, that is still to come.
 *  - [Reason.NOT_YOUR_MONEY]: somebody else received it (the news about a transfer sent).
 *  - [Reason.UNKNOWN_CURRENCY]: a `XYZ 1,500.00` shape whose code isn't one
 *    the extractor knows.
 *  - [Reason.NO_AMOUNT]: no amount sits next to a currency.
 *  - [Reason.NO_RULE_MATCHES]: a clear amount, but no rule's wording fits --
 *    the case worth turning into a rule.
 */
object UnmatchedExplainer {

    enum class Reason { NOT_A_PAYMENT, ONLY_AN_OFFER, NOT_PAID_YET, NOT_YOUR_MONEY, UNKNOWN_CURRENCY, NO_AMOUNT, NO_RULE_MATCHES }

    data class Explanation(val reason: Reason, val headline: String)

    private val KNOWN_CURRENCY = Regex("^(?:${GenericExtractors.CUR})$", RegexOption.IGNORE_CASE)

    /** `XYZ 1,500.00` / `XYZ1500` -- an upper-case 3-letter token glued to a number. */
    private val CODE_THEN_NUMBER = Regex(
        "(?<![A-Za-z])([A-Z]{3})\\s?(${AmountPatterns.INTEGER}(?:\\.\\d{1,3})?)(?![\\d.]*[A-Za-z])",
    )

    /** Null when there is nothing to explain (blank text). */
    fun explain(title: String?, body: String): Explanation? {
        val text = TextNormalizer.normalize(listOfNotNull(title, body).filter { it.isNotBlank() }.joinToString(" "))
        if (text.isBlank()) return null

        if (ParseGuards.isNonTransaction(text)) {
            return Explanation(
                Reason.NOT_A_PAYMENT,
                "reads like a declined payment, block notice or one-time code, which built-in rules skip on purpose",
            )
        }

        val amount = GenericExtractors.extractAmount(text)
        if (amount == null) {
            val unknown = CODE_THEN_NUMBER.findAll(text).firstOrNull { !KNOWN_CURRENCY.matches(it.groupValues[1]) }
            if (unknown != null) {
                return Explanation(
                    Reason.UNKNOWN_CURRENCY,
                    "found \"${unknown.value.trim()}\" but ${unknown.groupValues[1]} is not a currency MMbank reads yet",
                )
            }
            return Explanation(Reason.NO_AMOUNT, "no amount next to a currency was found")
        }

        if (OfferGuard.isOnlyOffers(text)) {
            return Explanation(Reason.ONLY_AN_OFFER, "reads like an offer: its amounts are what you could spend or get, not a payment")
        }

        if (ParseGuards.isStillToCome(text, amount.start, amount.end)) {
            return Explanation(Reason.NOT_PAID_YET, "says the money is still to move, so there is nothing to record until it does")
        }

        if (ParseGuards.isSomeoneElsesMoney(text)) {
            return Explanation(
                Reason.NOT_YOUR_MONEY,
                "says somebody else received the money, so it is not income",
            )
        }

        val shown = (amount.currencyCode?.let { "$it " } ?: "") + amount.amount.toPlainString()
        val cue = when (GenericExtractors.detectDirectionOverride(text)) {
            TransactionDirection.DEBIT -> ", and it reads like money going out"
            TransactionDirection.CREDIT -> ", and it reads like money coming in"
            null -> ""
        }
        return Explanation(
            Reason.NO_RULE_MATCHES,
            "found $shown but no rule's wording matches this message$cue -- create a rule from it",
        )
    }
}

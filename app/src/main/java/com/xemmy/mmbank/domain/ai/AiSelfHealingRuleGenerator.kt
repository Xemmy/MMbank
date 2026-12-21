package com.xemmy.mmbank.domain.ai

import com.xemmy.mmbank.domain.model.ParsingRule
import com.xemmy.mmbank.domain.parser.AmountPatterns
import com.xemmy.mmbank.domain.parser.GenericExtractors
import com.xemmy.mmbank.domain.parser.ParseGuards
import com.xemmy.mmbank.domain.parser.TextNormalizer
import java.math.BigDecimal

/**
 * Turns a validated Gate-2 [AiParseResult] plus the raw message it came from
 * into a *pending* [ParsingRule] candidate: a regex built by substituting the
 * AI's own extracted amount/currency/merchant substrings back into the
 * message, so future messages of the same shape route without the AI.
 *
 * The pattern is built on the text the parser matches rules against
 * ([TextNormalizer.normalize], as in TransactionParser): line breaks and odd
 * spaces collapsed, direction marks dropped, Arabic digits folded. Built on
 * the raw SMS, a multi-line message gave a rule that never fired.
 *
 * The words around the fields stay exact, but the numbers in them (dates,
 * times, balances, card endings), codes mixing letters and digits
 * (references, masked cards), month names and AM/PM match any value, and a
 * 3-letter currency code matches any code: the next message of the same shape
 * prints a new date and balance, which a literal copy of the first message
 * never matched.
 *
 * The amount is taken from a whole number in the text (never part of a card
 * ending or a date), preferring one next to the currency, and never one
 * introduced by balance or limit words: a rule built on the balance would
 * read the balance as the amount on every later message.
 *
 * The candidate is validated in an isolated trial -- the generated regex
 * must re-match the very message it was built from and reproduce the same
 * amount/currency (and merchant, when it has a merchant group) -- before
 * it's returned; a message whose extracted values don't appear in the text
 * (so no safe substitution exists), or one with no clear debit/credit signal
 * (per the parser's shared [GenericExtractors.detectDirectionOverride]
 * vocabulary -- the AI's constrained JSON keyset carries no direction
 * field), yields null rather than a guessed/unsafe pattern. So does a
 * one-time code or a declined attempt ([ParseGuards.isNonTransaction]): with
 * the numbers free, a rule built on one would capture every later code.
 *
 * Never auto-applied: every candidate comes back with enabled = false, so it
 * only ever reaches live parsing after a human approves it in the Rules
 * screen (see AppContainer.onAiTransactionParsed).
 */
object AiSelfHealingRuleGenerator {
    /**
     * Name prefix stamped on every AI-generated candidate (full name is
     * "$PENDING_RULE_PREFIX.<epoch millis>"). The Rules screen filters on this
     * to separate the "Suggested rules" queue from ordinary custom rules,
     * rather than duplicating the literal string in two places.
     */
    const val PENDING_RULE_PREFIX = "ai.pending"

    private const val AMOUNT_GROUP_PATTERN = "(?<amount>${AmountPatterns.INTEGER}(?:\\.\\d+)?)"

    // Lazy: the text that follows the shop in the sample decides where the name ends, so a
    // later shop with a dot or a comma in its name ("NOON.COM") still matches.
    private const val MERCHANT_GROUP_PATTERN = "(?<merchant>.{1,60}?)"

    /** The currency when the message prints a 3-letter code: the same template in another currency. */
    private const val ANY_CODE_PATTERN = "(?<currency>(?<![A-Za-z])[A-Za-z]{3}(?![A-Za-z]))"

    /** A number in the text around the fields: a date part, a time, a balance, a card ending, a reference. */
    private val NUMBER = Regex("\\d+(?:[.,]\\d+)*")
    private const val ANY_NUMBER = "\\d+(?:[.,]\\d+)*"

    /**
     * A word mixing letters and digits: a reference ("FT26355ABC12"), a masked card ("XXXX1234"),
     * "21DEC26". Never the start or end of a number: "AED5,000.00" stays "AED" and a number, or a
     * new balance would not match.
     */
    private val CODE_WORD = Regex(
        "(?<![A-Za-z0-9])(?<!\\d[.,])(?=[A-Za-z0-9]*[A-Za-z])(?=[A-Za-z0-9]*\\d)[A-Za-z0-9]+(?![A-Za-z0-9])(?![.,]\\d)",
    )
    private const val ANY_CODE_WORD = "[A-Za-z0-9]*\\d[A-Za-z0-9]*"

    private const val MONTH_NAMES = "(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|" +
        "aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
    private val MONTH = Regex("(?<![A-Za-z])$MONTH_NAMES(?![A-Za-z])", RegexOption.IGNORE_CASE)
    private const val ANY_MONTH = "$MONTH_NAMES(?![A-Za-z])"

    private val MERIDIEM = Regex("(?<![A-Za-z])[ap]\\.?m\\.?(?![A-Za-z])", RegexOption.IGNORE_CASE)
    private const val ANY_MERIDIEM = "[ap]\\.?m\\.?"

    /** At most this many characters (": ", " ") between the currency and an amount "next to" it. */
    private const val NEXT_TO_CURRENCY = 2

    /** How far back from an amount balance words still introduce it ("Avl Balance is AED 5,000.00"). */
    private const val BALANCE_LOOKBACK = 30

    fun generate(rawMessage: String, result: AiParseResult, ruleNamePrefix: String = PENDING_RULE_PREFIX): ParsingRule? {
        if (!result.transactionIntent) return null
        val amount = result.amount ?: return null
        val currency = result.currency?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val text = TextNormalizer.normalize(rawMessage)
        if (ParseGuards.isNonTransaction(text)) return null
        val direction = GenericExtractors.detectDirectionOverride(text) ?: return null
        val merchant = result.merchant?.let(TextNormalizer::normalize)?.takeIf { it.isNotEmpty() }

        // A shop name that can't be reproduced (it overlaps the amount or currency, or the group
        // can't find it again) is left as plain text rather than losing the whole rule.
        val candidate = sequenceOf(merchant, null).distinct()
            .mapNotNull { buildPattern(text, amount, currency, it) }
            .firstOrNull { validate(it, text, amount, currency) }
            ?: return null

        return ParsingRule(
            name = "$ruleNamePrefix.${System.currentTimeMillis()}",
            pattern = candidate.pattern,
            direction = direction,
            enabled = false,
            sampleText = rawMessage,
        )
    }

    private class Span(val range: IntRange, val groupPattern: String)

    /** A generated pattern; [merchant] is set only when the pattern has a merchant group for it. */
    private class Candidate(val pattern: String, val merchant: String?)

    private fun buildPattern(text: String, amount: BigDecimal, currency: String, merchant: String?): Candidate? {
        val currencyAt = Regex("(?<![A-Za-z])${Regex.escape(currency)}(?![A-Za-z])", RegexOption.IGNORE_CASE)
            .findAll(text).map { it.range }.toList()
        if (currencyAt.isEmpty()) return null
        val amountRange = amountRange(text, amount, currencyAt) ?: return null
        val currencyRange = currencyAt.minBy { gapBetween(it, amountRange) }
        val currencyPattern = if (currency.length == 3 && currency.all { it in 'A'..'Z' || it in 'a'..'z' }) {
            ANY_CODE_PATTERN
        } else {
            "(?<currency>${Regex.escape(text.substring(currencyRange))})"
        }

        val spans = mutableListOf(Span(amountRange, AMOUNT_GROUP_PATTERN), Span(currencyRange, currencyPattern))
        val merchantRange = merchant?.let { m ->
            val at = text.indexOf(m, ignoreCase = true)
            if (at < 0) null else at until at + m.length
        }
        if (merchantRange != null) spans += Span(merchantRange, MERCHANT_GROUP_PATTERN)
        spans.sortBy { it.range.first }
        // Overlapping spans (e.g. the currency code sitting inside the
        // merchant name) can't be safely substituted independently.
        if (spans.zipWithNext().any { (a, b) -> a.range.last >= b.range.first }) return null

        val sb = StringBuilder()
        var cursor = 0
        for (span in spans) {
            sb.append(literalPattern(text.substring(cursor, span.range.first)))
            sb.append(span.groupPattern)
            cursor = span.range.last + 1
        }
        val tail = text.substring(cursor)
        sb.append(literalPattern(tail))
        // A lazy shop group that ends the message would otherwise match a single letter.
        if (tail.isEmpty() && spans.last().groupPattern == MERCHANT_GROUP_PATTERN) sb.append('$')
        return Candidate(sb.toString(), merchant.takeIf { merchantRange != null })
    }

    /**
     * Where the AI's amount sits in [text]: a whole number equal to it, not a card ending or a
     * reference, and not introduced by balance or limit words; one next to the currency first.
     * Null when there is none, e.g. when the AI read the balance as the amount.
     */
    private fun amountRange(text: String, amount: BigDecimal, currencyAt: List<IntRange>): IntRange? {
        val numbers = NUMBER.findAll(text).toList()
        val usable = numbers.indices.filter { i ->
            val number = numbers[i]
            val gapStart = if (i == 0) 0 else numbers[i - 1].range.last + 1
            number.value.replace(",", "").toBigDecimalOrNull()?.compareTo(amount) == 0 &&
                !ParseGuards.isIdentifierAmount(text, number.range) &&
                !ParseGuards.introducesBalance(text.substring(gapStart, number.range.first).takeLast(BALANCE_LOOKBACK))
        }.map { numbers[it].range }
        return usable.firstOrNull { range -> currencyAt.any { gapBetween(it, range) <= NEXT_TO_CURRENCY } }
            ?: usable.firstOrNull()
    }

    /** Characters between two non-overlapping ranges (0 when they touch or overlap). */
    private fun gapBetween(a: IntRange, b: IntRange): Int = when {
        a.last < b.first -> b.first - a.last - 1
        b.last < a.first -> a.first - b.last - 1
        else -> 0
    }

    /**
     * [literal] (message text between the fields) as regex: words exact, while numbers, codes,
     * month names and AM/PM match any value, so a new date, time, balance or reference still
     * matches. A code is listed first so the number inside it doesn't split it.
     */
    private fun literalPattern(literal: String): String {
        if (literal.isEmpty()) return ""
        val variable = (
            CODE_WORD.findAll(literal).map { it.range to ANY_CODE_WORD } +
                NUMBER.findAll(literal).map { it.range to ANY_NUMBER } +
                MONTH.findAll(literal).map { it.range to ANY_MONTH } +
                MERIDIEM.findAll(literal).map { it.range to ANY_MERIDIEM }
            ).sortedBy { it.first.first }.toList()
        val sb = StringBuilder()
        var cursor = 0
        for ((range, pattern) in variable) {
            if (range.first < cursor) continue
            sb.append(quote(literal.substring(cursor, range.first)))
            sb.append(pattern)
            cursor = range.last + 1
        }
        sb.append(quote(literal.substring(cursor)))
        return sb.toString()
    }

    private fun quote(text: String): String = if (text.isEmpty()) "" else Regex.escape(text)

    private fun validate(candidate: Candidate, text: String, amount: BigDecimal, currency: String): Boolean {
        val match = runCatching { Regex(candidate.pattern, RegexOption.IGNORE_CASE).find(text) }.getOrNull()
            ?: return false
        val matchedAmount = match.groups["amount"]?.value?.replace(",", "")?.toBigDecimalOrNull() ?: return false
        val matchedCurrency = match.groups["currency"]?.value ?: return false
        val merchantOk = candidate.merchant == null ||
            match.groups["merchant"]?.value?.trim().equals(candidate.merchant, ignoreCase = true)
        return matchedAmount.compareTo(amount) == 0 && matchedCurrency.equals(currency, ignoreCase = true) && merchantOk
    }
}

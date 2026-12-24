package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.ParsedTransaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.util.LogRedactor

/**
 * The parsing engine. Two phases:
 *
 * 1. **Signature routing** — rules that registered plain-text [CompiledRule.signatures]
 *    are checked by case-insensitive containment. A hit binds the message to that
 *    rule's direction/account immediately, with amount/merchant recovered by
 *    [GenericExtractors]. Collisions resolve by the existing rule-priority
 *    convention (higher number wins), then longest matched signature (more
 *    specific beats more generic), then registration order plus a warning.
 *    If no plausible amount can be extracted the signature rule does NOT
 *    consume the message — never fabricate a guessed or zero amount — and
 *    processing falls through to phase 2. A missing merchant is non-fatal.
 *
 * 2. **Regex matching** — the classic loop: rules are tried highest-priority
 *    first; the first rule whose pattern yields a valid positive amount wins.
 *
 * 3. **Card-ending routing** — a last resort for keyword-less, signature-less
 *    merchant notifications ("AED27.60 with Tabby Cash Card ••4543"): a card
 *    ending trusted by [CardEndingRegistry] binds the message to that card's
 *    direction, with amount/merchant recovered by [GenericExtractors] and the
 *    ending copied onto [ParsedTransaction.accountNumberSuffix] so the existing
 *    suffix→account lookup assigns the account. Runs *after* the regex loop so
 *    it never preempts a custom rule's account pinning, and — like signature
 *    routing — never fabricates an amount.
 */
class TransactionParser(
    rules: List<CompiledRule>,
    private val fallbackCurrency: String = DEFAULT_CURRENCY,
    /** Digits of the user's own card endings; a keyword-less message with one of them is captured (see [CardEndingRegistry]). */
    private val trustedCardEndings: Set<String> = emptySet(),
    /** Sink for non-fatal diagnostics (signature-collision ties). Redacted: rule names can echo message fragments. */
    private val onWarning: (String) -> Unit = { println("TransactionParser: ${LogRedactor.redactSensitiveData(it)}") },
) {

    private val orderedRules = rules.sortedByDescending { it.priority }

    /** Signature rules in registration order, for the final collision tiebreak. */
    private val signatureRules: List<IndexedValue<CompiledRule>> =
        rules.withIndex().filter { it.value.signatures.isNotEmpty() }

    fun parse(message: CapturedMessage): ParsedTransaction? {
        val parsed = BuiltInFill.fill(parseCore(message) ?: return null, message.sender, normalizedText(message))
        // The balance the bank printed alongside the transaction. Added after
        // the amount is settled and independent of every rule, so it can only
        // add information, never change what was parsed.
        val balance = BalanceExtractor.extract(normalizedText(message), parsed.currencyCode) ?: return parsed
        return parsed.copy(reportedBalance = balance.value, reportedBalanceKind = balance.kind)
    }

    private fun normalizedText(message: CapturedMessage): String = TextNormalizer.normalize(
        listOfNotNull(message.title, message.body)
            .filter { it.isNotBlank() }
            .joinToString(" ")
    )

    private fun parseCore(message: CapturedMessage): ParsedTransaction? {
        val text = normalizedText(message)
        if (text.isBlank()) return null

        routeBySignature(message, text)?.let { return it }

        // A built-in match whose direction word only names a card product
        // ("Credit Card", "Cr Limit", "Debit Card") is kept aside: the real
        // verb is usually read by a lower rule ("AED 75.00 spent on your
        // Credit Card. Avl Cr Limit: AED 9,925.00" must be a 75 debit, not a
        // 9,925 credit). It is used only when nothing else matches. A match that
        // skipped ahead to a balance or a limit ("AED 50.00 debited from A/C 1234.
        // Bal AED 900.00" is 50) is never used.
        var deferred: ParsedTransaction? = null
        // Set once a built-in match turned out to be an amount still to be paid.
        var dueReminder = false

        for (rule in orderedRules) {
            val pattern = rule.pattern ?: continue // signature-only rule
            if (rule.senderPattern != null) {
                val sender = message.sender ?: continue
                if (!rule.senderPattern.containsMatchIn(sender)) continue
            }
            val builtIn = rule.name.startsWith("builtin.")
            val match = (if (builtIn) firstRealMatch(pattern, text) else pattern.find(text)) ?: continue
            if (builtIn && ParseGuards.isNonTransaction(text)) continue

            val amountRaw = match.groupOrNull(RuleCompiler.AMOUNT_GROUP) ?: continue
            val amount = amountRaw.replace(",", "").toBigDecimalOrNull() ?: continue
            if (amount.signum() <= 0) continue

            val matchedCurrency = match.groupOrNull(RuleCompiler.CURRENCY_GROUP)
                ?.let(CurrencyNormalizer::normalize)
            val money = match.moneyRange()
            var moneyBack = false
            if (builtIn && money != null) {
                val keyword = match.rangeOrNull(KEYWORD_GROUP)
                // "AED 500.00 is due on 10 Dec", "Your card will be charged AED 99.00 on 28 Dec".
                if (ParseGuards.isDueReminder(text, money.first, money.last) ||
                    (keyword != null && ParseGuards.isNotYet(text, keyword.first))
                ) {
                    dueReminder = true
                    continue
                }
                if (rule.direction == TransactionDirection.DEBIT && !rule.keepDirection) {
                    moneyBack = ParseGuards.isMoneyBack(text, money.first, money.last)
                    if (!moneyBack && ParseGuards.isCancelled(text, money.first, money.last)) continue
                }
                if (rule.direction == TransactionDirection.CREDIT && keyword != null) {
                    val word = text.substring(keyword)
                    if (REFUND_WORD.containsMatchIn(word) && ParseGuards.isRefundOnItsWay(text, money.last)) continue
                    // "Available credit is AED 450.00": what is left on the card, not money in.
                    if (CREDIT_WORD.matches(word) && ParseGuards.isWhatIsLeft(text, keyword.first)) continue
                }
                // The no-currency fallback would read the reminder's due date as the amount.
                if (dueReminder && matchedCurrency == null) continue
            }
            // A built-in rule that found no currency must not guess one when the
            // "amount" is really a card ending, or the real currency is a code
            // the rules don't know ("XYZ 1,500.00" would otherwise save as the
            // default currency).
            if (builtIn && matchedCurrency == null) {
                val range = match.groups[RuleCompiler.AMOUNT_GROUP]?.range
                if (range != null &&
                    (ParseGuards.isIdentifierAmount(text, range) ||
                        ParseGuards.hasUnrecognisedCurrencyBefore(text, range) ||
                        ParseGuards.isTimeOfDay(text, range) ||
                        ParseGuards.isPartOfDate(text, range))
                ) {
                    continue
                }
            }
            val currency = matchedCurrency
                ?: rule.defaultCurrency
                ?: fallbackCurrency

            val merchant = match.groupOrNull(RuleCompiler.MERCHANT_GROUP)
                ?.trim()
                ?.let(MerchantTail::trim)
                ?.let { if (builtIn) withoutTitle(it, message.title) else it }
                ?.trimEnd('.', ',', '-', ':')
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: rule.fixedMerchant

            val accountNumberSuffix = match.groupOrNull(RuleCompiler.ACCOUNT_NUMBER_GROUP)
                ?.trim()
                ?.takeIf { it.isNotBlank() }

            // A keyword rule can match on the wrong side of a mixed message: the
            // Binance Pay "You have received a payment of 710 USDT" notification
            // trips the DEBIT rule because "payment of" is a debit keyword, even
            // though "received" makes it money IN. When an explicit incoming-money
            // word (received/incoming/deposited) is the earliest directional cue,
            // promote a DEBIT-ruled match to CREDIT. This is deliberately one-way:
            // the DEBIT side of the override ("paid") fires on unrelated clauses
            // like "...processed after next statement is paid" in cashback credits,
            // so we never demote a CREDIT rule here — only rescue a mislabeled credit.
            val direction =
                if (moneyBack || (builtIn && !rule.keepDirection && rule.direction == TransactionDirection.DEBIT &&
                        GenericExtractors.detectDirectionOverride(text) == TransactionDirection.CREDIT)
                ) {
                    TransactionDirection.CREDIT
                } else {
                    rule.direction
                }

            // News about a transfer the user sent ("Ali has received AED 500 in their account") is not income.
            if (builtIn && direction == TransactionDirection.CREDIT && ParseGuards.isSomeoneElsesMoney(text)) continue

            val result = ParsedTransaction(
                amount = amount,
                currencyCode = currency,
                direction = direction,
                merchant = merchant,
                matchedRuleName = rule.name,
                accountNumberSuffix = accountNumberSuffix,
                category = rule.category,
                assignAccountId = rule.assignAccountId,
                kindOverride = rule.assignKind,
            )
            // "Your credit limit has been increased to AED 20,000", "Your account was credited. Available
            // balance AED 900": the figure is what is there, never what moved.
            if (builtIn && (keywordNamesLimit(match, text) || amountIsBalance(match, text))) continue
            if (builtIn && keywordNamesCardProduct(match, text)) {
                // "Your Credit Card statement: total due AED 3,600.00" is not money in.
                val statement = direction == TransactionDirection.CREDIT && ParseGuards.isStatementNotice(text)
                if (deferred == null && !statement) deferred = result
                continue
            }
            return result
        }

        return deferred ?: if (dueReminder) null else routeByCardEnding(text)
    }

    /**
     * The first match whose figure is neither an advert's ("Get 5% back on every AED 100 spent") nor a
     * card ending or date that the amount's currency follows ("Card No 4321XXXX1234 AED 88.00").
     */
    private fun firstRealMatch(pattern: Regex, text: String): MatchResult? {
        var match = pattern.find(text)
        repeat(MAX_SKIPPED) {
            val money = match?.moneyRange() ?: return match
            val number = match?.rangeOrNull(RuleCompiler.AMOUNT_GROUP) ?: return match
            val next = when {
                number.last < money.last && GenericExtractors.currencyIsForTheNextNumber(text, number, money.last) -> number.last + 1
                number.first > money.first && GenericExtractors.currencyIsForTheNumberBefore(text, money.first, number.last) -> number.last + 1
                OfferGuard.isOffer(text, money.first, money.last) -> money.last + 1
                else -> return match
            }
            match = if (next < text.length) pattern.find(text, next) else null
        }
        return null
    }

    /** A notification's title stands before its text: "Careem Pay" + "Ahmed sent you AED 50.00" is from Ahmed. */
    private fun withoutTitle(merchant: String, title: String?): String {
        val heading = title?.let(TextNormalizer::normalize)?.trim().orEmpty()
        return if (heading.isEmpty()) merchant else merchant.removePrefix("$heading ").trim()
    }

    /** From the first to the last character of the amount and its currency. */
    private fun MatchResult.moneyRange(): IntRange? {
        val amount = rangeOrNull(RuleCompiler.AMOUNT_GROUP) ?: return null
        val currency = rangeOrNull(RuleCompiler.CURRENCY_GROUP) ?: return amount
        return minOf(amount.first, currency.first)..maxOf(amount.last, currency.last)
    }

    /** True when the match's direction word ([KEYWORD_GROUP]) is followed by "card". */
    private fun keywordNamesCardProduct(match: MatchResult, text: String): Boolean =
        wordAfterKeyword(match, text, CARD_AFTER)

    /** The same for "limit" or "lmt". */
    private fun keywordNamesLimit(match: MatchResult, text: String): Boolean = wordAfterKeyword(match, text, LIMIT_AFTER)

    private fun wordAfterKeyword(match: MatchResult, text: String, word: Regex): Boolean {
        val range = match.rangeOrNull(KEYWORD_GROUP) ?: return false
        return word.containsMatchIn(text.substring(range.last + 1))
    }

    /** True when balance or limit wording sits between the direction word and the amount after it. */
    private fun amountIsBalance(match: MatchResult, text: String): Boolean {
        val keyword = match.rangeOrNull(KEYWORD_GROUP) ?: return false
        val amount = match.rangeOrNull(RuleCompiler.AMOUNT_GROUP) ?: return false
        if (amount.first <= keyword.last) return false
        val gap = text.substring(keyword.last + 1, amount.first)
        return ParseGuards.introducesBalance(gap) && !FROM_BALANCE.containsMatchIn(gap)
    }

    /**
     * Phase 3. Returns null unless the text carries a card ending
     * [CardEndingRegistry] trusts *and* a plausible amount can be recovered —
     * an unknown ending or a missing amount leaves the message unparsed rather
     * than guessing.
     */
    private fun routeByCardEnding(text: String): ParsedTransaction? {
        // An OTP, a declined purchase or a statement names the card too, but no money moved.
        if (ParseGuards.isNonTransaction(text) || ParseGuards.isStatementNotice(text)) return null
        val ending = CardEndingExtractor.extract(text) ?: return null
        val route = CardEndingRegistry.lookup(ending, text, trustedCardEndings) ?: return null

        val extracted = GenericExtractors.amounts(text).firstOrNull {
            !OfferGuard.isOffer(text, it.start, it.end) && !ParseGuards.isBalanceAmount(text, it.start)
        } ?: return null
        if (ParseGuards.isDueReminder(text, extracted.start, extracted.end)) return null

        return ParsedTransaction(
            amount = extracted.amount,
            currencyCode = extracted.currencyCode ?: fallbackCurrency,
            direction = route.direction,
            merchant = GenericExtractors.extractMerchant(text),
            matchedRuleName = route.label,
            accountNumberSuffix = ending,
            category = route.category,
        )
    }

    private data class SignatureHit(
        val rule: CompiledRule,
        /** The longest of the rule's signatures found in the text. */
        val signature: String,
        val registrationIndex: Int,
    )

    /**
     * Phase 1. Returns null when no signature matches, or when the winning
     * rule cannot recover an amount (the message then falls through to the
     * regex phase — including the winner's own regex, if it has one).
     */
    private fun routeBySignature(message: CapturedMessage, text: String): ParsedTransaction? {
        val hits = signatureRules.mapNotNull { (index, rule) ->
            if (rule.senderPattern != null) {
                val sender = message.sender ?: return@mapNotNull null
                if (!rule.senderPattern.containsMatchIn(sender)) return@mapNotNull null
            }
            rule.signatures
                .filter { it.isNotBlank() && text.contains(it, ignoreCase = true) }
                .maxByOrNull { it.length }
                ?.let { SignatureHit(rule, it, index) }
        }
        if (hits.isEmpty()) return null

        val ordered = hits.sortedWith(
            compareByDescending<SignatureHit> { it.rule.priority }
                .thenByDescending { it.signature.length }
                .thenBy { it.registrationIndex }
        )
        val winner = ordered.first()
        val runnerUp = ordered.getOrNull(1)
        if (runnerUp != null &&
            runnerUp.rule.priority == winner.rule.priority &&
            runnerUp.signature.length == winner.signature.length
        ) {
            onWarning(
                "Signature collision: '${winner.rule.name}' and '${runnerUp.rule.name}' matched " +
                    "with equal priority and signature length; keeping first-registered '${winner.rule.name}'."
            )
        }

        // Same guard as the built-in regex rules; a user's own signature rule keeps full control.
        if (winner.rule.name.startsWith("builtin.") && ParseGuards.isNonTransaction(text)) return null

        // Every signature rule shares the same generic extractor, so if the
        // winner cannot recover an amount neither can the rest: bail once.
        val extracted = GenericExtractors.extractAmount(text) ?: return null

        val title = message.title?.let(TextNormalizer::normalize)?.takeIf { it.isNotBlank() }
        // A signature rule's direction is a single static default (e.g.
        // "Binance Mastercard" -> DEBIT); explicit wording in the message
        // overrides it so a "received"/"incoming"/"deposited" notification
        // still credits the account even under a spend-flavored signature.
        val direction = GenericExtractors.detectDirectionOverride(text) ?: winner.rule.direction
        return ParsedTransaction(
            amount = extracted.amount,
            currencyCode = extracted.currencyCode
                ?: winner.rule.defaultCurrency
                ?: fallbackCurrency,
            direction = direction,
            merchant = GenericExtractors.extractMerchant(text, title = title),
            matchedRuleName = winner.rule.name,
            accountNumberSuffix = GenericExtractors.extractAccountSuffix(text),
            category = winner.rule.category,
            assignAccountId = winner.rule.assignAccountId,
            kindOverride = winner.rule.assignKind,
        )
    }

    companion object {
        const val DEFAULT_CURRENCY = "USD"

        /** Named group the built-in keyword rules put their direction word in. */
        const val KEYWORD_GROUP = "kw"

        /** "Credit Card", "Debit Card", "Cr. Limit", "credit lmt": the word names a product, not a direction. */
        private val CARD_AFTER = Regex("^\\.?\\s*cards?\\b", RegexOption.IGNORE_CASE)
        private val LIMIT_AFTER = Regex("^\\.?\\s*(?:limit|lmt)\\b", RegexOption.IGNORE_CASE)

        /** "debited from your available balance AED 50.00" is what moved. */
        private val FROM_BALANCE = Regex("^\\s+from\\s+(?:your\\s+|the\\s+)?(?:\\w+\\s+){0,2}?balance\\b", RegexOption.IGNORE_CASE)
        private val REFUND_WORD = Regex("^(?:refund|revers)", RegexOption.IGNORE_CASE)
        private val CREDIT_WORD = Regex("credit|cr", RegexOption.IGNORE_CASE)

        /** How many adverts' figures one rule skips before it gives up on a message. */
        private const val MAX_SKIPPED = 6
    }
}

/** Range of a named group, or null when the pattern has no such group or it didn't take part. */
internal fun MatchResult.rangeOrNull(name: String): IntRange? = try {
    (groups as? MatchNamedGroupCollection)?.get(name)?.range
} catch (_: IllegalArgumentException) {
    null
}

/** Safe named-group access: returns null when the group doesn't exist in the pattern. */
fun MatchResult.groupOrNull(name: String): String? = try {
    (groups as? MatchNamedGroupCollection)?.get(name)?.value
} catch (_: IllegalArgumentException) {
    null
}

package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.model.ReportedBalanceKind
import java.math.BigDecimal

/**
 * Reads the balance a bank prints at the end of most messages -- "Your
 * available account balance is AED 46120.85", "Avl. card bal is 17296.72",
 * "Your available Tabby Card limit is AED 6676.12", "الرصيد المتوفر 106494.95".
 *
 * Until now that figure was thrown away (the amount rules were merely
 * positioned so they wouldn't mistake it for the amount). Kept, it is the
 * bank's own statement of what the account holds, which is what lets the app
 * notice when its books disagree (see
 * [com.xemmy.mmbank.domain.ledger.IntegrityChecker]).
 *
 * Independent of the amount rules on purpose: it runs on the normalized text
 * of a message that has already parsed, and can only add information.
 *
 * Wording decides the [ReportedBalanceKind]: anything about a "limit" or a
 * "card" balance is credit still available; everything else is a balance. The
 * checker, which knows the account's type, decides what that means for it.
 */
object BalanceExtractor {

    data class ReportedBalance(val value: BigDecimal, val kind: ReportedBalanceKind)

    private val CUR = GenericExtractors.CUR
    private const val NUM = GenericExtractors.NUM

    // "Available [Tabby Card|account|card] balance|limit|credit [is|:] [now] [AED] 1,234.56",
    // "Avl.Bal.AED 450.00", "Remaining limit is AED 450.00"
    private val ENGLISH_AVAILABLE = Regex(
        "(?<![A-Za-z])(?<kw>(?:(?:available|avail|avl|avbl|aval|current)(?:\\.\\s*|\\s+)(?:[A-Za-z]+\\s+){0,2}?(?:bal(?:ance)?|limit|lmt|credit)|" +
            "remaining\\s+(?:[A-Za-z]+\\s+){0,2}?(?:limit|credit)))" +
            "\\.?\\s*(?:is|are|:|=)?\\s*(?:now\\s+)?(?<neg>-\\s?)?(?:(?<cur>$CUR)(?![A-Za-z])\\s?)?(?<neg2>-\\s?)?(?<num>$NUM)(?!\\.?\\d)",
        RegexOption.IGNORE_CASE,
    )

    // "Balance is AED 100" / "Bal: AED 100" / "Bal AED 100" / "Balance: 100 AED" -- currency
    // required, so a bare number after the word "balance" in prose is never taken.
    private val ENGLISH_PLAIN = Regex(
        "(?<![A-Za-z])(?<kw>bal(?:ance)?)\\.?\\s*(?:is|:|=)?\\s*(?:now\\s+)?(?<neg>-\\s?)?" +
            "(?:(?<cur>$CUR)(?![A-Za-z])\\s?(?<neg2>-\\s?)?(?<num>$NUM)(?!\\.?\\d)|(?<num2>$NUM)(?!\\.?\\d)\\s?(?<cur2>$CUR)(?![A-Za-z]))",
        RegexOption.IGNORE_CASE,
    )

    // What stood in the account before, or what is owed, is not what the account holds now.
    private val NOT_WHAT_IS_THERE = Regex(
        "\\b(?:previous|prev|opening|old|last|outstanding|statement|due|owed|unpaid|unbilled|minimum|min|loan|finance|instal+ment|points?|" +
            "rewards?|cashback|transfer|full|pay|clear|settle)\\b\\.?(?:\\s+(?:the|your|a|card|account))?\\s*$",
        RegexOption.IGNORE_CASE,
    )

    // "الرصيد المتوفر 106494.95" / "رصيد حسابك الحالي AED44081.95" / "والرصيد المتاح هو AED 35994.95"
    private val ARABIC = Regex(
        "(?<kw>الرصيد\\s+المتوفر|الرصيد\\s+المتاح|رصيد\\s+حسابك\\s+الحالي|الرصيد\\s+الحالي)" +
            "\\s*(?:هو|:)?\\s*(?<neg>-\\s?)?(?:(?<cur>$CUR)(?![A-Za-z])\\s?)?(?<neg2>-\\s?)?(?<num>$NUM)(?!\\.?\\d)",
        RegexOption.IGNORE_CASE,
    )

    private val CREDIT_WORDS = Regex("\\b(?:limit|lmt|card|credit)\\b", RegexOption.IGNORE_CASE)
    private val BALANCE_WORD = Regex("(?:bal(?:ance)?|limit|lmt|credit)$", RegexOption.IGNORE_CASE)
    private val CURRENCY_NEXT = Regex("^\\s?(?<cur>$CUR)(?![A-Za-z])(?!\\s?\\d)", RegexOption.IGNORE_CASE)

    /**
     * The first balance statement in [text] ([TextNormalizer]-normalized), or
     * null; a previous or an outstanding balance is passed over. [transactionCurrency] guards against a balance in another
     * currency than the transaction: the stored figure carries no currency of
     * its own, so a mismatch is dropped rather than recorded wrongly.
     */
    fun extract(text: String, transactionCurrency: String): ReportedBalance? {
        val best = listOf(ENGLISH_AVAILABLE, ENGLISH_PLAIN, ARABIC)
            .mapNotNull { pattern -> pattern.findAll(text).firstOrNull { !isSomethingElse(it, text) } }
            .minByOrNull { it.range.first }
            ?: return null

        val currency = (
            best.groupOrNull("cur") ?: best.groupOrNull("cur2")
                ?: CURRENCY_NEXT.find(text.substring(best.range.last + 1))?.groupOrNull("cur")
            )?.let(CurrencyNormalizer::normalize)
        if (currency != null && !currency.equals(transactionCurrency, ignoreCase = true)) return null

        val magnitude = (best.groupOrNull("num") ?: best.groupOrNull("num2"))?.replace(",", "")?.toBigDecimalOrNull() ?: return null
        if (!GenericExtractors.hasItsDecimals(magnitude, transactionCurrency)) return null
        val negative = best.groupOrNull("neg") != null || best.groupOrNull("neg2") != null
        val value = if (negative && magnitude.signum() != 0) magnitude.negate() else magnitude
        val kind = if (CREDIT_WORDS.containsMatchIn(best.groupOrNull("kw").orEmpty())) {
            ReportedBalanceKind.AVAILABLE_CREDIT
        } else {
            ReportedBalanceKind.ACCOUNT_BALANCE
        }
        return ReportedBalance(value, kind)
    }

    /** "Previous balance AED 500.00", "Current outstanding balance is AED 4,000.00". */
    private fun isSomethingElse(match: MatchResult, text: String): Boolean {
        val words = match.rangeOrNull("kw") ?: return false
        val before = text.substring(0, words.first).takeLast(40) + BALANCE_WORD.replace(text.substring(words), "")
        return NOT_WHAT_IS_THERE.containsMatchIn(before)
    }
}

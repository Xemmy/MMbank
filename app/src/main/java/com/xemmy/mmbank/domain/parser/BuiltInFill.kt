package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.intelligence.BillDetector
import com.xemmy.mmbank.domain.model.ParsedTransaction
import com.xemmy.mmbank.domain.model.TransactionDirection

/**
 * Completes what a built-in rule read, from the same sentence as the amount. It only fills blanks
 * (an Arabic "your card ending 9034 at LuLu" taken as the shop counts as one), and never touches a
 * user's own rule:
 *  - the shop, when it doesn't follow the amount directly ("... on your card ending 4821 at TABBY
 *    was approved", "... debited from your account XXX0001 for payment to DU on 23/12/2026");
 *  - the card or account ending written in words or X's rather than after a star;
 *  - who paid, for money that came in ("You have received AED 75.00 from Sara Khan");
 *  - a biller's own receipt ("du: we have received your payment of AED 389.00") is money the user
 *    paid to that biller, not income.
 */
object BuiltInFill {

    const val BILLER_RECEIPT_RULE = "builtin.en.debit.biller.receipt"

    fun fill(parsed: ParsedTransaction, sender: String?, text: String): ParsedTransaction {
        if (!parsed.matchedRuleName.startsWith("builtin.")) return parsed
        val sentence = sentenceWithAmount(parsed, text) ?: return parsed
        var out = if (parsed.merchant?.let(OWN_CARD::containsMatchIn) == true) parsed.copy(merchant = null) else parsed
        if (out.accountNumberSuffix == null) {
            // Two different numbers ("from ... to ..."): which one is the user's is not known, unless only
            // one is called "your account", or a card is named with the account it draws from ("card
            // XXX1234 linked to acc. XXX0001").
            val ending = LINKED_ACCOUNT.find(sentence)?.groupValues?.get(1) ?: onlyOne(ENDING, sentence) ?: onlyOne(YOUR_ENDING, sentence)
            ending?.let { out = out.copy(accountNumberSuffix = it.replace("-", "")) }
        }
        val biller = sender?.let(BillDetector::providerKey)
        if (biller != null && RECEIPT.containsMatchIn(sentence) && !REFUND.containsMatchIn(text)) {
            return out.copy(
                direction = TransactionDirection.DEBIT,
                merchant = BILLER_NAMES[biller] ?: biller,
                matchedRuleName = BILLER_RECEIPT_RULE,
                // The biller names the user's contract, never the card or account that paid.
                accountNumberSuffix = null,
            )
        }
        val shop = when {
            out.direction == TransactionDirection.DEBIT -> SHOP
            REFUND.containsMatchIn(sentence) -> REFUNDED_BY
            else -> PAID_BY
        }
        if (out.merchant == null && shop != null) {
            shop.findAll(sentence).map { MerchantTail.trim(it.groupValues[1].trim()) }
                .firstOrNull { it.length >= 2 && !NOT_A_SHOP.containsMatchIn(it) }
                ?.let { out = out.copy(merchant = it) }
        }
        return out
    }

    /** The number [endings] finds in [sentence], when it finds just one. */
    private fun onlyOne(endings: Regex, sentence: String): String? =
        endings.findAll(sentence).map { match -> match.groupValues.drop(1).first { it.isNotEmpty() } }.distinct().toList().singleOrNull()

    private fun sentenceWithAmount(parsed: ParsedTransaction, text: String): String? =
        text.split(SENTENCE_END).firstOrNull { part -> GenericExtractors.amounts(part).any { it.amount.compareTo(parsed.amount) == 0 } }

    internal val SENTENCE_END = Regex(
        "(?<=[\\p{L}\\d)])[.!?؟](?=\\s|$)(?<!\\b(?:trx|txn|nos?|ref|avl|avbl|avail|amt|dhs|dh|rs|acc|acct|a/c|mr|mrs|ms|st)\\.)|\\n",
        RegexOption.IGNORE_CASE,
    )

    private const val NUMBER = "\\d{3,20}(?:-\\d{2,20})*"

    /** The end of a card or account number; an Arabic word may stand right against it ("1234من"). */
    private const val END = "(?![\\dA-Za-z_])"

    private val LINKED_ACCOUNT = Regex(
        "\\blinked\\s+(?:to|with)\\s+(?:your\\s+)?(?:account|a/c|acct?)\\.?\\s+(?:no\\.?\\s*|number\\s+)?[Xx*•]*($NUMBER)$END",
        RegexOption.IGNORE_CASE,
    )

    private val ENDING = Regex(
        "(?:\\bending(?:\\s+(?:in|with|no\\.?))?\\s+|\\b(?:account|a/c|acct?|card)\\.?\\s+(?:no\\.?\\s*|number\\s+)?)" +
            "(?:\\d{4,6}(?=[Xx*•]))?[Xx*•]*(?<=[Xx*•\\s])($NUMBER)$END(?![.,/:]\\d)|" +
            "(?:المنتهية|تنتهي)\\s+(?:بالرقم\\s+|برقم\\s+|بـ?\\s*)?[Xx*•]*(\\d{3,20})$END|" +
            "(?:بطاق|حساب)[\\u0621-\\u064A]*\\s+(?:رقم\\s+)?[Xx*•]*(\\d{3,20})$END(?![.,/:]\\d)",
        RegexOption.IGNORE_CASE,
    )

    private val YOUR_ENDING = Regex(
        "\\byour\\s+(?:\\w+\\s+){0,2}?(?:account|a/c|acct?|card)\\.?\\s+(?:no\\.?\\s*|number\\s+|ending\\s+(?:in\\s+|with\\s+)?)?[Xx*•]*($NUMBER)$END(?![.,/:]\\d)",
        RegexOption.IGNORE_CASE,
    )

    private val SHOP = Regex(
        "(?:\\b(?:at|(?:payment|paid|transfer|transferred|standing\\s+order|remittance)\\s+to)|(?<!\\p{L})لدى)\\s+(\\p{L}[^.,;:!?\\n*]{1,39}?)" +
            "(?=\\s+(?:was|is|has|had|with|using|via|from|ref|txn)\\b|\\s+on\\s|\\s+(?:في|بتاريخ)\\s|[.,;:!?\\n*]|\\s*$)",
        RegexOption.IGNORE_CASE,
    )

    /** "refunded to your card by Noon", "Refund of AED 45.00 from IKEA has been credited". */
    private val REFUNDED_BY = Regex(
        "\\b(?:by|from|at)\\s+(\\p{L}[^.,;:!?\\n*]{1,39}?)(?=\\s+(?:was|is|has|had|to|with|ref|txn|for)\\b|\\s+on\\s|[.,;:!?\\n*]|\\s*$)",
        RegexOption.IGNORE_CASE,
    )

    /** "You have received AED 75.00 from Sara Khan", "AED 1,200.00 received from ACME TRADING in your account". */
    private val PAID_BY = Regex(
        "\\bfrom\\s+(\\p{L}[^.,;:!?\\n*]{1,39}?)" +
            "(?=\\s+(?:was|is|has|had|with|via|using|through|ref|txn|dated|(?:to|in|into)\\s+(?:your|account|a/c|acct?))\\b|\\s+on\\s|[.,;:!?\\n*]|\\s*$)",
        RegexOption.IGNORE_CASE,
    )

    /** "to your account" (its last word already cut off) and Arabic "بطاقتك", taken for a shop. */
    private val OWN_CARD = Regex("^(?:ال)?(?:بطاق|حساب)|^your\\b", RegexOption.IGNORE_CASE)

    private val NOT_A_SHOP = Regex(
        "^(?:your|our|my|the|any|an?|all|least|most|once|this|that|time|card|account|a/c|acct?|another|other|www|https?)\\b",
        RegexOption.IGNORE_CASE,
    )

    private val RECEIPT = Regex(
        "\\breceived\\s+(?:your|the|a)\\s+(?:\\w+\\s+){0,2}?payment\\b|\\bpayment\\b.{0,80}\\breceived\\b|" +
            "\\bthank\\s+you\\s+for\\s+(?:your|the)\\s+payment\\b|\\bpayment\\b.{0,80}\\bsuccessful(?:ly)?\\b|" +
            "(?:استلام|استلمنا|وصلتنا).{0,30}دفع|دفع.{0,60}بنجاح",
        RegexOption.IGNORE_CASE,
    )
    private val REFUND = Regex("\\brefund|\\brevers|\\bnot\\s+(?:been\\s+)?received|استرداد|استرجاع", RegexOption.IGNORE_CASE)

    private val BILLER_NAMES = mapOf(
        "du" to "du", "etisalat" to "e&", "dewa" to "DEWA", "addc" to "ADDC", "aadc" to "AADC",
        "sewa" to "SEWA", "fewa" to "FEWA", "empower" to "Empower", "tabreed" to "Tabreed", "lootah" to "Lootah",
    )
}

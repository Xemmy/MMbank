package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.intelligence.BillDetector
import com.xemmy.mmbank.domain.model.ParsedTransaction
import com.xemmy.mmbank.domain.model.TransactionDirection

/**
 * Completes what a built-in rule read, from the same sentence as the amount. It only fills blanks,
 * and never touches a user's own rule:
 *  - the shop, when it doesn't follow the amount directly ("... on your card ending 4821 at TABBY
 *    was approved", "... debited from your account XXX0001 for payment to DU on 23/12/2026");
 *  - the card or account ending written in words or X's rather than after a star;
 *  - a biller's own receipt ("du: we have received your payment of AED 389.00") is money the user
 *    paid to that biller, not income.
 */
object BuiltInFill {

    const val BILLER_RECEIPT_RULE = "builtin.en.debit.biller.receipt"

    fun fill(parsed: ParsedTransaction, sender: String?, text: String): ParsedTransaction {
        if (!parsed.matchedRuleName.startsWith("builtin.")) return parsed
        val sentence = sentenceWithAmount(parsed, text) ?: return parsed
        var out = parsed
        if (out.accountNumberSuffix == null) {
            // Two different numbers ("from ... to ..."): which one is the user's is not known.
            ENDING.findAll(sentence).map { it.groupValues[1] }.distinct().toList().singleOrNull()
                ?.let { out = out.copy(accountNumberSuffix = it) }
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
        if (out.merchant == null && out.direction == TransactionDirection.DEBIT) {
            SHOP.findAll(sentence).map { MerchantTail.trim(it.groupValues[1].trim()) }
                .firstOrNull { it.length >= 2 && !NOT_A_SHOP.containsMatchIn(it) }
                ?.let { out = out.copy(merchant = it) }
        }
        return out
    }

    private fun sentenceWithAmount(parsed: ParsedTransaction, text: String): String? =
        text.split(SENTENCE_END).firstOrNull { GenericExtractors.extractAmount(it)?.amount?.compareTo(parsed.amount) == 0 }

    private val SENTENCE_END = Regex("(?<=[\\p{L}\\d)])[.!?؟](?=\\s|$)(?<!\\b(?:Trx|Txn|No|Ref|Avl|Amt)\\.)|\\n")

    private val ENDING = Regex(
        "(?:\\bending(?:\\s+(?:in|with|no\\.?))?\\s+|\\b(?:account|a/c|acct|card)\\s+(?:no\\.?\\s*|number\\s+)?)[Xx*•]*(?<=[Xx*•\\s])(\\d{3,20})\\b",
        RegexOption.IGNORE_CASE,
    )

    private val SHOP = Regex(
        "\\b(?:at|payment\\s+to|paid\\s+to)\\s+(\\p{L}[^.,;:!?\\n*]{1,39}?)" +
            "(?=\\s+(?:was|is|has|had|with|using|via|from|ref|txn)\\b|\\s+on\\s|[.,;:!?\\n*]|\\s*$)",
        RegexOption.IGNORE_CASE,
    )

    private val NOT_A_SHOP = Regex("^(?:your|our|the|any|an?|all|least|most|once|this|that|time|card|account|www|https?)\\b", RegexOption.IGNORE_CASE)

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

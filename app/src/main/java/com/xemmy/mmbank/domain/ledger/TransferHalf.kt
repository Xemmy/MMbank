package com.xemmy.mmbank.domain.ledger

import com.xemmy.mmbank.domain.parser.BuiltInFill
import com.xemmy.mmbank.domain.parser.GenericExtractors
import com.xemmy.mmbank.domain.parser.MessageCurrencies
import com.xemmy.mmbank.domain.parser.TextNormalizer
import com.xemmy.mmbank.util.Remembered

/**
 * A bank can report one transfer twice (0.203.4): first that it took the ORDER ("You have sent AED
 * 500 to Sara", "تم بنجاح تسجيل طلبك للتحويل"), then the DEDUCTION ("AED 500 has been debited from
 * your account", "Dr. مبلغ: AED 500"). Capture dedup lets a payment take one text per delivery
 * channel and half, so the two are one payment.
 */
enum class Half { ORDER, DEDUCTION }

object TransferHalf {

    /**
     * Which half of a transfer [text] is, or null when it is neither, both, or about something
     * else. Read from the text only: a payment may have taken its name from the other half or been
     * renamed. The caller asks about money going out.
     */
    fun of(text: String?): Half? = if (text.isNullOrBlank()) null else answers.of(text).half

    /**
     * Whether [text] speaks of a transfer in the sentences that hold its amount, and of nothing else
     * that moved the money (a card, cash, a bill, a refund or the transfer's own fee).
     */
    fun saysTransfer(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val said = TextNormalizer.normalize(upToLastAmount(text))
        return TRANSFER_WORD.containsMatchIn(said) && !OTHER_PAYMENT.containsMatchIn(said) && !TRANSFER_CHARGE.containsMatchIn(said)
    }

    private class Answer(val half: Half?)

    /** The duplicate search asks about the same messages over and over. */
    private val answers = Remembered { Answer(read(it)) }

    private fun read(text: String): Half? {
        val said = TextNormalizer.normalize(upToLastAmount(text))
        if (OTHER_PAYMENT.containsMatchIn(said)) return null
        val order = ORDER.any { it.containsMatchIn(said) }
        val deduction = DEDUCTION.any { it.containsMatchIn(said) }
        // Both is a message that is complete by itself.
        if (order == deduction) return null
        if (order) return Half.ORDER
        return Half.DEDUCTION.takeUnless { givesAnotherReason(said) }
    }

    /**
     * [text] up to the end of the last sentence that holds an amount. What follows is help and
     * advice ("For queries call ...", "never share your card PIN"), which says nothing about the
     * payment.
     */
    private fun upToLastAmount(text: String): String {
        var start = 0
        var end = text.length
        var found = false
        fun look(from: Int, until: Int, upTo: Int) {
            val sentence = TextNormalizer.normalize(text.substring(from, until))
            if (GenericExtractors.amounts(sentence).any()) {
                end = upTo
                found = true
            }
        }
        for (cut in BuiltInFill.SENTENCE_END.findAll(text)) {
            look(start, cut.range.first, cut.range.last + 1)
            start = cut.range.last + 1
        }
        look(start, text.length, text.length)
        return if (found) text.substring(0, end) else text
    }

    /** A deduction that says what it paid for, or names a shop, is no transfer. */
    private fun givesAnotherReason(said: String): Boolean =
        OTHER_REASON.containsMatchIn(said) || (SHOP.containsMatchIn(said) && !TRANSFER_WORD.containsMatchIn(said))

    private val CURRENCY = MessageCurrencies.ANY

    private fun pattern(source: String) = Regex(source, RegexOption.IGNORE_CASE)

    private val ORDER: List<Regex> = listOf(
        pattern(
            "(?<![A-Za-z])you(?:\\s+have|['’]ve)?\\s+(?:just\\s+)?(?:successfully\\s+)?(?:sent|transferred|remitted)(?![A-Za-z])" +
                "(?!\\s+(?:you|a\\s+request)(?![A-Za-z]))",
        ),
        pattern("(?<![A-Za-z])(?:sent|transferred|remitted)\\s+to\\s+(?!(?:you|your)(?![A-Za-z]))"),
        pattern("(?<![A-Za-z])transferred\\s+from\\s+(?:your\\s+)?(?:account|a/c|acct)"),
        pattern("(?<![A-Za-z])(?:transfer|remittance)\\s+(?:request|order|instruction)s?(?![A-Za-z])"),
        pattern(
            "(?<![A-Za-z])(?:transfer|remittance)\\s+of(?![A-Za-z]).{0,80}?" +
                "(?<![A-Za-z])(?:initiated|successful|completed|processed|submitted|accepted|registered)(?![A-Za-z])",
        ),
        pattern("طلب(?:ك|كم)?\\s+(?:ال|لل)?تحويل"),
        pattern("(?:حوالة|تحويل)\\s+صادر"),
        pattern("تم\u0651?ت?\\s+(?:بنجاح\\s+)?(?:تحويل|حوالة)(?!\\s+راتب).{0,60}?من\\s+حساب"),
        pattern("تم\u0651?ت?\\s+(?:بنجاح\\s+)?[إا]رسال\\s+(?:مبلغ|$CURRENCY)"),
    )

    private val DEDUCTION: List<Regex> = listOf(
        pattern("(?<![A-Za-z])(?:debited|deducted)(?![A-Za-z])"),
        // "Dr." only right before an amount: "Dr Sara" is a doctor.
        pattern("(?<![A-Za-z])Dr\\.?\\s*(?:مبلغ|amount(?![A-Za-z])|(?:$CURRENCY)(?![A-Za-z])|[0-9])"),
        pattern("خصم|مدين"),
    )

    /** Money that left another way. Not the bare word "cash": a bank says "cash transfer" (التحويل النقدي). */
    private val OTHER_PAYMENT = pattern(
        "(?<![A-Za-z])(?:atm|withdrawn|withdrawal|cash\\s+(?:withdrawal|advance|deposit)|purchases?|spent|pos|cheques?|cards?|bills?" +
            "|refund(?:ed|s)?|revers(?:al|ed|es?))(?![A-Za-z])|سحب|شراء|صراف|بطاق|شيك|فاتور|استرداد|استرجاع",
    )

    /** "for X" and "towards X" unless X is a transfer (or the amount itself), and what a bank takes for itself. */
    private val OTHER_REASON = pattern(
        "(?<![A-Za-z])(?:for|towards)\\s+" +
            "(?!(?:(?:the|an?|your|outward|outgoing|local|international|instant|fund|funds|money)\\s+){0,3}" +
            "(?:transfer|remittance|ipp|aani|swift)(?![A-Za-z]))" +
            "(?!(?:$CURRENCY)(?![A-Za-z]))(?![0-9])[A-Za-z\\u0621-\\u064A]" +
            "|(?<![A-Za-z])(?:fees?|charges?|loan|emi|instal?lments?|subscription|renewal|salik)(?![A-Za-z])" +
            "|رسوم|قسط|قرض|اشتراك|تجديد|سالك",
    )

    private val SHOP = pattern(
        "(?<![A-Za-z])(?:at|to)\\s+(?!(?:your|you|the|account|acct|acc|a/c)(?![A-Za-z]))[A-Za-z\\u0621-\\u064A]" +
            "|(?:لدى|لصالح)\\s",
    )

    private val TRANSFER_WORD = pattern(
        "(?<![A-Za-z])(?:transfer(?:red|s)?|remittance|ipp|aani|swift|iban)(?![A-Za-z])|تحويل|حوالة",
    )

    /** "Transfer fee AED 5": the bank's charge for a transfer, not the transfer. */
    private val TRANSFER_CHARGE = pattern(
        "(?<![A-Za-z])(?:transfer|remittance|swift)\\s+(?:fees?|charges?)(?![A-Za-z])" +
            "|(?<![A-Za-z])(?:fees?|charges?)\\s+(?:for|of|on)\\s+(?:(?:your|the|an?)\\s+)?(?:[A-Za-z]+\\s+)?(?:transfer|remittance)(?![A-Za-z])" +
            "|رسوم\\s+(?:ال)?(?:تحويل|حوالة)",
    )
}

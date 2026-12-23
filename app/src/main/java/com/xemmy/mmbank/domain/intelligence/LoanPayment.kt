package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.paylater.PayLaterProviders
import com.xemmy.mmbank.util.Digits

/**
 * Recognises a bank's "your loan / financing instalment was paid" message (0.145.0), whatever the
 * bank or wording, and reads the facility reference it names. Pure.
 *
 * It needs BOTH a loan word (loan, financing facility, mortgage, EMI...) and a payment word
 * (payment, instalment, debited...), so a promo ("apply for a loan") or a plain mention of
 * "finance" is not one. Pay Later (Tabby...) instalments and credit-card statement payments are
 * never loans: they have their own paths.
 */
object LoanPayment {

    /** The category a recognised loan payment is filed under, and the name shown when the SMS names no merchant. */
    const val MERCHANT = "Loan payment"

    private val LOAN_WORDS = Regex(
        "financing\\s+facility|finance\\s+facility|\\bloans?\\b|personal\\s+financ|auto\\s+financ|car\\s+financ|" +
            "home\\s+financ|\\bmortgage\\b|\\bEMI\\b|القرض|قرض|التمويل|تمويل",
        RegexOption.IGNORE_CASE,
    )

    private val PAYMENT_WORDS = Regex(
        "\\bpayment\\b|\\brepayment\\b|\\binstal+ment\\b|\\bemi\\b|\\bdebited\\b|\\bdeducted\\b|\\bpaid\\b|" +
            "دفعة|سداد|قسط|خصم|تم\\s+دفع",
        RegexOption.IGNORE_CASE,
    )

    /** Offers and reminders: not a payment that happened. */
    private val NOT_A_PAYMENT = Regex(
        "\\bapply\\b|\\bpre-?approved\\b|\\beligible\\b|\\boffer\\b|\\bapproved\\b|\\bis\\s+due\\b|\\bdue\\s+on\\b|\\boverdue\\b|" +
            "\\breminder\\b|\\bwill\\s+be\\s+(?:debited|deducted)\\b|\\bplease\\s+(?:ensure|maintain)\\b",
        RegexOption.IGNORE_CASE,
    )

    private val CARD_STATEMENT = Regex("credit\\s+card|بطاقة\\s+الائتمان|card\\s+(?:outstanding|statement)", RegexOption.IGNORE_CASE)

    /** "ref. No. 550R217253040167", "facility ref 12345678", "contract no: ..." -- a code of 6-24 letters/digits/dashes. */
    private val REF = Regex(
        "(?:\\bref(?:erence)?\\.?|\\bfacility|\\bcontract|\\bloan\\s+(?:account|a/c))\\s*(?:no\\.?|number|#|id)?\\s*[:#]?\\s*" +
            "([A-Z0-9][A-Z0-9-]{5,23})",
        RegexOption.IGNORE_CASE,
    )

    fun isLoanPayment(merchant: String?, rawMessage: String?, sender: String? = null): Boolean {
        val text = listOfNotNull(merchant, rawMessage).joinToString(" ").trim()
        if (text.isEmpty()) return false
        if (merchant == MERCHANT) return true
        if (!LOAN_WORDS.containsMatchIn(text) || !PAYMENT_WORDS.containsMatchIn(text)) return false
        if (NOT_A_PAYMENT.containsMatchIn(text) || CARD_STATEMENT.containsMatchIn(text)) return false
        if (PayLaterProviders.providerOf(merchant, rawMessage, sender) != null) return false
        return true
    }

    /** Whether a merchant or subscription name itself says loan ("Loan payment", "Car loan"). */
    fun namesALoan(name: String?): Boolean = name != null && LOAN_WORDS.containsMatchIn(name)

    /** The loan / facility reference in [rawMessage] (letters upper-cased, Arabic digits folded), or null. */
    fun refOf(rawMessage: String?): String? {
        val text = Digits.fold(rawMessage.orEmpty())
        return REF.findAll(text)
            .map { normalize(it.groupValues[1]) }
            .firstOrNull { ref -> ref.count { it in '0'..'9' } >= 4 }
    }

    /** Letters and digits only, upper-case: how references are compared. */
    fun normalize(ref: String?): String = Digits.fold(ref.orEmpty()).filter { it.isLetterOrDigit() }.uppercase()
}

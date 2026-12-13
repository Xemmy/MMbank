package com.xemmy.mmbank.domain.parser

/**
 * Pure checks that stop the built-in regex rules from recording things that
 * are not payments, or from reading a non-money number as the amount. Applied
 * only to built-in rules, so a user's own rule keeps full control.
 */
object ParseGuards {

    /**
     * Messages that mention a card/amount but are not a completed transaction:
     * blocked cards, declined or failed attempts, and one-time codes. The Arabic "failed" / "was not
     * completed" words skip the footers of a real purchase ("إذا لم تتم العملية من قبلك اتصل بنا",
     * "لم يتم خصم أي رسوم").
     */
    private val NON_TRANSACTION = Regex(
        "\\b(?:declined?|unsuccessful|failed|rejected|insufficient\\s+(?:funds|balance)|" +
            "(?:has\\s+been|is|was)\\s+blocked|card\\s+blocked|otp|one[- ]time\\s+(?:password|pin|code)|" +
            "verification\\s+code|do\\s+not\\s+share)\\b|مرفوض|" +
            "تم\\s+رفض|رفضت|عدم\\s+كفاية|رصيد(?:ك|كم)?\\s+غير\\s+كاف|" +
            "(?<!إذا )(?<!اذا )(?<!إن )(?<!ان )(?<!ما )(?<!حال )(?<!حالة )" +
            "(?:فشلت?|(?<![\\u0621-\\u064A])لم\\s+(?:تتم|يتم|تنجح)(?!.{0,30}(?:من\\s+(?:قبل|طرف)|بواسط|رسوم)))|" +
            "رمز\\s+التحقق|كلمة\\s+(?:المرور|السر)\\s+لمرة",
        RegexOption.IGNORE_CASE,
    )

    /**
     * A number introduced as a card/account ending ("card ending 1234", "a/c no 5678", "*1234")
     * or as a reference ("order #78402", "Ref 5521", "invoice no. 88", "booking ID 1234").
     */
    private val IDENTIFIER_BEFORE = Regex(
        "(?:ending(?:\\s+(?:in|with))?|ends\\s+(?:in|with)|card(?:\\s+(?:no\\.?|number))?|" +
            "a/c(?:\\s+no\\.?)?|account(?:\\s+(?:no\\.?|number))?|" +
            "\\b(?:order|ref(?:erence)?|invoice|booking|ticket|tracking)(?:\\s*(?:no\\.?|number|id|#))?|[*•xX#])\\s?:?\\s*$",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Right after the amount: "is due on 10-DEC", "for your card ending 1234 is due", "will be debited".
     * Tied to the amount on purpose: a receipt often ends with "your next payment is due on ...".
     */
    private val DUE_AFTER = Regex(
        "^\\s*(?:" +
            "(?:(?:for|towards?|on|to)\\s(?:(?!\\b(?:and|that|which|next|remaining|balance|was|were|has|have|been)\\b)[^.,;!?]){1,50}?\\s)?" +
            "(?:is|are|falls|will\\s+be)\\s+(?:now\\s+)?(?:over)?due\\b|" +
            "due\\s+(?:on|by|date|today|tomorrow)\\b|" +
            "will\\s+be\\s+(?:debited|deducted|charged)\\b|" +
            "(?:مستحقة?|[تي]ستحق)(?![\\u0621-\\u064A]))",
        RegexOption.IGNORE_CASE,
    )

    /** Right before the amount: "You paid AED 500.00 due on 10 Dec" already happened. */
    private val PAID_BEFORE = Regex(
        "(?:(?<!be )(?<!not )\\b(?:paid|spent|withdrawn|debited|charged)\\b|" +
            "(?<![\\u0621-\\u064A])تم\\s+(?:خصم|دفع|سحب))[^.,;!?]{0,30}$",
        RegexOption.IGNORE_CASE,
    )

    /** Right after the number: ":30" or " pm" -- a clock time ("Dr. Ali at 4:30 PM"), not money. */
    private val TIME_AFTER = Regex("^(?::\\d{2}|\\s?(?:am|pm)\\b)", RegexOption.IGNORE_CASE)

    /** "statement: total due AED 3,600.00", "AED 3,600.00 is due on ...". */
    private val STATEMENT_NOTICE = Regex(
        "\\bstatement\\b|\\b(?:total|amount|minimum|min\\.?)\\s+(?:(?:amount|payment)\\s+)?due\\b|" +
            "\\d(?:\\s?[A-Za-z]{3})?\\s+(?:is|are)\\s+(?:now\\s+)?(?:over)?due\\b|كشف\\s+حساب|المبلغ\\s+المستحق",
        RegexOption.IGNORE_CASE,
    )

    /** An uppercase 3-letter token right before the amount: an unrecognised currency code ("THB 1,500.00"). */
    private val CODE_BEFORE = Regex("(?<![A-Za-z])[A-Z]{3}\\s?$")

    /** Between the direction word and the number: the number is what is left, not what moved. */
    private val BALANCE_WORDS = Regex(
        "(?<![A-Za-z])(?:bal(?:ance)?|avl|avail(?:able)?|remaining|limit|lmt)(?![A-Za-z])|رصيد|المتاح|المتوفر|المتبقي",
        RegexOption.IGNORE_CASE,
    )

    fun isNonTransaction(text: String): Boolean = NON_TRANSACTION.containsMatchIn(text)

    /** True for a card statement or amount-due notice. Only for text no payment wording was found in. */
    fun isStatementNotice(text: String): Boolean = STATEMENT_NOTICE.containsMatchIn(text)

    /** True when the amount at [amountRange] is really a card/account number. */
    fun isIdentifierAmount(text: String, amountRange: IntRange): Boolean =
        IDENTIFIER_BEFORE.containsMatchIn(text.substring(0, amountRange.first).takeLast(24))

    /**
     * True when the amount starting at [amountStart] is still to be paid, not paid. [amountEnd] is the
     * last character of the amount and its currency.
     */
    fun isDueReminder(text: String, amountStart: Int, amountEnd: Int): Boolean =
        DUE_AFTER.containsMatchIn(text.substring(amountEnd + 1)) &&
            !PAID_BEFORE.containsMatchIn(text.substring(0, amountStart))

    /** True when the number at [amountRange] is the hour of a clock time ("4:30", "9 am"). */
    fun isTimeOfDay(text: String, amountRange: IntRange): Boolean =
        TIME_AFTER.containsMatchIn(text.substring(amountRange.last + 1))

    /** True when an uppercase currency-like code sits directly before the amount. */
    fun hasUnrecognisedCurrencyBefore(text: String, amountRange: IntRange): Boolean =
        CODE_BEFORE.containsMatchIn(text.substring(0, amountRange.first).takeLast(6))

    /** True when [gap], the text between the direction word and the amount, introduces a balance or limit. */
    fun introducesBalance(gap: String): Boolean = BALANCE_WORDS.containsMatchIn(gap)
}

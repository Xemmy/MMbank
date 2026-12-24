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
     * "لم يتم خصم أي رسوم"); a safety footer that only names a code is handled by [SECURITY_ADVICE].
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

    /** What a safety footer tells people to keep to themselves. */
    private const val CREDENTIAL_EN =
        "\\b(?:otp|one[- ]time\\s+(?:password|passcode|pin|code)|pin|cvv2?|cvc|password|passcode|" +
            "(?:verification|security|secret)\\s+code|card\\s+(?:details|number|info(?:rmation)?)|" +
            "(?:account|banking|personal|login)\\s+(?:details|info(?:rmation)?)|credentials)\\b"
    private const val CREDENTIAL_AR =
        "رمز\\s+التحقق|رمزك|الرمز\\s+السري|الرقم\\s+السري|رقمك\\s+السري|كلمة\\s+(?:المرور|السر)|" +
            "بيانات\\s+(?:البطاقة|بطاقتك|الحساب|حسابك)|\\b(?:OTP|PIN|CVV)\\b"

    /**
     * How a safety footer opens: "never / do not share", "will never ask", "beware", "keep your".
     * "Do not share it / this / the OTP" (and Arabic "هذا / هذه / ذلك") points at a code in the
     * message itself, so it is not a footer.
     */
    private const val ADVICE_START_EN =
        "\\b(?:never|do\\s+not|don['’]?t)\\s+(?:ever\\s+)?" +
            "(?:share|disclose|reveal|give|tell|send|forward|provide|reply|respond|click|enter)\\b" +
            "(?!\\s+(?:it|this|that|these|those|the)\\b)" +
            "|\\b(?:will|would|does|do|shall)\\s+(?:never|not)\\s+(?:ever\\s+)?(?:ask|call|request|contact)\\b" +
            "|\\b(?:won['’]?t|doesn['’]?t|never)\\s+(?:ever\\s+)?(?:asks?|calls?|requests?|contacts?)\\b" +
            "|\\bbeware\\b|\\bkeep\\s+(?:your|ur)\\b"
    private const val ADVICE_START_AR =
        "(?<![\\u0621-\\u064A])(?:لا\\s+(?:تشارك|تفصح|تعط|تعطي|تقم\\s+ب(?:مشاركة|إعطاء|الإفصاح))|" +
            "(?:يرجى|يُرجى|نرجو|الرجاء)\\s+عدم\\s+(?:مشاركة|الإفصاح|إعطاء)|لن\\s+(?:يطلب|نطلب|يتصل|نتصل)|احذر|إحذر)" +
            "(?!\\s+(?:هذا|هذه|ذلك))"

    /**
     * A bank's safety footer on a real payment: "Never share your OTP, PIN or CVV with anyone", "ADCB
     * will never ask for your OTP", "Beware of calls asking for your PIN", "لا تشارك رمز التحقق مع أي
     * شخص". It names a code but holds no digit, and runs to the end of its sentence (or to the last
     * comma before a number: "..., call 800 2232").
     */
    private val SECURITY_ADVICE = Regex(
        "(?:$ADVICE_START_EN)[^.!?\\d]*?(?:$CREDENTIAL_EN)[^.!?\\d]*(?=[.!?,;:]|$)" +
            "|(?:$ADVICE_START_AR)[^.!?؟\\d]*?(?:$CREDENTIAL_AR)[^.!?؟\\d]*(?=[.!?؟,;:،؛]|$)",
        RegexOption.IGNORE_CASE,
    )

    /** With the footer gone: a code is still being handed over ("482913 is your code", "use 482913"). */
    private val CODE_SIGNS = Regex(
        "\\b(?:code|passcode|password|pin|cvv2?|cvc)\\b|\\b(?:use|enter|type|input)\\s+\\d{4,8}\\b|" +
            "\\b\\d{4,8}\\s+(?:is|as)\\s+(?:your|the)\\b|" +
            "\\bvalid\\s+(?:for|till|until|up\\s*to)\\b|\\bexpir|\\bauthenticat|" +
            "\\bto\\s+(?:approve|authori[sz]e|confirm|verify|validate|complete|proceed|log\\s*in|sign\\s+in)\\b|" +
            "رمز|كلمة\\s+(?:المرور|السر)|الرقم\\s+السري|صالحة?\\s+(?:لمدة|حتى)|لإتمام|لتأكيد|استخدم",
        RegexOption.IGNORE_CASE,
    )

    /**
     * With the footer gone: money moved ("spent", "was used", "is Approved", "was made", Arabic "تم",
     * "بنجاح"). Not after "be" or "to": "will be charged" is still to happen. A balance or limit
     * ([BALANCE_WORDS]) counts too.
     */
    private val MONEY_MOVED = Regex(
        "(?<!\\bbe\\s)(?<!\\bto\\s)\\b(?:spent|used|debited|deducted|charged|paid|withdrawn|credited|received|" +
            "refunded|deposited|transferred|sent|purchased|successful(?:ly)?|approved|completed|confirmed|processed)\\b|" +
            "\\b(?:was|were|been)\\s+made\\b|(?<![\\u0621-\\u064A])تمت?\\s|بنجاح",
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

    private val REACHED_OTHER = Regex(
        "\\b(?:in|into|to|on)\\s+(?:their|his|her)\\s+(?:[^\\s.,;]+\\s+){0,3}?(?:account|a/c|wallet|card)\\b|" +
            "\\bcredited\\s+(?:in|into|to)\\s+(?:the\\s+|your\\s+)?(?:beneficiary|recipient|receiver)|" +
            "\\b(?:beneficiary|recipient|receiver)\\s+(?:has\\s+|have\\s+)?(?:been\\s+credited|received)\\b|" +
            "\\btransfer\\b(?:[^.!?\\n]|\\.(?=\\d)){0,80}\\breceived\\s+by\\s+(?!you\\b|us\\b)",
        RegexOption.IGNORE_CASE,
    )

    /** "Manielyn has received ..."; "has received your payment" is a shop's receipt. */
    private val NAME_RECEIVED = Regex("(?<![\\p{L}*•\\d])(\\p{Lu}\\p{L}+)\\s+has\\s+(?:successfully\\s+|just\\s+)?received\\b(?!\\s+(?:your|a)\\s+(?:\\w+\\s+){0,2}?payment\\b)")
    private val NOT_A_NAME = setOf("account", "acct", "acc", "card", "wallet", "salary", "bank", "it")

    /** "You have received", "to your account"; "from your account" is the side that paid. */
    private val REACHED_USER = Regex(
        "\\byou(?:\\s+have|'ve|’ve)?\\s+received\\b|" +
            "(?<!\\bfrom\\s)\\byour\\s+(?!transfer\\b|beneficiary\\b)(?:[^\\s.,;]+\\s+){0,3}?(?:account|acct?|a/c|card|wallet)\\b",
        RegexOption.IGNORE_CASE,
    )

    /** An uppercase 3-letter token right before the amount: an unrecognised currency code ("THB 1,500.00"). */
    private val CODE_BEFORE = Regex("(?<![A-Za-z])[A-Z]{3}\\s?$")

    /** Between the direction word and the number: the number is what is left, not what moved. */
    private val BALANCE_WORDS = Regex(
        "(?<![A-Za-z])(?:bal(?:ance)?|avl|avail(?:able)?|remaining|limit|lmt)(?![A-Za-z])|رصيد|المتاح|المتوفر|المتبقي",
        RegexOption.IGNORE_CASE,
    )

    /**
     * True for a declined, failed or blocked attempt and for a one-time code. A real payment whose
     * only "OTP" is the bank's safety footer ([SECURITY_ADVICE]) is not one: with the footer taken
     * out, the rest must hand over no code and show money that moved, a done money word or a balance.
     * A message without such a footer gets the plain word check, as before.
     */
    fun isNonTransaction(text: String): Boolean {
        if (!NON_TRANSACTION.containsMatchIn(text)) return false
        val rest = SECURITY_ADVICE.replace(text, " ")
        if (rest == text) return true
        val movedMoney = MONEY_MOVED.containsMatchIn(rest) || BALANCE_WORDS.containsMatchIn(rest)
        return NON_TRANSACTION.containsMatchIn(rest) || CODE_SIGNS.containsMatchIn(rest) || !movedMoney
    }

    /**
     * True when the message says that somebody else got the money: "Manielyn has received the amount
     * of PHP 22,574.63 in their GCash account", "credited to the beneficiary account". The news about
     * a transfer the user sent is not the user's income.
     */
    fun isSomeoneElsesMoney(text: String): Boolean =
        !REACHED_USER.containsMatchIn(text) &&
            (REACHED_OTHER.containsMatchIn(text) || NAME_RECEIVED.findAll(text).any { it.groupValues[1].lowercase() !in NOT_A_NAME })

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

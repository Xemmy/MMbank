package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.model.TransactionCategory
import com.xemmy.mmbank.domain.model.TransactionDirection

/**
 * Built-in multi-language rules covering common English and Arabic bank
 * message layouts. They run at low priority so user-defined rules (default
 * priority 100) always win. All patterns match against [TextNormalizer]
 * output, so digits are already ASCII regardless of the source script.
 *
 * Every rule ends with [ACCTAIL], an optional trailing scan that pulls the
 * account/card number out of the message (e.g. "*208" or "حساب رقم XXX520001")
 * without affecting whether the rule matches. The extracted number is later
 * matched against each account's configured number to auto-assign the
 * transaction to the right account/card.
 */
object BuiltInRules {

    // Known codes, symbols and names only (see [MessageCurrencies]). The body is
    // separate from the named group so a pattern can also match a *second*
    // currency token (e.g. a trailing cashback figure) without a duplicate name.
    private val CUR_BODY = MessageCurrencies.ANY
    // Trailing guard so "USD" can never be mistaken for a truncated prefix of
    // "USDT" (or any other longer token) — without it, alternation matches
    // the first alternative that lets the rest of the pattern succeed, not
    // the longest one, so "USD" would win over "USDT" and silently drop the
    // "T". Mirrors [AmountPatterns.WHOLE] after an amount.
    private val CUR = "(?<currency>$CUR_BODY)(?![A-Za-z])"

    // The ungrouped (no thousands separator) alternative is capped at 9 digits
    // and fenced with (?<!\d)/(?!\d) so it can only ever match a WHOLE
    // standalone digit run, never a truncated prefix/suffix/substring of a
    // longer one -- without both fences, a 16-digit order/tracking number
    // sitting near a bare keyword rule (e.g. "We received your order
    // 7840200018688161!") gets grabbed as a multi-trillion "amount" instead
    // of being rejected outright. No real personal-finance amount is ever a
    // 10+ digit integer with no thousands separator, so this only ever
    // rejects non-money digit runs, never a real amount.
    private const val AMT = "(?<amount>${AmountPatterns.INTEGER}(?:\\.\\d+)?)${AmountPatterns.WHOLE}"

    // Same shape as AMT but non-capturing, for amounts that must NOT become
    // the transaction amount (e.g. the cashback figure after a purchase).
    private const val AMT_NC = "(?:${AmountPatterns.INTEGER}(?:\\.\\d+)?)${AmountPatterns.WHOLE}"

    // Merchant capture stops at punctuation and at "*" so a trailing "*208"
    // account marker is left for ACCTAIL rather than swallowed into the name.
    private const val MERCHANT_EN = "(?:\\s+(?:at|to|@|in)\\s+(?<merchant>[^.,;\\n*]{2,40}))?"
    private const val MERCHANT_AR = "(?:\\s+(?:في|لدى|من|إلى)\\s+(?<merchant>[^.,;\\n*]{2,40}))?"

    // Like MERCHANT_EN, but lazy and stopping before "was successful", so a
    // "Transaction of AED 9 At SHOP was successful" message keeps a clean name.
    private const val MERCHANT_TXN =
        "(?:\\s+(?:at|to|@|in)\\s+(?<merchant>[^.,;\\n*]{2,40}?)(?=\\s+was\\s+successful\\b|[.,;\\n*]|\\s*$))?"

    // Tabby's "Transaction of ... At {merchant} was successful." / "At
    // {merchant}. Your Tabby Card limit is now ..." layout: a lazy merchant
    // capture that stops right before either terminator, so it never runs on
    // into the following sentence (and never swallows a second amount later
    // in the message, which is what let a previous rule mis-fire on it).
    private const val MERCHANT_TABBY =
        "(?<merchant>[^.,;\\n*]{2,40}?)(?=\\s+was\\s+successful\\b|\\.)"

    /**
     * Optional, greedy account-number tail. Being a *greedy* optional group it
     * tries to find a number first and only falls back to matching nothing, so
     * it captures "*208", "account *541" (English) and "حساب(ك) رقم XXX520001"
     * (Arabic) when present, and stays out of the way otherwise.
     *
     * "[.:]?" after رقم tolerates templates that punctuate every field label
     * (e.g. "...على حسابك رقم. XXX520001 والرصيد...") -- without it the stray
     * period sits between رقم and the digits and the whole optional group
     * quietly matches nothing, dropping the account silently while direction
     * and amount still parse fine off the "Dr."/"Cr." keyword.
     */
    private const val ACCTAIL =
        "(?:.{0,80}?(?:\\*\\s?|حساب\\S*\\s*رقم[.:]?\\s*)(?<accountNumberSuffix>[Xx]*\\d{3,20}))?"

    // Each keyword set sits in the named group [TransactionParser.KEYWORD_GROUP]
    // ("kw"), so the parser can see which word decided the direction. "Credit"
    // in "Credit Card" / "Cr Limit" and "Debit" in "Debit Card" name a product,
    // not money in or out; the parser sets such a match aside and only uses it
    // when no other rule reads the message (see TransactionParser.parseCore).
    // A rule may use only ONE of these (a regex can't repeat a group name).
    private const val KW_DEBIT_EN =
        "(?<kw>\\b(?:spent|debited|debit|deducted|purchased?|purchase\\s+of|paid|payment\\s+of|withdrawn|withdrawal(?:\\s+of)?|charged|pos\\s+(?:txn|purchase)|dr)\\b)"
    private const val KW_CREDIT_EN =
        "(?<kw>\\b(?:received|credited|credit|deposit(?:ed)?(?:\\s+of)?|refund(?:ed)?|reversal(?:\\s+of)?|reversed|salary|transfer\\s+(?:in|received)|incoming\\s+transfer|cr)\\b)"

    private const val KW_DEBIT_AR =
        "(?<kw>(?:تم\\s+)?(?:خصم|دفع|سحب|شراء)|عملية\\s+شراء|مدين)"
    private const val KW_CREDIT_AR =
        "(?<kw>(?:تم\\s+)?(?:إيداع|استلام|إضافة)|تحويل\\s+وارد|حوالة\\s+واردة|دائن|راتب)"

    // For the Arabic amount-first rules: only a completed "تم خصم…", so neither "سيتم خصم"
    // (will be deducted) nor "100 درهم خصم" (a discount) is read as a payment.
    private const val KW_DEBIT_AR_DONE = "(?<![\\u0621-\\u064A])(?<kw>تمت?\\s+(?:خصم|دفع|سحب))"
    private const val KW_CREDIT_AR_DONE = "(?<![\\u0621-\\u064A])(?<kw>تمت?\\s+(?:إيداع|استلام|إضاف))"

    // Arabic account markers for the transfer rules below. Deliberately NOT
    // given ACCTAIL's "[.:]?" punctuation tolerance: transfer.in/out infer
    // CREDIT/DEBIT from إلى/على vs. من with (for على) only a debit-word check, so
    // loosening this would let them hijack a Dr.-tagged debit message whose
    // "على حسابك رقم." happens to use على for an unrelated reason, stealing
    // the match from the keyword rules below (which read Dr./Cr. correctly)
    // at a higher priority.
    private const val ACC_AR = "حساب\\S*\\s*رقم\\s*(?<accountNumberSuffix>[Xx]*\\d{3,20})"

    /** Tabby's "Your AED 936.00 purchase at Homely is confirmed" -- a split-in-4 checkout. */
    const val PAY_LATER_PURCHASE_RULE = "builtin.en.debit.paylater.purchase"

    /** Tabby's "We received your first payment of AED 234.00" -- one installment, paid by the user. */
    const val PAY_LATER_RECEIPT_RULE = "builtin.en.debit.paylater.receipt"

    /** A bank's "payment of AED X has been made in respect of financing facility ref. No. ..." -- a loan instalment. */
    const val LOAN_PAYMENT_RULE = "builtin.en.debit.loan-payment"

    /** A loan by any of its names. */
    private const val LOAN =
        "\\b(?:financing\\s+facility|finance\\s+facility|loan|mortgage|personal\\s+finance|auto\\s+finance|car\\s+finance|home\\s+finance)\\b"
    private const val INSTALMENT = "\\b(?:payment|repayment|instal+ment|EMI)"
    private const val WAS_PAID =
        "\\s+(?:has|have|was|were)\\s+(?:been\\s+)?(?:successfully\\s+)?(?:made|paid|processed|debited|deducted|received)\\b"

    /** Inside one sentence: a full stop right after "no" or right before a letter or digit doesn't end it. */
    private fun within(max: Int) = "(?:[^.!?]|\\.(?=\\S)|(?<=\\b(?:no|ref|acc|acct))\\.){0,$max}?"

    /** A person or a shop after "to"; "to your account", "to you" and a phone number are not one. */
    private const val TO_NAME = "\\s+to\\s+(?!you\\b|your\\b|a/c\\b|acct?\\b|account\\b)(?<merchant>\\p{L}[^.,;\\n*]{1,39}?)" +
        "(?=\\s+(?:for|from|on|via|using|with|ref|has|was|is|in)\\b|[.,;\\n*]|\\s*$)"

    private fun rule(
        name: String,
        pattern: String,
        direction: TransactionDirection,
        priority: Int,
        category: TransactionCategory = TransactionCategory.NORMAL,
        senderPattern: String? = null,
        keepDirection: Boolean = false,
        fixedMerchant: String? = null,
    ) =
        CompiledRule(
            ruleId = null,
            name = name,
            pattern = Regex(pattern, RegexOption.IGNORE_CASE),
            senderPattern = senderPattern?.let { Regex(it, RegexOption.IGNORE_CASE) },
            direction = direction,
            defaultCurrency = null,
            priority = priority,
            category = category,
            keepDirection = keepDirection,
            fixedMerchant = fixedMerchant,
        )

    val all: List<CompiledRule> = listOf(
        // --- English, keyword before amount, explicit currency (priority 10) ---
        rule("builtin.en.debit.cur-amt", "$KW_DEBIT_EN.{0,30}?$CUR\\s?$AMT$MERCHANT_EN$ACCTAIL", TransactionDirection.DEBIT, 10),
        rule("builtin.en.debit.amt-cur", "$KW_DEBIT_EN.{0,30}?$AMT\\s?$CUR$MERCHANT_EN$ACCTAIL", TransactionDirection.DEBIT, 10),
        rule("builtin.en.credit.cur-amt", "$KW_CREDIT_EN.{0,30}?$CUR\\s?$AMT$MERCHANT_EN$ACCTAIL", TransactionDirection.CREDIT, 10),
        rule("builtin.en.credit.amt-cur", "$KW_CREDIT_EN.{0,30}?$AMT\\s?$CUR$MERCHANT_EN$ACCTAIL", TransactionDirection.CREDIT, 10),

        // --- UAE card spend confirmations, no verb keyword (priority 10) ---
        // Issuers post "Trx. of AED68.00 on your card ending *392 at
        // MCDONALDS-10010, UAE is Approved. Avl. card bal is 21450.30. Trx
        // Date: 17/07/26 13:35". There is no spend keyword (spent/paid/debited)
        // and the card ending isn't registered for card-ending routing, so the
        // message matched nothing and was dropped. The "Trx. of <amount> … is
        // Approved" frame is the reliable marker; anchoring the amount right
        // after "Trx. of" keeps the trailing "Avl. card bal" figure from being
        // captured, and ACCTAIL/MERCHANT sit before the confirmation so both
        // the "*392" ending and the "at <merchant>" clause are recovered.
        // Only Approved transactions are recorded — a declined one never posted.
        rule(
            "builtin.en.debit.card-trx-approved",
            "\\bTrx\\.?\\s+of\\s+$CUR\\s?$AMT$ACCTAIL$MERCHANT_EN.{0,60}?\\bApproved\\b",
            TransactionDirection.DEBIT,
            10,
        ),

        // Tabby's thanks for a payment of its own card: "Thanks for your payment of AED X" over
        // "Your full Tabby Card statement will be ready on ...". A card payment, never spending.
        rule(
            com.xemmy.mmbank.domain.paylater.TabbyMoney.CARD_PAYMENT_RULE,
            "payment\\s+of\\s+$CUR\\s?$AMT.{0,40}?Your\\s+full\\s+Tabby\\s+Card\\s+statement",
            TransactionDirection.DEBIT,
            // Ahead of the generic "payment of AED X" rule.
            12,
            senderPattern = "tabby",
            fixedMerchant = "Tabby",
        ),

        // --- Tabby purchase confirmations (priority 10) ---
        // "Transaction of AED 20.00 At Tips and Toes was successful. Your
        // available Tabby Card limit is AED 7342.50." / "...At Glowhouse ME.
        // Your Tabby Card limit is now AED 5924.75. You can now split your
        // purchase into 8 months." Must outrank the priority-8 "af" rules
        // below, which otherwise mis-fire on the second shape: the word
        // "purchase" later in the message falls inside their keyword window
        // and lets them grab the *remaining card limit* as the amount instead
        // of the real purchase amount.
        rule("builtin.en.debit.tabby.purchase", "Transaction\\s+of\\s+$CUR\\s?$AMT\\s+At\\s+$MERCHANT_TABBY$ACCTAIL", TransactionDirection.DEBIT, 10),

        // --- Pay Later split checkout (priority 12) ---
        // Tabby "Your AED 936.00 purchase at Homely is confirmed. To pay as low as
        // 77.00/month, extend your payment plan in the app". The generic amount-first
        // rule (priority 8) read the amount but has no merchant group, so the row had
        // no name. The lazy capture stops before "is confirmed". The name deliberately
        // has no "tabby" in it: QuickSplitDialog reads that as "this SMS was ONE
        // installment", and this one is the full price.
        rule(
            PAY_LATER_PURCHASE_RULE,
            // A shop's whole name, however long ("... Trading L.L.C - Marina Branch") and with its dots ("Amazon.ae").
            "\\bYour\\s+$CUR\\s?$AMT\\s+purchase\\s+at\\s+(?<merchant>[^\\n]{2,100}?)\\s+is\\s+confirmed\\b",
            TransactionDirection.DEBIT,
            12,
        ),

        // --- Pay Later installment receipt (priority 20) ---
        // Tabby "We received your first payment of AED 234.00. To pay ahead ...": Tabby
        // confirming money the user PAID, not money in. "payment of" made it a debit
        // and the parser's "received" rescue then flipped it into a +234 income, next to
        // the card's own -234 for the same payment. Kept a debit named "Tabby", so
        // CaptureDedupPolicy merges it with the bank's charge. Tabby's sender only: a card
        // issuer's "We received your payment of AED 2,700" is a credit to the card.
        rule(
            PAY_LATER_RECEIPT_RULE,
            "\\bwe\\s+(?:have\\s+)?received\\s+your\\s+(?:\\w+\\s+){0,2}?payment\\s+of\\s+$CUR\\s?$AMT",
            TransactionDirection.DEBIT,
            20,
            senderPattern = "tabby",
            keepDirection = true,
            fixedMerchant = "Tabby",
        ),

        // --- Loan / financing instalment paid (priority 20) ---
        // ADCB "Dear Customer, payment of AED 17462.38 has been made in respect of financing
        // facility ref. No. 410R900000000123 on 11-DEC-2026". It named no merchant ("in respect
        // of" is not one of the merchant prepositions), so the row showed the app's package name
        // and no category. Any bank's wording that says an instalment/payment was made AND names a
        // loan/financing facility within the next 100 characters is a debit named "Loan payment"
        // (LoanPayment.MERCHANT), which the categorizer files under Loans and LoanAutoMatch links
        // to the user's LOAN account. A reminder ("is due") has no "has been made" so never matches.
        rule(
            LOAN_PAYMENT_RULE,
            "$INSTALMENT\\s+of\\s+$CUR\\s?$AMT$WAS_PAID[\\s\\S]{0,100}?$LOAN",
            TransactionDirection.DEBIT,
            20,
            keepDirection = true,
            fixedMerchant = "Loan payment",
        ),
        // The same with the loan named elsewhere: "Your EMI of AED 1,250.00 for loan XXX999 has been
        // deducted", "Your loan instalment of AED 1,250.00 has been debited", "AED 1,250.00 was
        // deducted from your account XXX0001 towards your loan instalment".
        rule(
            LOAN_PAYMENT_RULE,
            "$INSTALMENT\\s+of\\s+$CUR\\s?$AMT\\s+(?:for|towards?|against|on|of)\\s${within(40)}$LOAN${within(40)}$WAS_PAID",
            TransactionDirection.DEBIT,
            20,
            keepDirection = true,
            fixedMerchant = "Loan payment",
        ),
        rule(
            LOAN_PAYMENT_RULE,
            "$LOAN\\s+(?:\\w+\\s+){0,2}?$INSTALMENT\\s+of\\s+$CUR\\s?$AMT$WAS_PAID",
            TransactionDirection.DEBIT,
            20,
            keepDirection = true,
            fixedMerchant = "Loan payment",
        ),
        rule(
            LOAN_PAYMENT_RULE,
            "$CUR\\s?$AMT\\s+(?:(?:has\\s+been|have\\s+been|was|is)\\s+)?(?:successfully\\s+)?(?:debited|deducted)\\b${within(80)}" +
                "\\b(?:for|towards?|against)\\s+(?:(?:your|the|a|monthly|personal|auto|car|home)\\s+){0,3}$LOAN",
            TransactionDirection.DEBIT,
            20,
            keepDirection = true,
            fixedMerchant = "Loan payment",
        ),

        // --- Purchases with a trailing cashback line (priority 12) ---
        // Kah-ching (KAST): "$31.42 spent at VOLTIC ELECTRIC VEHICL ⏎ $0.42
        // cashback: 1.5% CASH". TextNormalizer collapses the newline, putting
        // the cashback amount inside the {0,30} forward window of the generic
        // keyword-first rules above — which then grab $0.42 as the amount,
        // when the real amount sits BEFORE the keyword. This amount-first rule
        // outranks them; the mandatory "<currency><amount> cashback" tail both
        // pins the merchant capture (which stops right before the cashback
        // figure) and keeps the rule from shadowing the generic amount-first
        // rules (priority 8) on ordinary messages.
        rule(
            "builtin.en.debit.af.cashback-tail",
            "$CUR\\s?$AMT\\s+$KW_DEBIT_EN$MERCHANT_EN.{0,40}?(?:$CUR_BODY)\\s?$AMT_NC\\s+cashback$ACCTAIL",
            TransactionDirection.DEBIT,
            12,
        ),

        // --- Transaction adjustments / partial refunds (priority 20) ---
        // Tabby "Transaction adjusted — Your CAREEM RIDE purchase was decreased
        // by AED 5.58": a partial refund. Recorded as a CREDIT so the money is
        // returned to the ledger. The rarer "increased by" is an extra charge
        // (DEBIT). Priority 20 puts these ahead of the generic keyword rules,
        // whose DEBIT keyword "purchase" would otherwise grab the adjusted
        // amount as a fresh spend. The required literal "Your " keeps the
        // notification title out of the (lazy) merchant capture.
        rule(
            "builtin.en.adjust.decrease",
            "Your\\s+(?<merchant>[^.,;\\n*]{2,40}?)\\s+(?:purchase|transaction|order|payment)\\s+was\\s+decreased\\s+by\\s+$CUR\\s?$AMT$ACCTAIL",
            TransactionDirection.CREDIT,
            20,
        ),
        rule(
            "builtin.en.adjust.increase",
            "Your\\s+(?<merchant>[^.,;\\n*]{2,40}?)\\s+(?:purchase|transaction|order|payment)\\s+was\\s+increased\\s+by\\s+$CUR\\s?$AMT$ACCTAIL",
            TransactionDirection.DEBIT,
            20,
        ),

        // --- Credit-card statement payment landing on the card (priority 15) ---
        // "Dear Customer, your payment of AED2700.00 on 7/20/2026 for card
        // ending with *392 has been credited. Thank you" -- the funding side
        // ("AED 2700.00 was debited from your account *541") is an ordinary
        // debit and parses fine on its own, but this credit side contains
        // "payment of" (a DEBIT keyword) before its actual direction word
        // ("credited") appears, and "credited" isn't one of
        // GenericExtractors' direction-override words -- so without this
        // rule it's misclassified as a second, bogus debit of the same
        // amount. Priority 15 outranks the generic priority-10 "payment of"
        // debit rule so this specific, more-informative shape wins the
        // match outright. IngestCapturedMessageUseCase tags anything matched
        // here as excludeFromStats + SpendingCategory.TRANSFERS, and
        // TransferMatcher then looks for the matching debit leg to link.
        rule(
            "builtin.en.transfer.card-payment-credit",
            "payment\\s+of\\s+$CUR\\s?$AMT.{0,20}?\\bfor\\s+card\\s+ending\\b$ACCTAIL.{0,30}?\\bcredited\\b",
            TransactionDirection.CREDIT,
            15,
        ),

        // "Thank you for your payment of AED 2,000.00 towards your Credit Card ending 1234": the card's
        // bank confirming the money arrived. Not "using / with / on your card", which is a purchase.
        rule(
            "builtin.en.transfer.card-payment-thanks",
            "\\bthank\\s+you\\s+for\\s+(?:your|the)\\s+(?:\\w+\\s+)?payment\\s+of\\s+$CUR\\s?$AMT\\s+(?:made\\s+)?(?:towards?|to|for)\\s+" +
                "(?:your\\s+|the\\s+)?(?:(?:\\w+\\s+){0,3}?credit\\s+card\\b|card\\s+(?:ending|no\\b|number|[Xx*•]))",
            TransactionDirection.CREDIT,
            15,
        ),

        // --- Tabby cashback-earned notifications (priority 10) ---
        // "You earned AED 1.00! You got cashback with Tabby+. Your cashback
        // will be processed after next statement is paid." Tagged so the
        // Rewards tab can show real earned cashback separately from ordinary
        // credits (refunds, salary, transfers-in, etc).
        rule(
            "builtin.en.credit.tabby.cashback",
            "You\\s+earned\\s+$CUR\\s?$AMT$ACCTAIL",
            TransactionDirection.CREDIT,
            10,
            category = TransactionCategory.CASHBACK_EARNED,
        ),

        // --- Arabic, keyword before amount, explicit currency (priority 10) ---
        rule("builtin.ar.debit.amt-cur", "(?:$KW_DEBIT_AR).{0,30}?$AMT\\s?$CUR$MERCHANT_AR$ACCTAIL", TransactionDirection.DEBIT, 10),
        rule("builtin.ar.debit.cur-amt", "(?:$KW_DEBIT_AR).{0,30}?$CUR\\s?$AMT$MERCHANT_AR$ACCTAIL", TransactionDirection.DEBIT, 10),
        rule("builtin.ar.credit.amt-cur", "(?:$KW_CREDIT_AR).{0,30}?$AMT\\s?$CUR$MERCHANT_AR$ACCTAIL", TransactionDirection.CREDIT, 10),
        rule("builtin.ar.credit.cur-amt", "(?:$KW_CREDIT_AR).{0,30}?$CUR\\s?$AMT$MERCHANT_AR$ACCTAIL", TransactionDirection.CREDIT, 10),

        // --- English "transaction CUR AMT at MERCHANT" (priority 11) ---
        // "Your Credit Card ending 1234: transaction AED 75.00 at SPINNEYS" has no
        // spend verb, so the "credit" keyword rules used to read it as income. A
        // card "transaction" is spend unless the text also says money came in.
        rule(
            "builtin.en.debit.transaction",
            "(?s)^(?!.*\\b(?:credited|deposited|refund(?:ed)?|received|incoming|reversal|reversed)\\b)" +
                ".*?\\btransaction\\b.{0,25}?$CUR\\s?$AMT$MERCHANT_TXN$ACCTAIL",
            TransactionDirection.DEBIT,
            11,
        ),

        // "The transaction of AED 120.00 at IKEA on your card ending 1234 was reversed": money back.
        rule(
            "builtin.en.credit.transaction-reversed",
            "\\b(?:transaction|trx|txn)\\.?\\s+(?:of|for)\\s+$CUR\\s?$AMT" +
                "(?:\\s+(?:at|to|with)\\s+(?<merchant>\\p{L}[^.,;\\n*]{1,39}?)(?=\\s+(?:on|with|using|via|from|dated|was|is|has)\\b|[.,;\\n*]))?" +
                "${within(80)}\\b(?:was|has\\s+been|is)\\s+(?:successfully\\s+)?(?:reversed|refunded|credited\\s+back)\\b",
            TransactionDirection.CREDIT,
            11,
        ),

        // --- "Your Debit Card XXX1234 was used for AED 120.00 on 24/12/2026 at AMAZON.AE" (priority 11) ---
        // Only a card that "was used": "can be used for AED 500 or more" is an advert. The shop, when it
        // doesn't follow the amount, is read from the same sentence by [BuiltInFill].
        rule(
            "builtin.en.debit.card-used",
            "\\b(?:card|account|a/c|wallet)\\b.{0,70}?\\b(?:was|is|has\\s+been)\\s+(?:successfully\\s+)?used\\s+(?:for|to)\\s+(?:\\w+\\s+){0,5}?$CUR\\s?$AMT$MERCHANT_EN",
            TransactionDirection.DEBIT,
            11,
        ),
        rule(
            "builtin.en.debit.card-used",
            "\\b(?:card|account|a/c|wallet)\\b.{0,70}?\\b(?:was|is|has\\s+been)\\s+(?:successfully\\s+)?used\\s+at\\s+(?<merchant>[^,;\\n*]{2,40}?)\\s+for\\s+$CUR\\s?$AMT",
            TransactionDirection.DEBIT,
            11,
        ),

        // --- A purchase printed as a block of lines (priority 12) ---
        // "Debit Card Purchase / Card No 4321XXXXXXXX1234 / AED 88.00 / LULU HYPERMARKET ABU DHABI ARE /
        // 24/12/26 14:05 / Available Balance AED 8,912.00". [TextNormalizer] has made one line of it, so
        // the shop is what stands between the amount and the date.
        rule(
            "builtin.en.debit.card-block",
            "\\b(?:credit|debit|prepaid)\\s+card\\s+purchase\\s+card\\s+(?:no\\.?\\s*|number\\s+)?(?:\\d{4,6})?[Xx*•]+\\s?(?<accountNumberSuffix>\\d{3,4})\\s+" +
                "$CUR\\s?$AMT(?:\\s+(?<merchant>\\p{L}[^\\n;]{1,60}?)(?=\\s+\\d{1,2}[/\\-]\\d{1,2}[/\\-]\\d{2,4}|\\s+(?:avl|avail(?:able)?|balance|date)\\b|\\s*$))?",
            TransactionDirection.DEBIT,
            12,
        ),

        // --- "Your cheque no. 000123 for AED 5,000.00 has been cleared" (priority 11) ---
        rule(
            "builtin.en.debit.cheque",
            "(?s)^(?!.*\\b(?:deposit(?:ed)?|credited|returned|bounced|dishonou?red|unpaid|stopp(?:ed)?)\\b).*?" +
                "\\bcheque\\b.{0,60}?$CUR\\s?$AMT.{0,60}?(?<!\\bbe\\s)\\b(?:cleared|honou?red|debited|deducted|paid)\\b",
            TransactionDirection.DEBIT,
            11,
            fixedMerchant = "Cheque",
        ),

        // --- Money sent, with the name it went to (priority 11) ---
        // "You have sent AED 50.00 to OMAR", "AED 250.00 has been sent to OMAR HASSAN". Deliberately not
        // "your transfer of AED 500.00 to ALI was successful": a bank sends that next to its own
        // "debited from your account", from the same sender, and the payment would be counted twice.
        rule(
            "builtin.en.debit.sent",
            "\\byou(?:\\s+have|['’]ve)?\\s+(?:just\\s+)?(?:successfully\\s+)?(?:sent|transferred|remitted)\\s+$CUR\\s?$AMT(?:$TO_NAME)?",
            TransactionDirection.DEBIT,
            11,
        ),
        rule(
            "builtin.en.debit.sent",
            "\\byou(?:\\s+have|['’]ve)?\\s+(?:just\\s+)?(?:successfully\\s+)?(?:sent|transferred|remitted)\\s+$AMT\\s?$CUR(?:$TO_NAME)?",
            TransactionDirection.DEBIT,
            11,
        ),
        rule(
            "builtin.en.debit.sent",
            "$CUR\\s?$AMT\\s+(?:has\\s+been\\s+|was\\s+|is\\s+)?(?:successfully\\s+)?(?:sent|transferred|remitted)$TO_NAME",
            TransactionDirection.DEBIT,
            11,
        ),

        // The other side of it: "Omar Hassan sent you AED 50.00", "AED 250.00 has been sent to you by OMAR".
        // Not a voucher, which is no money.
        rule(
            "builtin.en.credit.sent-you",
            "(?:(?<merchant>\\b(?!(?:we|i|you|they|has|have|just|been|dear|hi|hello|who|that)\\b)\\p{L}[\\p{L}'’\\-]*(?:\\s+\\p{L}[\\p{L}'’\\-]*){0,3}?)\\s+)?(?:has\\s+)?(?:just\\s+)?(?:sent|transferred)\\s+you\\s+$CUR\\s?$AMT" +
                "(?!\\s+(?:\\w+\\s+)?(?:voucher|coupon|cashback|gift|discount|off|credit)\\b)",
            TransactionDirection.CREDIT,
            11,
        ),
        rule(
            "builtin.en.credit.sent-you",
            "$CUR\\s?$AMT\\s+(?:has\\s+been\\s+|was\\s+)?(?:successfully\\s+)?(?:sent|transferred)\\s+to\\s+you\\b(?:\\s+(?:by|from)\\s+" +
                "(?<merchant>\\p{L}[^.,;\\n*]{1,39}?)(?=\\s+(?:for|on|via|using|with|ref|to|in|into)\\b|[.,;\\n*]|\\s*$))?",
            TransactionDirection.CREDIT,
            11,
        ),

        // --- Money-transfer app: "Your transfer of AED 1,640.00 is initiated." (priority 11) ---
        // e& money's remittance SMS (to a GCash wallet in the Philippines, say) names no spend
        // verb, so no keyword rule read it and the outgoing transfer was never captured. The
        // wallet's later "your transfer is on its way" messages carry no amount and stay unread.
        rule(
            "builtin.en.debit.transfer-initiated",
            "\\btransfer\\s+of\\s+$CUR\\s?$AMT\\s+(?:has\\s+been\\s+|is\\s+)?initiated",
            TransactionDirection.DEBIT,
            11,
        ),

        // --- Arabic card-use notification (priority 11) ---
        // "تم استخدام البطاقة الائتمانية المنتهية بالرقم XX0000 لإجراء معاملة بقيمة
        //  AED12.34 بتاريخ 01/01/2026 في 00:00:00 لدى EXAMPLE CAFE في EXAMPLE CITY-AE."
        // "استخدام" is not in KW_DEBIT_AR, and the card ending is introduced by
        // "بالرقم" rather than ACC_AR's "حساب … رقم", so no rule matched it. The
        // currency is required here, so an OTP line such as "تم استخدام رمز 123456"
        // can never be read as a payment.
        rule(
            "builtin.ar.debit.card-use",
            "تم\\s+استخدام\\s+.{0,80}?(?:بالرقم\\s*(?<accountNumberSuffix>[Xx]*\\d{3,20})\\s+)?" +
                "لإجراء\\s+معاملة\\s+بقيمة\\s+$CUR\\s?$AMT" +
                "(?:.{0,80}?\\sلدى\\s+(?<merchant>[^.,;\\n*]{2,40}?)(?=\\s+في\\s|[.,;\\n*]|\\s*$))?",
            TransactionDirection.DEBIT,
            11,
        ),

        // --- Arabic transfers: amount then "from/to account رقم …" (priority 12) ---
        // Tried before the generic keyword rules so the account number is
        // extracted instead of being swallowed by the Arabic merchant group.
        // Outgoing transfer / deduction: "… AED45000.00 من حسابك رقم XXX520001"
        rule("builtin.ar.transfer.out", "$CUR\\s?$AMT.{0,40}?من\\s+$ACC_AR", TransactionDirection.DEBIT, 12),
        // Incoming transfer / salary / credit: "… AED48720.00 إلى حسابك رقم XXX520001"
        rule("builtin.ar.transfer.in", "$CUR\\s?$AMT.{0,40}?إلى\\s+$ACC_AR", TransactionDirection.CREDIT, 12),
        // "… على حسابك رقم XXX520001" is printed for debits too ("تم خصم …", "عملية Dr …"), so it
        // counts as money in only when the text has no debit word, or refunds one ("استرداد عملية
        // شراء"); the keyword rules read the rest.
        rule(
            "builtin.ar.transfer.in",
            "(?s)^(?:(?=.*(?:استرداد|استرجاع))|(?!.*(?:\\bDr\\b|خصم|سحب|مدين|شراء))).*?$CUR\\s?$AMT.{0,40}?على\\s+$ACC_AR",
            TransactionDirection.CREDIT,
            12,
        ),

        // --- English, amount before keyword, explicit currency (priority 8) ---
        // "AED 2140.00 was debited from your account *208"
        rule("builtin.en.debit.af.cur-amt", "$CUR\\s?$AMT.{0,25}?$KW_DEBIT_EN$ACCTAIL", TransactionDirection.DEBIT, 8),
        rule("builtin.en.debit.af.amt-cur", "$AMT\\s?$CUR.{0,25}?$KW_DEBIT_EN$ACCTAIL", TransactionDirection.DEBIT, 8),
        // "AED 1.00 was credited to your account *541" / "Your AED X purchase … " handled above
        rule("builtin.en.credit.af.cur-amt", "$CUR\\s?$AMT.{0,25}?$KW_CREDIT_EN$ACCTAIL", TransactionDirection.CREDIT, 8),
        rule("builtin.en.credit.af.amt-cur", "$AMT\\s?$CUR.{0,25}?$KW_CREDIT_EN$ACCTAIL", TransactionDirection.CREDIT, 8),

        // --- "AED 1,000.00 has been transferred from your account XXX0001 to ..." (priority 8) ---
        // "transferred" is no direction by itself: from the user's account is out, to it is in.
        // Only a completed transfer ("will be transferred" is not one).
        rule(
            "builtin.en.debit.transferred",
            "$CUR\\s?$AMT\\s+(?:has\\s+been\\s+|was\\s+|is\\s+)?(?:successfully\\s+)?transferred\\s+from\\s+(?:your\\s+)?" +
                "(?:account|a/c|acct)(?:\\s+(?:no\\.?\\s*)?(?<accountNumberSuffix>[Xx*]*\\d{3,20}))?",
            TransactionDirection.DEBIT,
            8,
        ),
        rule(
            "builtin.en.credit.transferred",
            "$CUR\\s?$AMT\\s+(?:has\\s+been\\s+|was\\s+|is\\s+)?(?:successfully\\s+)?transferred\\s+(?:in)?to\\s+your\\s+" +
                "(?:account|a/c|acct)(?:\\s+(?:no\\.?\\s*)?(?<accountNumberSuffix>[Xx*]*\\d{3,20}))?",
            TransactionDirection.CREDIT,
            8,
        ),

        // --- Arabic, amount before keyword, explicit currency (priority 8) ---
        // "مبلغ 100.00 درهم تم خصمه من حسابك. الرصيد 500.00 درهم"
        rule("builtin.ar.debit.af.cur-amt", "$CUR\\s?$AMT[^.]{0,25}?$KW_DEBIT_AR_DONE$ACCTAIL", TransactionDirection.DEBIT, 8),
        rule("builtin.ar.debit.af.amt-cur", "$AMT\\s?$CUR[^.]{0,25}?$KW_DEBIT_AR_DONE$ACCTAIL", TransactionDirection.DEBIT, 8),
        rule("builtin.ar.credit.af.cur-amt", "$CUR\\s?$AMT[^.]{0,25}?$KW_CREDIT_AR_DONE$ACCTAIL", TransactionDirection.CREDIT, 8),
        rule("builtin.ar.credit.af.amt-cur", "$AMT\\s?$CUR[^.]{0,25}?$KW_CREDIT_AR_DONE$ACCTAIL", TransactionDirection.CREDIT, 8),

        // --- Signature-routed rules (no regex; see TransactionParser phase 1) ---
        // Binance Mastercard spend notifications vary their wording too much
        // for one stable regex; the card name itself is the reliable marker.
        // Amount/merchant come from GenericExtractors, and if no plausible
        // amount is present the message falls through to the regex rules.
        // NOTE: deliberately no Tabby signature rule here — Tabby messages are
        // already covered by the regex rules above and by the user's seeded
        // custom rules, which pin transactions to their accounts; a built-in
        // signature would intercept those messages and strip the pinning.
        CompiledRule(
            ruleId = null,
            name = "builtin.sig.binance.card",
            pattern = null,
            senderPattern = null,
            direction = TransactionDirection.DEBIT,
            defaultCurrency = null,
            priority = 10,
            signatures = listOf("Binance Mastercard"),
        ),

        // --- No currency in the message: fall back to the default currency (priority 0) ---
        // The (?<!\*) guard stops the fallback from grabbing a "*208" account
        // marker as the amount when the real amount had a currency the message
        // put elsewhere (handled by the amount-first rules above).
        rule("builtin.en.debit.bare", "$KW_DEBIT_EN.{0,20}?(?<!\\*)$AMT$MERCHANT_EN", TransactionDirection.DEBIT, 0),
        rule("builtin.en.credit.bare", "$KW_CREDIT_EN.{0,20}?(?<!\\*)$AMT$MERCHANT_EN", TransactionDirection.CREDIT, 0),
        rule("builtin.ar.debit.bare", "(?:$KW_DEBIT_AR).{0,20}?(?<!\\*)$AMT$MERCHANT_AR", TransactionDirection.DEBIT, 0),
        rule("builtin.ar.credit.bare", "(?:$KW_CREDIT_AR).{0,20}?(?<!\\*)$AMT$MERCHANT_AR", TransactionDirection.CREDIT, 0),
    )
}

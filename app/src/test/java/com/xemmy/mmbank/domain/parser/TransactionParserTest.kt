package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.ParsingRule
import com.xemmy.mmbank.domain.model.TransactionCategory
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransactionParserTest {

    private val parser = TransactionParser(BuiltInRules.all, fallbackCurrency = "USD")

    private fun sms(body: String, sender: String? = "BANK") = CapturedMessage(
        source = TransactionSource.SMS,
        sender = sender,
        title = null,
        body = body,
        timestampMillis = 1_700_000_000_000,
    )

    @Test
    fun `parses english debit with currency before amount`() {
        val result = parser.parse(sms("You spent AED 250.75 at CARREFOUR DUBAI. Avl bal AED 1,200"))
        assertNotNull(result)
        assertEquals(BigDecimal("250.75"), result!!.amount)
        assertEquals("AED", result.currencyCode)
        assertEquals(TransactionDirection.DEBIT, result.direction)
        assertEquals("CARREFOUR DUBAI", result.merchant)
    }

    @Test
    fun `parses english credit with amount before currency`() {
        val result = parser.parse(sms("Salary received 12,500.00 SAR in account x1234"))
        assertNotNull(result)
        assertEquals(BigDecimal("12500.00"), result!!.amount)
        assertEquals("SAR", result.currencyCode)
        assertEquals(TransactionDirection.CREDIT, result.direction)
    }

    // Regression: the real Binance Pay/Wallet notification — title "Binance",
    // body "You have received a payment of 710 USDT from ..." — was ingested as
    // a negative USD expense. It never hits the "Binance Mastercard" signature
    // route, so it falls to the regex phase, where "payment of" trips the DEBIT
    // keyword rule (builtin.en.debit.amt-cur) even though "received" makes it a
    // credit. The phase-2 direction override must promote it to CREDIT.
    //
    // The earlier version of this test dropped the word "of" ("a payment 710
    // USDT"), which sidestepped the "payment of" debit keyword and let a credit
    // rule match directly — so it passed while the real message still broke.
    @Test
    fun `Binance received payment parses as positive credit`() {
        val result = parser.parse(
            CapturedMessage(
                source = TransactionSource.PUSH_NOTIFICATION,
                sender = "com.binance.dev",
                title = "Binance",
                body = "You have received a payment of 710 USDT from m_aldhinhani on 2026-07-14 05:53:58(UTC)",
                timestampMillis = 1_700_000_000_000,
            )
        )

        assertNotNull(result)
        // Amount is stored as a positive magnitude; sign is carried by direction.
        assertTrue("Received payment must be positive", result!!.amount > BigDecimal.ZERO)
        assertEquals(BigDecimal("710"), result.amount)
        assertEquals(TransactionDirection.CREDIT, result.direction)
        assertEquals("USDT", result.currencyCode)
    }

    // The one-way nature of the phase-2 promotion: a spend-flavored keyword rule
    // whose message happens to contain "paid" in an unrelated clause must NOT be
    // demoted. This is the exact shape of the Tabby cashback credit below, guarded
    // here at the parser level so the asymmetry can't silently regress.
    @Test
    fun `credit rule is not demoted by an incidental debit keyword`() {
        val r = parser.parse(
            sms("You received 50 USD after next statement is paid")
        )
        assertNotNull(r)
        // "received" comes before "paid", and we never demote a credit anyway.
        assertEquals(TransactionDirection.CREDIT, r!!.direction)
    }

    @Test
    fun `parses arabic debit with arabic-indic digits and arabic currency`() {
        val result = parser.parse(sms("تم خصم مبلغ ٢٥٠٫٧٥ ر.س من بطاقتك في كارفور"))
        assertNotNull(result)
        assertEquals(BigDecimal("250.75"), result!!.amount)
        assertEquals("SAR", result.currencyCode)
        assertEquals(TransactionDirection.DEBIT, result.direction)
    }

    @Test
    fun `parses arabic card-use notification with card ending and merchant as debit`() {
        val body = "تم استخدام البطاقة الائتمانية المنتهية بالرقم XX0000 لإجراء معاملة بقيمة AED12.34 " +
            "بتاريخ 01/01/2026 في 00:00:00 لدى EXAMPLE CAFE في EXAMPLE CITY-AE. الحد المتاح 1000.00 درهم"
        val result = parser.parse(sms(body))
        assertNotNull(result)
        assertEquals(BigDecimal("12.34"), result!!.amount)
        assertEquals("AED", result.currencyCode)
        assertEquals(TransactionDirection.DEBIT, result.direction)
        assertEquals("EXAMPLE CAFE", result.merchant)
        assertEquals("XX0000", result.accountNumberSuffix)
        assertEquals("builtin.ar.debit.card-use", result.matchedRuleName)
    }

    @Test
    fun `arabic otp notification is not read as a card payment`() {
        assertNull(parser.parse(sms("تم استخدام رمز التحقق 123456 لتسجيل الدخول")))
    }

    @Test
    fun `parses arabic credit`() {
        val result = parser.parse(sms("تم إيداع مبلغ 5000 د.إ في حسابك"))
        assertNotNull(result)
        assertEquals(BigDecimal("5000"), result!!.amount)
        assertEquals("AED", result.currencyCode)
        assertEquals(TransactionDirection.CREDIT, result.direction)
    }

    @Test
    fun `falls back to default currency when message has none`() {
        val result = parser.parse(sms("Debited 99.90 for subscription"))
        assertNotNull(result)
        assertEquals("USD", result!!.currencyCode)
    }

    @Test
    fun `ignores non-financial messages`() {
        assertNull(parser.parse(sms("Your OTP code is 482913. Do not share it.")))
        assertNull(parser.parse(sms("Hey, are we still meeting at 5?", sender = "+123456")))
    }

    @Test
    fun `order confirmation with a long order-id number is not mistaken for a transaction - regression`() {
        // Regression: "received" is a KW_CREDIT_EN keyword, and the priority-0
        // bare-fallback rule (no currency required) used to grab the 16-digit
        // order id as if it were a multi-trillion amount. AMT's ungrouped
        // alternative is now capped at 9 digits and fenced so it can only
        // match a WHOLE standalone digit run, never a truncated slice of a
        // longer one -- so this correctly falls through to no match at all.
        val result = parser.parse(
            sms(
                "Great News 🎉 We received your order 7840200018688161! It's being prepared " +
                    "with care and we'll let you know as soon as it's on the way. Thanks for shopping with us!",
                sender = "ASWAT",
            )
        )
        assertNull(result)
    }

    @Test
    fun `custom rule outranks built-ins and respects sender filter`() {
        val custom = RuleCompiler.compile(
            ParsingRule(
                id = 7,
                name = "MyBank weird layout",
                pattern = "TXN:(?<amount>\\d+(?:\\.\\d+)?)/(?<currency>[A-Z]{3})",
                senderPattern = "MYBANK",
                direction = TransactionDirection.DEBIT,
            )
        )!!
        val p = TransactionParser(listOf(custom) + BuiltInRules.all, "USD")

        val matched = p.parse(sms("TXN:42.50/EUR ref 998", sender = "MYBANK"))
        assertNotNull(matched)
        assertEquals("MyBank weird layout", matched!!.matchedRuleName)
        assertEquals(BigDecimal("42.50"), matched.amount)
        assertEquals("EUR", matched.currencyCode)

        // Same body from another sender: custom rule skipped, no built-in matches.
        assertNull(p.parse(sms("TXN:42.50/EUR ref 998", sender = "OTHER")))
    }

    @Test
    fun `tabby card and cash rules parse and pin their own accounts`() {
        val card = RuleCompiler.compile(
            ParsingRule(
                id = 1,
                name = "Tabby Card spend",
                pattern = "You spent (?<currency>[A-Z]{3}) (?<amount>[\\d,]+(?:\\.\\d+)?) " +
                    "at (?<merchant>[^.]+?)\\. Your available Tabby Card limit",
                senderPattern = "tabby",
                direction = TransactionDirection.DEBIT,
                priority = 120,
                assignAccountId = 11L,
            )
        )!!
        val cash = RuleCompiler.compile(
            ParsingRule(
                id = 2,
                name = "Tabby Cash spend",
                pattern = "You spent (?<currency>[A-Z]{3}) (?<amount>[\\d,]+(?:\\.\\d+)?) " +
                    "at (?<merchant>[^.]+?)\\. Your available Tabby Cash balance",
                senderPattern = "tabby",
                direction = TransactionDirection.DEBIT,
                priority = 120,
                assignAccountId = 22L,
            )
        )!!
        val p = TransactionParser(listOf(card, cash) + BuiltInRules.all, "USD")

        val cardTx = p.parse(
            sms(
                "You spent AED 94.60 at CAREEM RIDE. Your available Tabby Card limit is now AED 5238.16.",
                sender = "com.tabby.customer",
            )
        )
        assertNotNull(cardTx)
        assertEquals("Tabby Card spend", cardTx!!.matchedRuleName)
        assertEquals(BigDecimal("94.60"), cardTx.amount)
        assertEquals("AED", cardTx.currencyCode)
        assertEquals("CAREEM RIDE", cardTx.merchant)
        assertEquals(11L, cardTx.assignAccountId)

        val cashTx = p.parse(
            sms(
                "You spent AED 41.75 at CARREFOUR-MAF MKT MALL. Your available Tabby Cash balance is now AED 2481.35.",
                sender = "tabby",
            )
        )
        assertNotNull(cashTx)
        assertEquals("Tabby Cash spend", cashTx!!.matchedRuleName)
        assertEquals(BigDecimal("41.75"), cashTx.amount)
        assertEquals("CARREFOUR-MAF MKT MALL", cashTx.merchant)
        assertEquals(22L, cashTx.assignAccountId)
    }

    // --- Account-number extraction: real-world message formats ---

    @Test
    fun `english amount-first debit extracts account number`() {
        val r = parser.parse(
            sms("Dear Customer, AED 2140.00 was debited from your account *208. Your available account balance is AED 73508.40")
        )
        assertNotNull(r)
        assertEquals(BigDecimal("2140.00"), r!!.amount)
        assertEquals("AED", r.currencyCode)
        assertEquals(TransactionDirection.DEBIT, r.direction)
        assertEquals("208", r.accountNumberSuffix)
    }

    @Test
    fun `english amount-first credit extracts account number`() {
        val r = parser.parse(
            sms("Dear Customer, AED 1.00 was credited to your account *541. Your available account balance is AED 8214.30")
        )
        assertNotNull(r)
        assertEquals(BigDecimal("1.00"), r!!.amount)
        assertEquals("AED", r.currencyCode)
        assertEquals(TransactionDirection.CREDIT, r.direction)
        assertEquals("541", r.accountNumberSuffix)
    }

    @Test
    fun `tabby spend parses as debit with merchant and no account`() {
        val r = parser.parse(
            sms("You spent AED 41.75 at CARREFOUR-MAF MKT MALL. Your available Tabby Cash balance is now AED 2481.35.")
        )
        assertNotNull(r)
        assertEquals(BigDecimal("41.75"), r!!.amount)
        assertEquals("AED", r.currencyCode)
        assertEquals(TransactionDirection.DEBIT, r.direction)
        assertEquals("CARREFOUR-MAF MKT MALL", r.merchant)
        assertNull(r.accountNumberSuffix)
    }

    @Test
    fun `tabby installment purchase parses as debit`() {
        val r = parser.parse(
            sms("Your AED 2318.44 purchase at SHEIN is confirmed. To pay as low as 193.20/month, extend your payment plan in the app")
        )
        assertNotNull(r)
        assertEquals(BigDecimal("2318.44"), r!!.amount)
        assertEquals("AED", r.currencyCode)
        assertEquals(TransactionDirection.DEBIT, r.direction)
        assertEquals("SHEIN", r.merchant)
    }

    // A Tabby split-in-4 checkout: the purchase names the shop (it used to have no merchant), and
    // Tabby's receipt for the first payment is money the user paid, not a +234 income.
    @Test
    fun `tabby split checkout keeps the shop as merchant`() {
        val r = parser.parse(
            sms(
                "Your AED 936.00 purchase at Homely is confirmed. To pay as low as 77.00/month, extend your payment plan in the app",
                sender = "Tabby",
            )
        )
        assertNotNull(r)
        assertEquals(0, BigDecimal("936.00").compareTo(r!!.amount))
        assertEquals(TransactionDirection.DEBIT, r.direction)
        assertEquals("Homely", r.merchant)
        assertEquals(BuiltInRules.PAY_LATER_PURCHASE_RULE, r.matchedRuleName)
    }

    @Test
    fun `a Tabby purchase keeps a long shop name with dots whole`() {
        listOf("Blue Harbour Home Trading L.L.C - Marina Branch (Retail)", "Amazon.ae").forEach { shop ->
            val r = parser.parse(
                sms("Your AED 65.40 purchase at $shop is confirmed. Track your upcoming payments with the Tabby app", sender = "Tabby"),
            )
            assertEquals(shop, r!!.merchant)
            assertEquals(BuiltInRules.PAY_LATER_PURCHASE_RULE, r.matchedRuleName)
        }
    }

    @Test
    fun `tabby installment receipt is a payment made, named Tabby`() {
        val r = parser.parse(
            sms("We received your first payment of AED 234.00. To pay ahead, open the Tabby app.", sender = "Tabby")
        )
        assertNotNull(r)
        assertEquals(0, BigDecimal("234.00").compareTo(r!!.amount))
        assertEquals(TransactionDirection.DEBIT, r.direction)
        assertEquals("Tabby", r.merchant)
        assertEquals(BuiltInRules.PAY_LATER_RECEIPT_RULE, r.matchedRuleName)
    }

    @Test
    fun `tabby app receipt with ordinal payment parses too`() {
        val r = parser.parse(
            sms("We have received your 2nd payment of AED 234.00. Thank you!", sender = "com.tabby.customer")
        )
        assertEquals(TransactionDirection.DEBIT, r!!.direction)
        assertEquals("Tabby", r.merchant)
    }

    @Test
    fun `payment received from any other sender stays a credit`() {
        val r = parser.parse(sms("We received your first payment of AED 234.00. Thank you.", sender = "BANK"))
        assertNotNull(r)
        assertEquals(TransactionDirection.CREDIT, r!!.direction)
        assertNotEquals(BuiltInRules.PAY_LATER_RECEIPT_RULE, r.matchedRuleName)
    }

    @Test
    fun `keepDirection and fixedMerchant apply only to the rule that sets them`() {
        val amount = "(?<amount>\\d+(?:\\.\\d+)?)"
        fun rule(keep: Boolean, fixed: String?) = CompiledRule(
            ruleId = null, name = "builtin.test", pattern = Regex("payment of (?<currency>AED) $amount", RegexOption.IGNORE_CASE),
            senderPattern = null, direction = TransactionDirection.DEBIT, defaultCurrency = "AED", priority = 10,
            keepDirection = keep, fixedMerchant = fixed,
        )
        val text = sms("We received your payment of AED 50.00")
        val flipped = TransactionParser(listOf(rule(keep = false, fixed = null))).parse(text)!!
        assertEquals(TransactionDirection.CREDIT, flipped.direction)
        assertNull(flipped.merchant)
        val kept = TransactionParser(listOf(rule(keep = true, fixed = "Tabby"))).parse(text)!!
        assertEquals(TransactionDirection.DEBIT, kept.direction)
        assertEquals("Tabby", kept.merchant)
    }

    @Test
    fun `arabic outgoing transfer parses as debit with account`() {
        val r = parser.parse(
            sms("تم بنجاح تسجيل طلبك للتحويل النقدي عن طريق خدمة الإنترنت المصرفية الشخصية ل AED45000.00 من حسابك رقمXXX520001 بتاريخ. Jun 28 2026 7:08PM")
        )
        assertNotNull(r)
        assertEquals(BigDecimal("45000.00"), r!!.amount)
        assertEquals("AED", r.currencyCode)
        assertEquals(TransactionDirection.DEBIT, r.direction)
        assertEquals("XXX520001", r.accountNumberSuffix)
    }

    @Test
    fun `arabic salary credit parses with account`() {
        val r = parser.parse(
            sms("لقد تمّ تحويل راتبك AED48720.00 إلى حسابك رقم XXX520001 بتاريخ Jun 18 2026 7:41AM. الرصيد المتوفر 81236.40.")
        )
        assertNotNull(r)
        assertEquals(BigDecimal("48720.00"), r!!.amount)
        assertEquals("AED", r.currencyCode)
        assertEquals(TransactionDirection.CREDIT, r.direction)
        assertEquals("XXX520001", r.accountNumberSuffix)
    }

    @Test
    fun `arabic Cr operation parses as credit with account`() {
        val r = parser.parse(
            sms("تمت عملية Cr بمبلغ AED1430.62 على حسابك رقم XXX520001 بنجاح. رصيد حسابك الحالي AED52714.60")
        )
        assertNotNull(r)
        assertEquals(BigDecimal("1430.62"), r!!.amount)
        assertEquals("AED", r.currencyCode)
        assertEquals(TransactionDirection.CREDIT, r.direction)
        assertEquals("XXX520001", r.accountNumberSuffix)
    }

    @Test
    fun `arabic Dr message with period after account label still extracts account`() {
        // Regression: this bank's template punctuates every field label
        // ("رقم:", "مبلغ:") but uses a period before the account digits
        // ("حسابك رقم. XXX520001"). ACCTAIL's "حساب رقم\s*" required
        // whitespace right before the digits, so the stray period made the
        // whole optional account group silently match nothing -- direction
        // and amount still came out right off "Dr.", only the account was
        // dropped.
        val r = parser.parse(
            sms("تم بنجاح إنجاز المعاملة رقم: Dr. مبلغ: AED 4300.00 على حسابك رقم. XXX520001 والرصيد المتاح هو AED 47214.60.")
        )
        assertNotNull(r)
        assertEquals(BigDecimal("4300.00"), r!!.amount)
        assertEquals("AED", r.currencyCode)
        assertEquals(TransactionDirection.DEBIT, r.direction)
        assertEquals("XXX520001", r.accountNumberSuffix)
    }

    @Test
    fun `amount 1 AED with account marker is not mistaken for the account number`() {
        // Regression: the fallback bare rule used to capture "208" (from *208)
        // as the amount. The amount must be 1.00 and the account must be 208.
        val debit = parser.parse(
            sms("Dear Customer, AED 1.00 was debited from your account *208. Your available account balance is AED 73509.79")
        )
        assertNotNull(debit)
        assertEquals(BigDecimal("1.00"), debit!!.amount)
        assertEquals("AED", debit.currencyCode)
        assertEquals(TransactionDirection.DEBIT, debit.direction)
        assertEquals("208", debit.accountNumberSuffix)

        val credit = parser.parse(
            sms("Dear Customer, AED 1.00 was credited to your account *541. Your available account balance is AED 8214.30")
        )
        assertNotNull(credit)
        assertEquals(BigDecimal("1.00"), credit!!.amount)
        assertEquals("AED", credit.currencyCode)
        assertEquals(TransactionDirection.CREDIT, credit.direction)
        assertEquals("541", credit.accountNumberSuffix)
    }

    // --- Tabby purchase confirmations ("Transaction of ... At {merchant} ...") ---

    @Test
    fun `tabby purchase confirmation - was successful shape`() {
        val r = parser.parse(
            sms(
                "Transaction of AED 20.00 At Tips and Toes was successful. Your available Tabby Card limit is AED 7342.50.",
                sender = "com.tabby.customer",
            )
        )
        assertNotNull(r)
        assertEquals(BigDecimal("20.00"), r!!.amount)
        assertEquals("AED", r.currencyCode)
        assertEquals(TransactionDirection.DEBIT, r.direction)
        assertEquals("Tips and Toes", r.merchant)
    }

    @Test
    fun `tabby purchase confirmation - careem ride`() {
        val r = parser.parse(
            sms(
                "Transaction of AED 44.65 At CAREEM RIDE was successful. Your available Tabby Card limit is AED 7362.50.",
                sender = "com.tabby.customer",
            )
        )
        assertNotNull(r)
        assertEquals(BigDecimal("44.65"), r!!.amount)
        assertEquals(TransactionDirection.DEBIT, r.direction)
        assertEquals("CAREEM RIDE", r.merchant)
    }

    @Test
    fun `tabby purchase confirmation - patchi llc`() {
        val r = parser.parse(
            sms(
                "Transaction of AED 63.40 At SWEETBOX LLC was successful. Your available Tabby Card limit is AED 8315.40.",
                sender = "com.tabby.customer",
            )
        )
        assertNotNull(r)
        assertEquals(BigDecimal("63.40"), r!!.amount)
        assertEquals(TransactionDirection.DEBIT, r.direction)
        assertEquals("SWEETBOX LLC", r.merchant)
    }

    @Test
    fun `tabby purchase confirmation with split-purchase suffix - regression for card-limit mis-fire`() {
        // Regression: a lower-priority rule used to match "purchase" later in
        // this message and wrongly grab the *remaining card limit* (5924.75)
        // as the amount, with no merchant. The real purchase is 1286.00 at
        // Glowhouse ME.
        val r = parser.parse(
            sms(
                "Transaction of AED 1286.00 At Glowhouse ME. Your Tabby Card limit is now AED 5924.75. " +
                    "You can now split your purchase into 8 months.",
                sender = "com.tabby.customer",
            )
        )
        assertNotNull(r)
        assertEquals(BigDecimal("1286.00"), r!!.amount)
        assertEquals("Glowhouse ME", r.merchant)
        assertEquals(TransactionDirection.DEBIT, r.direction)
    }

    // --- Tabby cashback-earned notifications ---

    @Test
    fun `tabby cashback earned parses as credit tagged with cashback category`() {
        val r = parser.parse(
            sms(
                "You earned AED 1.00! You got cashback with Tabby+. Your cashback will be processed after next statement is paid.",
                sender = "com.tabby.customer",
            )
        )
        assertNotNull(r)
        assertEquals(BigDecimal("1.00"), r!!.amount)
        assertEquals("AED", r.currencyCode)
        assertEquals(TransactionDirection.CREDIT, r.direction)
        assertEquals(TransactionCategory.CASHBACK_EARNED, r.category)
    }

    @Test
    fun `tabby cashback earned - decimal amount`() {
        val r = parser.parse(
            sms(
                "You earned AED 2.23! You got cashback with Tabby+. Your cashback will be processed after next statement is paid.",
                sender = "com.tabby.customer",
            )
        )
        assertNotNull(r)
        assertEquals(BigDecimal("2.23"), r!!.amount)
        assertEquals(TransactionCategory.CASHBACK_EARNED, r.category)
    }

    @Test
    fun `tabby cashback earned - larger amount`() {
        val r = parser.parse(
            sms(
                "You earned AED 77.65! You got cashback with Tabby+. Your cashback will be processed after next statement is paid.",
                sender = "com.tabby.customer",
            )
        )
        assertNotNull(r)
        assertEquals(BigDecimal("77.65"), r!!.amount)
        assertEquals(TransactionCategory.CASHBACK_EARNED, r.category)
    }

    @Test
    fun `ordinary transactions default to NORMAL category`() {
        val r = parser.parse(sms("You spent AED 250.75 at CARREFOUR DUBAI. Avl bal AED 1,200"))
        assertNotNull(r)
        assertEquals(TransactionCategory.NORMAL, r!!.category)
    }

    // --- Transaction adjustments / partial refunds ---

    @Test
    fun `tabby transaction adjusted decrease parses as refund credit`() {
        // The screenshot: title + body concatenated by the parser.
        val r = parser.parse(
            CapturedMessage(
                source = TransactionSource.PUSH_NOTIFICATION,
                sender = "com.tabby.customer",
                title = "Transaction adjusted",
                body = "Your CAREEM RIDE purchase was decreased by AED 5.58",
                timestampMillis = 1_700_000_000_000,
            )
        )
        assertNotNull(r)
        assertEquals(BigDecimal("5.58"), r!!.amount)
        assertEquals("AED", r.currencyCode)
        // A decrease is money returned — a CREDIT, never a fresh spend.
        assertEquals(TransactionDirection.CREDIT, r.direction)
        assertEquals("CAREEM RIDE", r.merchant)
    }

    @Test
    fun `transaction adjusted increase parses as extra debit`() {
        val r = parser.parse(
            sms("Your NOON purchase was increased by AED 12.00", sender = "com.tabby.customer")
        )
        assertNotNull(r)
        assertEquals(BigDecimal("12.00"), r!!.amount)
        assertEquals("AED", r.currencyCode)
        assertEquals(TransactionDirection.DEBIT, r.direction)
        assertEquals("NOON", r.merchant)
    }

    // --- Credit-card statement payment landing on the card ---

    @Test
    fun `card payment credited message parses as a credit, not a bogus debit`() {
        // "payment of" alone is a DEBIT keyword and "credited" isn't one of
        // GenericExtractors' direction-override words, so without the
        // dedicated builtin.en.transfer rule this mis-parses as a second
        // debit of the same amount as the real funding-account debit.
        val r = parser.parse(
            sms("Dear Customer, your payment of AED2700.00 on 7/20/2026 for card ending with *392 has been credited. Thank you")
        )
        assertNotNull(r)
        assertEquals(BigDecimal("2700.00"), r!!.amount)
        assertEquals("AED", r.currencyCode)
        assertEquals(TransactionDirection.CREDIT, r.direction)
        assertEquals("builtin.en.transfer.card-payment-credit", r.matchedRuleName)
        assertEquals("392", r.accountNumberSuffix)
    }

    @Test
    fun `the funding-account debit side of a card payment still parses as an ordinary debit`() {
        // Regression guard: the new transfer rule must not affect this
        // message's parsing -- it's an everyday debit, indistinguishable
        // from any other, and TransferMatcher (not the parser) is what
        // later recognizes it belongs with the credit above.
        val r = parser.parse(
            sms("Dear Customer, AED 2700.00 was debited from your account *541. Your available account balance is AED 7782.65")
        )
        assertNotNull(r)
        assertEquals(TransactionDirection.DEBIT, r!!.direction)
        assertEquals("541", r.accountNumberSuffix)
        assertTrue(r.matchedRuleName.startsWith("builtin.en.debit."))
    }

    @Test
    fun `an ordinary payment-of purchase is not mistaken for a card-payment credit`() {
        val r = parser.parse(sms("Payment of AED 250.00 at CARREFOUR was made from your account *208"))
        assertNotNull(r)
        assertEquals(TransactionDirection.DEBIT, r!!.direction)
        assertNotEquals("builtin.en.transfer.card-payment-credit", r.matchedRuleName)
    }

    // --- Kah-ching (KAST) purchases with a trailing cashback line ---

    private fun kahChing(body: String) = CapturedMessage(
        source = TransactionSource.PUSH_NOTIFICATION,
        sender = "money.kast.app",
        title = "Kah-ching 🤑",
        body = body,
        timestampMillis = 1_700_000_000_000,
    )

    @Test
    fun `kah-ching purchase captures purchase amount not cashback - regression`() {
        // Regression: the generic keyword-first rule skipped over the merchant
        // and grabbed the $0.42 cashback as the amount instead of $31.42.
        val r = parser.parse(
            kahChing("\$31.42 spent at VOLTIC ELECTRIC VEHICL\n\$0.42 cashback: 1.5% CASH")
        )
        assertNotNull(r)
        assertEquals(BigDecimal("31.42"), r!!.amount)
        assertEquals("USD", r.currencyCode)
        assertEquals(TransactionDirection.DEBIT, r.direction)
        assertEquals("VOLTIC ELECTRIC VEHICL", r.merchant)
    }

    @Test
    fun `kah-ching purchase with phone number after merchant - regression`() {
        // Same bug, second shape: extra ", 800 82229" between the merchant and
        // the cashback line. Amount must be 9.63, not the 0.14 cashback.
        val r = parser.parse(
            kahChing("\$9.63 spent at Tabby, 800 82229\n\$0.14 cashback: 1.5% CASH")
        )
        assertNotNull(r)
        assertEquals(BigDecimal("9.63"), r!!.amount)
        assertEquals("USD", r.currencyCode)
        assertEquals(TransactionDirection.DEBIT, r.direction)
        assertEquals("Tabby", r.merchant)
    }

    // Regression: real UAE card SMS "Trx. of AED68.00 on your card ending *392
    // at MCDONALDS-10010, UAE is Approved. Avl. card bal is 21450.30. Trx Date:
    // 17/07/26 13:35" carried no spend keyword, no signature and an unregistered
    // card ending, so it was silently dropped. The "Trx. of … is Approved" rule
    // now captures it: amount from right after "Trx. of" (not the trailing card
    // balance), plus the merchant and the "*392" ending.
    @Test
    fun `captures keyword-less Trx of Approved card spend`() {
        val r = parser.parse(
            sms(
                "Trx. of AED68.00 on your card ending *392 at MCDONALDS-10010, " +
                    "UAE is Approved. Avl. card bal is 21450.30. Trx Date: 17/07/26 13:35"
            )
        )
        assertNotNull(r)
        assertEquals(0, BigDecimal("68.00").compareTo(r!!.amount))
        assertEquals("AED", r.currencyCode)
        assertEquals(TransactionDirection.DEBIT, r.direction)
        assertEquals("MCDONALDS-10010", r.merchant)
        assertEquals("392", r.accountNumberSuffix)
    }

    @Test
    fun `captures Trx of Approved fuel spend with multi-word merchant`() {
        val r = parser.parse(
            sms(
                "Trx. of AED184.35 on your card ending *392 at ADNOC SAMPLE ROAD 410, " +
                    "UAE is Approved. Avl. card bal is 21518.30. Trx Date: 17/07/26 13:23"
            )
        )
        assertNotNull(r)
        assertEquals(0, BigDecimal("184.35").compareTo(r!!.amount))
        assertEquals("AED", r.currencyCode)
        assertEquals(TransactionDirection.DEBIT, r.direction)
        assertEquals("ADNOC SAMPLE ROAD 410", r.merchant)
        assertEquals("392", r.accountNumberSuffix)
    }

    @Test
    fun `rule compiler rejects invalid patterns`() {
        assertNull(RuleCompiler.compile(ParsingRule(name = "bad", pattern = "([", direction = TransactionDirection.DEBIT)))
        assertNull(RuleCompiler.compile(ParsingRule(name = "no-amount", pattern = "spent \\d+", direction = TransactionDirection.DEBIT)))
        assertNotNull(RuleCompiler.validate("(["))
        assertNotNull(RuleCompiler.validate("no amount group"))
        assertNull(RuleCompiler.validate("paid (?<amount>\\d+)"))
    }

    @Test
    fun `arabic debits worded on your account are money out`() {
        listOf(
            "تم خصم مبلغ AED100.00 على حسابك رقم XXX520001" to "100.00",
            "تمت عملية Dr بمبلغ AED1430.62 على حسابك رقم XXX520001 بنجاح" to "1430.62",
        ).forEach { (body, amount) ->
            val r = parser.parse(sms(body))
            assertNotNull(body, r)
            assertEquals(body, BigDecimal(amount), r!!.amount)
            assertEquals(body, TransactionDirection.DEBIT, r.direction)
            assertEquals(body, "XXX520001", r.accountNumberSuffix)
        }
    }

    @Test
    fun `arabic credits on and to your account stay money in`() {
        listOf(
            "تم إيداع مبلغ AED100.00 على حسابك رقم XXX520001" to "100.00",
            "تم استرداد عملية شراء بمبلغ AED100.00 على حسابك رقم XXX520001" to "100.00",
            "تم دفع راتبك AED48720.00 إلى حسابك رقم XXX520001" to "48720.00",
        ).forEach { (body, amount) ->
            val r = parser.parse(sms(body))
            assertNotNull(body, r)
            assertEquals(body, BigDecimal(amount), r!!.amount)
            assertEquals(body, TransactionDirection.CREDIT, r.direction)
            assertEquals(body, "XXX520001", r.accountNumberSuffix)
            assertEquals(body, "builtin.ar.transfer.in", r.matchedRuleName)
        }
    }
}

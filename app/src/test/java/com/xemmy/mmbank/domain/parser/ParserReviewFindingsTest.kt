package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regressions from the whole-codebase review: parser findings 2, 3 and 4. */
class ParserReviewFindingsTest {

    private val parser = TransactionParser(BuiltInRules.all, fallbackCurrency = "AED")

    private fun parse(body: String) = parser.parse(
        CapturedMessage(TransactionSource.SMS, "BANK", null, body, 1_700_000_000_000),
    )

    // --- Finding 2: non-transactions and mis-signed card messages ---

    @Test fun `blocked card notice is not a transaction`() {
        assertNull(parse("Your Debit Card ending 1234 has been blocked"))
    }

    @Test fun `credit card transaction is spend not income`() {
        val r = parse("Your Credit Card ending 1234: transaction AED 75.00 at SPINNEYS")
        assertNotNull(r)
        assertEquals(TransactionDirection.DEBIT, r!!.direction)
        assertEquals(BigDecimal("75.00"), r.amount)
        assertEquals("AED", r.currencyCode)
        assertEquals("SPINNEYS", r.merchant)
    }

    @Test fun `credited transaction wording stays a credit`() {
        val r = parse("Transaction: AED 500.00 credited to your account")
        // Whatever rule reads it, it must never be turned into spend by the transaction rule.
        if (r != null) assertTrue(r.matchedRuleName != "builtin.en.debit.transaction")
    }

    @Test fun `otp message is not a transaction`() {
        assertNull(parse("Your OTP is 123456 for AED 100.00 purchase at SHOP. Do not share it."))
    }

    @Test fun `declined purchase is not a transaction`() {
        assertNull(parse("Your purchase of AED 50.00 at SHOP was declined"))
    }

    @Test fun `card ending is never read as the amount`() {
        assertNull(parse("Debit card ending 1234 was used"))
    }

    // --- Finding 3: debit flipped to credit ---

    @Test fun `will be received by beneficiary does not flip a debit`() {
        val r = parse("AED 5,000.00 has been debited from your account. Funds will be received by the beneficiary")
        assertNotNull(r)
        assertEquals(TransactionDirection.DEBIT, r!!.direction)
        assertEquals(BigDecimal("5000.00"), r.amount)
    }

    @Test fun `direction override ignores future received wording`() {
        assertEquals(
            TransactionDirection.DEBIT,
            GenericExtractors.detectDirectionOverride("AED 50 debited. Funds will be received by the beneficiary"),
        )
        assertEquals(
            TransactionDirection.CREDIT,
            GenericExtractors.detectDirectionOverride("You have received AED 50"),
        )
    }

    // --- Finding 4: unknown currency stored as the default ---

    @Test fun `known extra currency is kept`() {
        val r = parse("You spent THB 1,500.00 at BANGKOK SHOP")
        assertNotNull(r)
        assertEquals("THB", r!!.currencyCode)
        assertEquals(BigDecimal("1500.00"), r.amount)
    }

    @Test fun `dhs maps to AED`() {
        assertEquals("AED", CurrencyNormalizer.normalize("Dhs"))
        assertEquals("AED", parse("You spent Dhs 40.00 at SHOP")?.currencyCode)
    }

    @Test fun `unrecognised currency code is not stored as the default`() {
        assertNull(parse("You spent XYZ 1,500.00 at SHOP"))
    }

    // --- "Credit Card" / "Cr Limit" / "Debit Card" name a product, not a direction (0.140.1) ---

    @Test fun `spend on a credit card is the spend, not the remaining limit`() {
        val r = parse("AED 75.00 spent on your Credit Card. Avl Cr Limit: AED 9,925.00")
        assertNotNull(r)
        assertEquals(TransactionDirection.DEBIT, r!!.direction)
        assertEquals(BigDecimal("75.00"), r.amount)
        assertEquals("AED", r.currencyCode)
    }

    @Test fun `card payment debit is the payment, not the balance`() {
        val r = parse("AED 3,600.00 debited from your account *963 towards Credit Card payment. Avl Bal AED 5,000.00")
        assertNotNull(r)
        assertEquals(TransactionDirection.DEBIT, r!!.direction)
        assertEquals(BigDecimal("3600.00"), r.amount)
        assertEquals("963", r.accountNumberSuffix)
    }

    @Test fun `credit to a debit card is the credit, not the balance`() {
        val r = parse("AED 120.00 credited to your Debit Card *1234. Avl Bal AED 3,450.00")
        assertNotNull(r)
        assertEquals(TransactionDirection.CREDIT, r!!.direction)
        assertEquals(BigDecimal("120.00"), r.amount)
    }

    @Test fun `a debit card message with no other verb still parses as before`() {
        val r = parse("Debit card transaction of AED 50.00 at CARREFOUR")
        assertNotNull(r)
        assertEquals(TransactionDirection.DEBIT, r!!.direction)
        assertEquals(BigDecimal("50.00"), r.amount)
    }

    // --- Non-bank notifications read by the no-currency fallback rules (0.140.1) ---

    @Test fun `an order number is not a credit`() {
        assertNull(parse("We received your order #78402!"))
        assertNull(parse("We received your order 78402, thank you"))
        assertNull(parse("Payment received for invoice no. 5521"))
    }

    @Test fun `a clock time is not an amount`() {
        assertNull(parse("Reminder: appointment with Dr. Ali at 4:30 PM"))
        assertNull(parse("Dr Sara confirmed your visit at 9 am"))
    }

    @Test fun `a plain no-currency spend still parses`() {
        val r = parse("You spent 45.50 at SHOP")
        assertNotNull(r)
        assertEquals(BigDecimal("45.50"), r!!.amount)
        assertEquals("AED", r.currencyCode)
    }

    // --- ParseGuards ---

    @Test fun `guards detect identifiers and unknown codes`() {
        val t1 = "card ending 1234"
        assertTrue(ParseGuards.isIdentifierAmount(t1, 12..15))
        val t2 = "spent 1234 at shop"
        assertFalse(ParseGuards.isIdentifierAmount(t2, 6..9))
        val t3 = "XYZ 1500"
        assertTrue(ParseGuards.hasUnrecognisedCurrencyBefore(t3, 4..7))
        assertFalse(ParseGuards.hasUnrecognisedCurrencyBefore("spent 1500", 6..9))
        assertTrue(ParseGuards.isNonTransaction("Purchase DECLINED"))
        assertFalse(ParseGuards.isNonTransaction("You spent AED 5 at shop"))
    }

    // --- The balance after the verb is not the amount ---

    @Test fun `the amount before the verb wins over a short balance after it`() {
        listOf(
            Triple("AED 50.00 debited from A/C 1234. Bal AED 900.00", "50.00", TransactionDirection.DEBIT),
            Triple("AED 50.00 was debited from your account. Avl Bal AED 5,000.00", "50.00", TransactionDirection.DEBIT),
            Triple("AED 500.00 withdrawn. Available balance AED 2,000.00", "500.00", TransactionDirection.DEBIT),
            Triple("AED 45.00 spent at CARREFOUR. Bal AED 900.00", "45.00", TransactionDirection.DEBIT),
            Triple("AED 50.00 was credited to your account. Avl Bal AED 5,000.00", "50.00", TransactionDirection.CREDIT),
        ).forEach { (body, amount, direction) ->
            val r = parse(body)
            assertNotNull(body, r)
            assertEquals(body, BigDecimal(amount), r!!.amount)
            assertEquals(body, direction, r.direction)
            assertEquals(body, "AED", r.currencyCode)
        }
    }

    @Test fun `arabic balance after the verb is not the amount`() {
        listOf(
            Triple("تم خصم AED 100.00 من حسابك. الرصيد 500.00 درهم", "100.00", TransactionDirection.DEBIT),
            Triple("مبلغ 100.00 درهم تم خصمه من حسابك. الرصيد 500.00 درهم", "100.00", TransactionDirection.DEBIT),
            Triple("AED 100.00 تم إيداعه في حسابك. الرصيد AED 500.00", "100.00", TransactionDirection.CREDIT),
        ).forEach { (body, amount, direction) ->
            val r = parse(body)
            assertNotNull(body, r)
            assertEquals(body, BigDecimal(amount), r!!.amount)
            assertEquals(body, direction, r.direction)
            assertEquals(body, "AED", r.currencyCode)
        }
    }

    @Test fun `arabic discounts and future deductions are not payments`() {
        assertNull(parse("احصل على 100 درهم خصم عند شراء أي منتج"))
        assertNull(parse("قسط بقيمة AED 500 سيتم خصمه غدا"))
    }

    @Test fun `an amount introduced by the balance it came from still parses`() {
        val r = parse("You were debited from your available balance AED 50.00")
        assertNotNull(r)
        assertEquals(BigDecimal("50.00"), r!!.amount)
        assertEquals(TransactionDirection.DEBIT, r.direction)
    }

    @Test fun `a currency code inside a shop name is not a currency`() {
        val r = parse("AED 45.00 spent at THE PASTRY 101")
        assertNotNull(r)
        assertEquals(BigDecimal("45.00"), r!!.amount)
        assertEquals("AED", r.currencyCode)
        // A symbol may still follow letters.
        assertEquals("USD", parse("US$50 spent at SHOP")?.currencyCode)
    }

    // --- Arabic declined purchases ---

    @Test fun `arabic declined purchases are not transactions`() {
        listOf(
            "تم رفض عملية الشراء بمبلغ 50.00 درهم لعدم كفاية الرصيد",
            "فشلت عملية شراء بمبلغ 50.00 درهم",
            "لم تتم عملية الشراء بمبلغ 50.00 درهم",
            "رصيدك غير كاف لإتمام عملية شراء بمبلغ 50.00 درهم",
        ).forEach { assertNull(it, parse(it)) }
    }

    @Test fun `an arabic purchase with a fraud or fee footer still parses`() {
        listOf(
            "تم شراء بمبلغ 50.00 درهم في كارفور. إذا لم تتم العملية من قبلك اتصل بنا",
            "تم شراء بمبلغ 50.00 درهم في كارفور. إذا كانت العملية لم تتم من قبلك اتصل بنا",
            "تم شراء بمبلغ 50.00 درهم في كارفور. لم يتم خصم أي رسوم إضافية",
        ).forEach {
            val r = parse(it)
            assertNotNull(it, r)
            assertEquals(it, BigDecimal("50.00"), r!!.amount)
            assertEquals(it, TransactionDirection.DEBIT, r.direction)
        }
    }

    // --- A bank's safety footer is not a one-time code ---

    @Test fun `a purchase with a never-share-your-OTP footer still parses`() {
        listOf(
            "AED 50.00 debited from A/C 1234. Bal AED 900.00. Never share your OTP with anyone." to "50.00",
            "AED 45.00 spent at CARREFOUR. Bal AED 900.00. Do not share your OTP, PIN or CVV with anyone." to "45.00",
            "تم شراء بمبلغ 50.00 درهم في كارفور. لا تشارك رمز التحقق مع أي شخص" to "50.00",
            "Trx. of AED68.00 on your card ending *876 at MCDONALDS-54176, UAE is Approved. Avl. card bal is " +
                "17296.72. Trx Date: 17/07/26 13:35. Never share your OTP or PIN with anyone." to "68.00",
        ).forEach { (body, amount) ->
            val r = parse(body)
            assertNotNull(body, r)
            assertEquals(body, BigDecimal(amount), r!!.amount)
            assertEquals(body, TransactionDirection.DEBIT, r.direction)
        }
    }

    @Test fun `a one-time code with a safety footer is still skipped`() {
        listOf(
            "482913 is your code for AED 250.00 at NOON. Never share your OTP with anyone.",
            "Use 482913 to approve AED 250.00 at NOON. Never share your OTP with anyone.",
            "AED 250.00 will be debited at NOON. Never share your OTP with anyone.",
            "Payment of AED 250.00 failed. Do not share your OTP with anyone.",
        ).forEach { assertNull(it, parse(it)) }
    }

    @Test fun `a safety footer is set aside only when what is left shows money that moved`() {
        listOf(
            "AED 120.00 spent on card ending 1234 at CARREFOUR. Avl limit AED 5,000.00. Never share your OTP with anyone.",
            "Your Cr.Card XXX1234 was used for AED45.00 on 21/12/2026 10:15:32 at CARREFOUR,AE. " +
                "Avl.Cr.limit is AED 12345.67. Never share your card details, OTP or PIN with anyone.",
            "AED 50.00 debited from A/C 1234. Bal AED 900.00. ADCB will never ask for your OTP or PIN.",
            "تم خصم 100.00 درهم من حسابك. الرصيد 500.00 درهم. لن يطلب منك البنك رمز التحقق أو كلمة المرور",
            "AED 120.00 spent at NOON. Beware of fraudsters asking for your OTP.",
            "You spent AED 32.95 at CARREFOUR. Don’t share your OTP or PIN with anyone!",
            "Trx. of AED 50.00 at CARREFOUR is Approved. Keep your OTP and PIN safe.",
            "AED 45.00 spent at CARREFOUR. Never share your OTP with anyone, call 800 2232 if in doubt",
            "تم خصم 100 درهم من حسابك، لا تشارك رمز التحقق مع أي شخص، للاستفسار اتصل 800",
            "AED 45.00 spent at CARREFOUR. Bank does not ask for your OTP.",
            "AED 45.00 spent at CARREFOUR. ADCB won't ask for your PIN.",
        ).forEach { assertFalse(it, ParseGuards.isNonTransaction(it)) }
        listOf(
            // What is left still hands over a code, failed, or shows nothing that moved.
            "482913 for AED 350.00 at NOON on card ending 4543. Never share your OTP with anyone.",
            "Purchase of AED 45.00 at NOON declined. Never share your OTP with anyone.",
            "Your card ending 1234 has been blocked. Never share your PIN with anyone.",
            "Your OTP for AED 250 at NOON is 482913. Keep your OTP safe.",
            "Enter 482913 to confirm AED 250.00 at NOON. Never share your OTP.",
            "Purchase of AED 45.00 at CARREFOUR with card ending 1234. Never share your OTP.",
            // "Do not share this / the OTP" points at the code in the message: not a footer.
            "Do not share this OTP with anyone. AED 250.00 at NOON, avl limit AED 5,000.00",
            "Do not share the OTP 482913 for AED 250 at NOON.",
            // No footer at all: the plain word check, as before.
            "Your OTP code is 482913. Do not share it.",
            "رمز التحقق لعملية شراء بقيمة 250 درهم هو 482913",
        ).forEach { assertTrue(it, ParseGuards.isNonTransaction(it)) }
    }

    // --- "Payment is due" reminders ---

    @Test fun `a payment still due is not a payment made`() {
        val own = TransactionParser(BuiltInRules.all, fallbackCurrency = "AED", trustedCardEndings = setOf("4543"))
        listOf(
            "Your credit card payment of AED 500.00 is due on 10-DEC-2026",
            "Your EMI payment of AED 900.00 is due on 10-DEC-2026",
            "Payment of 500.00 AED is due on 10 Dec",
            "Payment of AED 500.00 for your card ending 4543 is due on 10-DEC-2026",
            "AED 500.00 will be debited on 10 Dec from your account",
            "دفعة بقيمة 500 درهم مستحقة بتاريخ 10/12",
        ).forEach {
            assertNull(it, parse(it))
            assertNull(it, own.parse(CapturedMessage(TransactionSource.SMS, "BANK", null, it, 1_700_000_000_000)))
        }
    }

    @Test fun `a real payment with due or charge wording still parses`() {
        listOf(
            "You paid AED 500.00 at SHOP. Your next payment is due on 10 Dec" to "500.00",
            "You paid AED 500.00 for your card and the next payment is due on 10 Dec" to "500.00",
            "You paid AED 500.00 due on 10 Dec" to "500.00",
            "You spent AED 45.00 at SHOP. Interest will be charged on overdue amounts" to "45.00",
            "AED 100.00 debited from your savings account. Upcoming: payment of AED 500.00 is due on 10 Dec" to "100.00",
            "AED 100.00 debited. Next payment of AED 500.00 is due on 10 Dec" to "100.00",
            "تم دفع المبلغ المستحق 500.00 درهم بنجاح" to "500.00",
            "تم دفع قسط بقيمة 500 درهم مستحق بتاريخ 10/12" to "500",
            "تم دفع 500 درهم مستحقات الكهرباء" to "500",
        ).forEach { (body, amount) ->
            val r = parse(body)
            assertNotNull(body, r)
            assertEquals(body, BigDecimal(amount), r!!.amount)
            assertEquals(body, TransactionDirection.DEBIT, r.direction)
        }
    }
}

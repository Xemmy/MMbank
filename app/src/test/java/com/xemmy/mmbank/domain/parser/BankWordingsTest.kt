package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.ParsedTransaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionDirection.CREDIT
import com.xemmy.mmbank.domain.model.TransactionDirection.DEBIT
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The ways banks word a payment, a refund, a reminder and an advert, each read end to end. */
class BankWordingsTest {

    private val parser = TransactionParser(BuiltInRules.all, "AED")
    private fun parse(body: String, title: String? = null): ParsedTransaction? =
        parser.parse(CapturedMessage(TransactionSource.SMS, "MYBANK", title, body, 0L))

    private fun check(
        body: String,
        direction: TransactionDirection,
        amount: String,
        shop: String? = null,
        ending: String? = null,
        balance: String? = null,
        currency: String = "AED",
    ) {
        val r = parse(body)
        assertNotNull("not read: $body", r)
        assertEquals(body, direction, r!!.direction)
        assertEquals("$body: ${r.amount}", 0, BigDecimal(amount).compareTo(r.amount))
        assertEquals(body, currency, r.currencyCode)
        assertEquals(body, shop, r.merchant)
        assertEquals(body, ending, r.accountNumberSuffix?.trimStart('X'))
        assertEquals("$body: ${r.reportedBalance}", 0, (balance ?: "0").toBigDecimal().compareTo(r.reportedBalance ?: BigDecimal.ZERO))
    }

    private fun notRead(vararg bodies: String) = bodies.forEach { assertNull("read as a payment: $it -> ${parse(it)}", parse(it)) }

    @Test fun `deducted is money out`() {
        check("AED 105.00 deducted from your wallet for Salik", DEBIT, "105")
        check("Your account XXX0001 was deducted AED 50.00", DEBIT, "50", ending = "0001")
        check("AED 1,000.00 has been deducted from your account 0015-123456-001 as payment to your Card", DEBIT, "1000", ending = "0015123456001")
    }

    @Test fun `a card that was used names its shop, its ending and what is left`() {
        check(
            "Your card ending 1234 was used for AED 75.50 at CARREFOUR MOE on 24/12/2026. Available limit AED 9,200.00",
            DEBIT, "75.50", "CARREFOUR MOE", "1234", "9200",
        )
        // The account the card draws from is the one the balance belongs to.
        check(
            "Your Debit Card XXX1234 linked to acc. XXX810001 was used for AED 50.00 on Dec 24 2026 1:42PM at SHAWARMA HOUSE,AE. Avl Bal AED 450.00.",
            DEBIT, "50", "SHAWARMA HOUSE", "810001", "450",
        )
        notRead("Your card can be used for AED 500 or more at any shop")
    }

    @Test fun `a purchase printed as a block of lines keeps its shop and card`() {
        check(
            "Debit Card Purchase\nCard No 4321XXXXXXXX1234\nAED 88.00\nLULU HYPERMARKET ABU DHABI ARE\n24/12/26 14:05\nAvailable Balance AED 8,912.00",
            DEBIT, "88", "LULU HYPERMARKET ABU DHABI ARE", "1234", "8912",
        )
        check(
            "Inward Remittance\nCredit\nAccount XXXX0002\nAED 1,000.00\nValue Date 24/12/26\nAvailable Balance AED 9,412.00",
            CREDIT, "1000", ending = "0002", balance = "9412",
        )
    }

    @Test fun `a cheque and a loan instalment are named`() {
        check("Cheque No. 000123 for AED 5,000.00 has been cleared from your account XXX0001.", DEBIT, "5000", "Cheque", "0001")
        check(
            "Your cheque no 000124 of AED 2,500.00 has been debited from your account no. XXX0001. Avl. Bal. AED 1,200.00",
            DEBIT, "2500", "Cheque", "0001", "1200",
        )
        check("Your loan instalment of AED 1,250.00 has been debited from your account XXX0001", DEBIT, "1250", "Loan payment", "0001")
        check(
            "AED 1,850.00 has been deducted from your account no. XXX0001 towards your personal loan installment. Avl Bal AED 3,000.00",
            DEBIT, "1850", "Loan payment", "0001", "3000",
        )
        notRead("Your cheque no 000124 of AED 2,500.00 has been returned unpaid")
    }

    @Test fun `money sent and money that was sent to you`() {
        check("You have sent AED 50.00 to MOHAMED", DEBIT, "50", "MOHAMED")
        check("You sent AED 50.00 to Sara for lunch", DEBIT, "50", "Sara")
        check("AED 250.00 has been sent to AHMED ALI", DEBIT, "250", "AHMED ALI")
        check("AED 250.00 has been sent to you by AHMED for lunch", CREDIT, "250", "AHMED")
        check("AHMED ALI sent you AED 50.00", CREDIT, "50", "AHMED ALI")
        check("We have sent you AED 50.00", CREDIT, "50")
        assertEquals("Ahmed", parse("Ahmed sent you AED 50.00", title = "Careem Pay")!!.merchant)
        notRead(
            "We've sent you AED 20 voucher",
            "Ahmed Ali requested AED 50.00 from you",
            // A bank sends this next to its own "debited from your account": it would count twice.
            "Your transfer of AED 500.00 to ALI was successful",
        )
    }

    @Test fun `money in names who paid`() {
        check("You've received AED 75.00 from Sara Khan", CREDIT, "75", "Sara Khan")
        check("AED 1,200.00 received from ACME TRADING LLC in your account XXX0001", CREDIT, "1200", "ACME TRADING LLC", "0001")
        check("Your account XXX0001 has been credited with AED 5,000.00 from ACME TRADING LLC on 24/12/2026", CREDIT, "5000", "ACME TRADING LLC", "0001")
        check("AED 90.00 credited to your account XXX0001 from account XXX0002", CREDIT, "90", ending = "0001")
        check("You have received AED 100.00 from your friend", CREDIT, "100")
    }

    @Test fun `a purchase that came back is money in`() {
        check("Your purchase of AED 99.00 at NOON has been refunded to your card ending 1234", CREDIT, "99", "NOON", "1234")
        check(
            "The transaction of AED 120.00 at IKEA on your card ending 1234 was reversed. Available limit AED 5,000.00",
            CREDIT, "120", "IKEA", "1234", "5000",
        )
        check("Reversal of AED 45.00 at CAREEM on your card ending 1234", CREDIT, "45", "CAREEM", "1234")
        check("AED 45.00 reversed to your card ending 1234", CREDIT, "45", ending = "1234")
    }

    @Test fun `what did not happen, or not yet, is not recorded`() = notRead(
        "Your purchase of AED 99.00 at NOON.COM was cancelled",
        "Your card ending 1234 was not charged AED 50.00",
        "Your refund of AED 45.00 has been initiated and will reflect in 5 days",
        "Your card ending 1234 will be debited with AED 50.00 on 28 Dec for NETFLIX",
        "Reminder: AED 1,850.00 will be deducted from your account on 01/01/2027 for your loan installment.",
        "Your subscription renews on 28 Dec, you will be charged AED 39.00",
    )

    @Test fun `a credit card payment that arrived is money in`() {
        check("Your payment of AED 2,000.00 towards your Credit Card ending 1234 has been received", CREDIT, "2000", ending = "1234")
        check("Thank you for your payment of AED 2,000.00 to your credit card *1234", CREDIT, "2000", ending = "1234")
        // Paying a shop with the card is not that.
        check("Thank you for your payment of AED 50.00 using your card ending 1234", DEBIT, "50", ending = "1234")
    }

    @Test fun `a limit or a balance is never the payment`() {
        notRead(
            "Your credit limit has been increased to AED 20,000",
            "Your credit card limit was increased by AED 5,000. New limit is AED 20,000",
            "Your available credit is AED 450.00",
            "Your account XXX0001 has been credited. Available balance AED 5,000.00",
        )
        check("AED 50.00 spent at ZARA. Available credit is AED 450.00", DEBIT, "50", "ZARA", balance = "450")
    }

    @Test fun `an advert is not a payment`() = notRead(
        "Get 20% off on a minimum purchase of AED 100 at Namshi. Use code WOW",
        "Get 5% cashback on every AED 100 spent this weekend",
        "Get up to AED 500 cashback when you spend AED 2,000 this month",
        "Deposit AED 10,000 to your account and win a car",
        "Get AED 200 credit when you refer a friend",
        "Free delivery on orders over AED 50 when paid online",
        "Get a personal loan of up to AED 500,000 credited in 24 hours",
        "Shop for AED 300 and get a refund of AED 30",
        "احصل على خصم 50 درهم على طلبك الأول",
        "خصم حتى 200 درهم عند الشراء من نون",
        "استرداد نقدي 5% على كل 100 درهم تنفقها ببطاقتك",
    )

    @Test fun `a payment with an advert around it is still read`() {
        check("You spent AED 45.00 at NOON with card 1234. Get 10% off on orders over AED 200", DEBIT, "45", "NOON", "1234")
        check("Get 5% cashback on every AED 100. Your card 1234 was charged AED 88.00 at LULU.", DEBIT, "88", "LULU", "1234")
        check("You received AED 500.00 from Sara Khan. Send more than AED 1,000 and win a car!", CREDIT, "500", "Sara Khan")
        check("Your card ending 1234 was charged AED 250.00 at EMIRATES. Earn 2 miles for every AED 10", DEBIT, "250", "EMIRATES", "1234")
    }

    @Test fun `a real payment in an advert's or a reminder's words is still read`() {
        check("The minimum amount of AED 100.00 was debited from your account XXX0001", DEBIT, "100", ending = "0001")
        check("Fee of AED 26.25 has been charged as your balance is below AED 3,000", DEBIT, "26.25")
        check("You were charged AED 39.00 and your subscription has been cancelled", DEBIT, "39")
        check("Refund of AED 45.00 has been credited to your card ending 1234 and will reflect in your next statement", CREDIT, "45", ending = "1234")
        check("AED 88.00 was charged on your card ending 1234 at LULU, if you did not make this transaction call us", DEBIT, "88", "LULU", "1234")
        check("AED 50.00 was debited from your account XXX0001. Your next payment will be debited on 28 Jan", DEBIT, "50", ending = "0001")
        check("You paid AED 25.00 to NOON. Enjoy your order!", DEBIT, "25", "NOON")
        check("AED 45.00 spent at SAVE MART with card 1234", DEBIT, "45", "SAVE MART", "1234")
        check("Your transfer fee of AED 1.05 was deducted from your account XXX0001", DEBIT, "1.05", ending = "0001")
    }

    @Test fun `a date is never the amount`() {
        notRead(
            "Your payment was received on 24/12/2026",
            "Your card was charged on 24 Dec 2026",
            "Payment received on 3rd January. Thank you",
            "Your account was debited on Dec 24 2026 at 10:15",
            "Salary credited 24-DEC-2026",
            "purchase on 12.06.2025",
            "purchase on 12-06-2025",
        )
        check("You spent 50 at MARCHE", DEBIT, "50", "MARCHE")
        check("You paid 120.50 to MAYA", DEBIT, "120.50", "MAYA")
        check("paid 75 on 24/12/2026", DEBIT, "75")
    }

    @Test fun `an amount in millions is not read as its first digits`() = notRead(
        "Your loan of AED 5M has been credited",
        "Bank profit of AED 2 million was received this year",
    )

    @Test fun `a word written right against the amount does not cut it short`() {
        check("AED 100.50has been debited from your account XXX0001", DEBIT, "100.50", ending = "0001")
        check("AED 100.50من حسابك XXX0001 تم خصم", DEBIT, "100.50", ending = "0001")
        check("تم خصم AED1,000.50من بطاقتك 1234 لدى كارفور", DEBIT, "1000.50", "كارفور", "1234")
        check("تم خصم 75.50 درهم من بطاقتك المنتهية بـ1234لدى كارفور", DEBIT, "75.50", "كارفور", "1234")
    }

    @Test fun `characters nobody sees do not hide a payment or a code`() {
        check("AED\u200b 50.00 deb\u200bited from your account XXX0001", DEBIT, "50", ending = "0001")
        notRead("482913 is your OTP\u200b for AED 250.00 at NOON")
    }

    @Test fun `each figure keeps its own currency`() {
        check("You spent 50 USD 183.65 AED at STEAM", DEBIT, "50", "STEAM", currency = "USD")
        check("Your card 4321XXXX1234 was charged 24/12/2026 AED 88.00 at LULU", DEBIT, "88", "LULU", "1234")
    }

    @Test fun `Arabic shops lose their tail and the card is read`() {
        check("تم شراء بمبلغ 45.00 درهم لدى طلبات باستخدام بطاقتك 1234 الرصيد المتاح 900.00 درهم", DEBIT, "45", "طلبات", "1234", "900")
        check("شراء بقيمة 33.00 درهم من لولو ببطاقة *1234", DEBIT, "33", "لولو", "1234")
        check("تم إيداع راتبك بمبلغ 12,000.00 درهم في حسابك XXX0001", CREDIT, "12000", ending = "0001")
    }
}

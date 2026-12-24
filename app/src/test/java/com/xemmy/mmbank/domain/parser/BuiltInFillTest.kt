package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.intelligence.BillDetector
import com.xemmy.mmbank.domain.ledger.CaptureDedupPolicy
import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BuiltInFillTest {

    private val parser = TransactionParser(BuiltInRules.all, "AED")
    private fun parse(body: String, sender: String) = parser.parse(CapturedMessage(TransactionSource.SMS, sender, null, body, 0L))

    @Test fun `a shop after the card number is read`() {
        val r = parse("Trx. of AED 400.00 on your card ending 4821 at TABBY was approved. Available limit AED 30,804.18.", "ADIB")!!
        assertEquals("TABBY", r.merchant)
        assertEquals("4821", r.accountNumberSuffix)
        assertEquals(TransactionDirection.DEBIT, r.direction)
        assertEquals(0, BigDecimal("400").compareTo(r.amount))
    }

    private val bankToDu =
        "AED 389.00 has been debited from your account XXX0001 for payment to DU on 23/12/2026. Available balance AED 100,923.00."

    @Test fun `a payment to a biller is named after it`() {
        val r = parse(bankToDu, "ADCB")!!
        assertEquals("DU", r.merchant)
        assertEquals("0001", r.accountNumberSuffix)
        assertEquals("du", BillDetector.providerKey(r.merchant))
    }

    private val receipts = listOf(
        "Dear customer, we have received your payment of AED 389.00 for account 1.23454417. Thank you for choosing du.",
        "Your payment of AED 389.00 for du number 0551234417 has been received. Thank you.",
        "Thank you for your payment of AED 389.00 towards your bill for 045554417. Receipt no. 88123456.",
        "عزيزي العميل، تم استلام دفعتك بقيمة 389.00 درهم للحساب رقم 0551234417. شكرا لك.",
    )

    @Test fun `a biller's receipt is money paid to it, not income`() {
        for (text in receipts) {
            val r = parse(text, "du")!!
            assertEquals(text, TransactionDirection.DEBIT, r.direction)
            assertEquals(text, "du", r.merchant)
            assertEquals(text, 0, BigDecimal("389").compareTo(r.amount))
            assertNull(text, r.accountNumberSuffix)
        }
    }

    @Test fun `the bank's message and the receipt pair up as one payment`() {
        fun side(body: String, sender: String): CaptureDedupPolicy.Side {
            val r = parse(body, sender)!!
            return CaptureDedupPolicy.Side(TransactionSource.SMS, body, r.accountNumberSuffix, r.merchant, sender = sender)
        }
        assertTrue(CaptureDedupPolicy.isBillPair(side(bankToDu, "ADCB"), side(receipts[1], "du")))
    }

    @Test fun `the same words from a bank stay money in`() {
        val r = parse("We have received your payment of AED 389.00. Thank you.", "ADCB")!!
        assertEquals(TransactionDirection.CREDIT, r.direction)
        assertNull(r.merchant)
    }

    @Test fun `a refund from a biller stays money in`() {
        val r = parse("Refund of AED 50.00 for your payment has been received in your account.", "du")!!
        assertEquals(TransactionDirection.CREDIT, r.direction)
    }

    @Test fun `words that are not a shop are not taken for one`() {
        assertNull(parse("AED 100.00 was debited from your account *617. Call us at any time", "BANK")!!.merchant)
        assertNull(parse("AED 100.00 was debited from your account *617 at your request.", "BANK")!!.merchant)
    }

    @Test fun `two different account numbers leave the account open`() {
        assertNull(parse("AED 100.00 was debited from account XXX1111 to account XXX2222.", "BANK")!!.accountNumberSuffix)
    }

    @Test fun `a transfer out of or into the account is recorded`() {
        val out = parse("AED 1,000.00 has been transferred from your account XXX0001 to account XXX3007 on 23/12/2026.", "ADCB")!!
        assertEquals(TransactionDirection.DEBIT, out.direction)
        assertEquals("XXX0001", out.accountNumberSuffix)
        assertEquals(0, BigDecimal("1000").compareTo(out.amount))
        val into = parse("AED 250.00 was transferred to your account XXX3007.", "ADCB")!!
        assertEquals(TransactionDirection.CREDIT, into.direction)
        assertEquals("XXX3007", into.accountNumberSuffix)
        assertNull(parse("AED 250.00 will be transferred from your account XXX3007 tomorrow.", "ADCB"))
    }

    @Test fun `an Arabic card message keeps the shop and the card apart`() {
        val r = parse("تم خصم 88.00 درهم من بطاقتك المنتهية 9034 لدى لولو هايبرماركت. الرصيد المتاح 8,900.00 درهم", "FAB")!!
        assertEquals("لولو هايبرماركت", r.merchant)
        assertEquals("9034", r.accountNumberSuffix)
        assertEquals(TransactionDirection.DEBIT, r.direction)
    }

    @Test fun `a refund keeps the shop's name`() {
        assertEquals("Noon", parse("AED 120.00 has been refunded to your card ending 4821 by Noon. Available limit AED 31,000.00.", "ADIB")!!.merchant)
        assertEquals("IKEA", parse("Refund of AED 45.00 from IKEA has been credited to your card ending with 4821.", "ADIB")!!.merchant)
        assertNull(parse("Refund of AED 45.00 has been credited to your card ending with 4821.", "ADIB")!!.merchant)
    }
}

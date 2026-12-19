package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.SpendingCategory
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LoanPaymentRuleTest {
    private val parser = TransactionParser(BuiltInRules.all, fallbackCurrency = "AED")

    private val adcb = "Dear Customer, payment of AED 20835.66 has been made in respect of financing facility " +
        "ref. No. 550R217253040167 on 05-DEC-2026. This is for your information"

    private fun parse(body: String, sender: String = "com.adcb.neo", source: TransactionSource = TransactionSource.PUSH_NOTIFICATION) =
        parser.parse(CapturedMessage(source, sender, null, body, 0L))

    @Test
    fun `the ADCB loan payment is a named debit`() {
        val parsed = parse(adcb)!!
        assertEquals(0, BigDecimal("20835.66").compareTo(parsed.amount))
        assertEquals("AED", parsed.currencyCode)
        assertEquals(TransactionDirection.DEBIT, parsed.direction)
        assertEquals("Loan payment", parsed.merchant)
        assertEquals(BuiltInRules.LOAN_PAYMENT_RULE, parsed.matchedRuleName)
    }

    @Test
    fun `the rule works from the SMS inbox too`() {
        val parsed = parse(adcb, sender = "ADCB", source = TransactionSource.SMS)!!
        assertEquals("Loan payment", parsed.merchant)
    }

    @Test
    fun `a loan payment is categorised as Loans`() {
        val parsed = parse(adcb)!!
        assertEquals(SpendingCategory.LOANS, MerchantCategorizer.categorize(parsed.merchant, adcb))
    }

    @Test
    fun `an ordinary payment is not taken for a loan`() {
        val parsed = parse("Payment of AED 80.00 has been made to Salik for your toll account")
        assertNotEquals(BuiltInRules.LOAN_PAYMENT_RULE, parsed?.matchedRuleName)
    }

    @Test
    fun `a due reminder is not captured by the loan rule`() {
        val parsed = parse("Dear Customer, your loan instalment of AED 1,250.00 is due on 10-DEC-2026")
        assertNotEquals(BuiltInRules.LOAN_PAYMENT_RULE, parsed?.matchedRuleName)
        assertNull(parsed?.merchant?.takeIf { it == "Loan payment" })
    }
}

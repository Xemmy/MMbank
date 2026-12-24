package com.xemmy.mmbank.domain.intelligence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoanPaymentTest {

    private val adcb = "Dear Customer, payment of AED 20835.66 has been made in respect of financing facility " +
        "ref. No. 550R217253040167 on 05-DEC-2026. This is for your information"

    @Test
    fun `the ADCB financing facility message is a loan payment`() {
        assertTrue(LoanPayment.isLoanPayment(null, adcb, "com.adcb.neo"))
    }

    @Test
    fun `other banks wording is recognised`() {
        assertTrue(LoanPayment.isLoanPayment(null, "Your personal loan instalment of AED 1,250.00 has been debited from your account", "ENBD"))
        assertTrue(LoanPayment.isLoanPayment(null, "EMI of AED 2,100 for your car finance was deducted on 01-Dec", null))
        assertTrue(LoanPayment.isLoanPayment(null, "تم سداد قسط القرض بمبلغ 1,200 درهم", "FAB"))
    }

    @Test
    fun `the named merchant alone is enough`() {
        assertTrue(LoanPayment.isLoanPayment(LoanPayment.MERCHANT, null))
    }

    @Test
    fun `offers reminders and promos are not payments`() {
        assertFalse(LoanPayment.isLoanPayment(null, "Apply for a personal loan today and get a payment holiday", "ADCB"))
        assertFalse(LoanPayment.isLoanPayment(null, "Your loan instalment of AED 1,250.00 is due on 01-Dec. Please maintain balance", "ADCB"))
    }

    @Test
    fun `pay later instalments and card statement payments are not loans`() {
        assertFalse(LoanPayment.isLoanPayment("Tabby", "We received your first payment of AED 231.00", "tabby"))
        assertFalse(LoanPayment.isLoanPayment(null, "Payment of AED 500 towards your credit card loan plan was received", "ADCB"))
        assertFalse(LoanPayment.isLoanPayment("Carrefour", "Purchase of AED 50 at Carrefour", "ADCB"))
    }

    @Test
    fun `facility reference is read and normalised`() {
        assertEquals("550R217253040167", LoanPayment.refOf(adcb))
        assertEquals("LN12345678", LoanPayment.refOf("Loan instalment paid for contract no: ln-12345678 today".replace("-", "")))
        assertEquals("1234567890", LoanPayment.refOf("payment made, ref ١٢٣٤٥٦٧٨٩٠"))
    }

    @Test
    fun `a message with no reference gives null`() {
        assertNull(LoanPayment.refOf("Your loan payment of AED 1,000 was made on 05-DEC-2026"))
        assertNull(LoanPayment.refOf(null))
    }

    @Test
    fun `a name that says loan is recognised, a shop is not`() {
        listOf("Loan payment", "Car loan", "ADCB mortgage", "قسط القرض").forEach { assertTrue(it, LoanPayment.namesALoan(it)) }
        listOf("Netflix", "Sloane Bakery", "", null).forEach { assertFalse("$it", LoanPayment.namesALoan(it)) }
    }
}

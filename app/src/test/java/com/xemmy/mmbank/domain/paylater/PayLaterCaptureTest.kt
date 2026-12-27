package com.xemmy.mmbank.domain.paylater

import com.xemmy.mmbank.domain.model.TransactionSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PayLaterCaptureTest {

    private val purchase = "Your AED 90.00 purchase at Blue Harbour Home Trading L.L.C is confirmed. " +
        "Track your upcoming payments with the Tabby app"
    private val receipt = "We received your first payment of AED 30.60. Tap to see more places to shop with Tabby."
    private val charge = "Trx. of AED30.60 on your card ending *392 at Tabby, 8001234 UAE is Approved."

    @Test fun `Tabby's purchase and payment are told apart from the bank's charge`() {
        assertEquals(PayLaterCapture.Message.PURCHASE, PayLaterCapture.of(purchase, "Tabby"))
        assertEquals(PayLaterCapture.Message.PAYMENT, PayLaterCapture.of(receipt, "com.tabby.customer"))
        assertNull(PayLaterCapture.of(charge, "ADIB"))
        assertNull(PayLaterCapture.of(null, "Tabby"))
    }

    @Test fun `the SMS app's copy of a Tabby text is known by its heading`() {
        assertEquals(PayLaterCapture.Message.PAYMENT, PayLaterCapture.of(receipt, "com.example.messaging", "Tabby"))
        assertEquals(PayLaterCapture.Message.PURCHASE, PayLaterCapture.of(purchase, "com.example.messaging", "Tabby"))
    }

    @Test fun `another company's message worded the same way is neither`() {
        assertNull(PayLaterCapture.of("Your AED 40.00 purchase at Homely is confirmed.", "ENBD"))
        // A card issuer's "we received your payment" is a credit to the card.
        assertNull(PayLaterCapture.of("We received your payment of AED 2,700.", "ENBD"))
        // A bank saying a payment to Tabby is confirmed is not a purchase to set aside.
        assertNull(PayLaterCapture.of("Your AED 30.60 purchase at Tabby is confirmed.", "ENBD"))
    }

    @Test fun `a live purchase counts as nothing, an old or pasted one still counts`() {
        val now = 1_800_000_000_000L
        assertFalse(PayLaterCapture.purchaseCounts(TransactionSource.SMS, now - 60_000, now))
        assertFalse(PayLaterCapture.purchaseCounts(TransactionSource.PUSH_NOTIFICATION, now - 60_000, now))
        assertTrue(PayLaterCapture.purchaseCounts(TransactionSource.SMS, now - 3 * 24 * 60 * 60 * 1000L, now))
        assertTrue(PayLaterCapture.purchaseCounts(TransactionSource.PASTED, now - 60_000, now))
    }

    @Test fun `only a bank's charge to Tabby is a card payment`() {
        assertTrue(PayLaterCapture.isBankCharge(null, charge, "ADIB", null))
        assertTrue(PayLaterCapture.isBankCharge("TABBY FZ LLC", "Purchase of AED 30.60 at TABBY FZ LLC", "ENBD", null))
        assertFalse(PayLaterCapture.isBankCharge("Tabby", receipt, "com.tabby.customer", null))
        assertFalse(PayLaterCapture.isBankCharge("Tabby", receipt, "com.example.messaging", "Tabby"))
        assertFalse(PayLaterCapture.isBankCharge("Carrefour", "AED 30.60 spent at Carrefour", "ADIB", null))
    }
}

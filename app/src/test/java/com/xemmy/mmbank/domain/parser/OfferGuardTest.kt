package com.xemmy.mmbank.domain.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferGuardTest {

    /** Which figures of [text] are an advert's, in order. */
    private fun offers(text: String): List<Boolean> =
        GenericExtractors.amounts(text).map { OfferGuard.isOffer(text, it.start, it.end) }.toList()

    @Test fun `what an advert asks for or promises`() {
        assertEquals(listOf(true), offers("minimum purchase of AED 100"))
        assertEquals(listOf(true, true), offers("Spend AED 200 at Carrefour and get AED 50 cashback"))
        assertEquals(listOf(true), offers("purchases of AED 1,000 and above"))
        assertEquals(listOf(true), offers("Save AED 50 on your next order"))
        assertEquals(listOf(true), offers("خصم حتى 200 درهم"))
    }

    @Test fun `what was paid or received`() {
        assertEquals(listOf(false), offers("You received AED 50.00 from Ali"))
        assertEquals(listOf(false), offers("AED 50.00 spent at ZARA"))
        assertEquals(listOf(false), offers("Payment of AED 60.00 to SALIK successful"))
        assertEquals(listOf(false, true), offers("Purchase of AED 60.00 at NOON. Get AED 20 off"))
        // Thirty minutes of parking, not a minimum.
        assertEquals(listOf(false), offers("Parking 30 min AED 4.00 paid"))
    }

    @Test fun `only offers means every figure is one`() {
        assertTrue(OfferGuard.isOnlyOffers("Win AED 100,000! Every AED 100 spent gives you a chance to win"))
        assertFalse(OfferGuard.isOnlyOffers("You spent AED 45.00 at NOON. Get 10% off on orders over AED 200"))
        assertFalse(OfferGuard.isOnlyOffers("Your statement is ready"))
    }
}

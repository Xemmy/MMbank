package com.xemmy.mmbank.domain.paylater

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PayLaterAmountsTest {

    private fun fits(paid: String, share: String, fromProvider: Boolean) =
        PayLaterAmounts.fits(BigDecimal(paid), BigDecimal(share), fromProvider)

    @Test fun `a provider's fee is allowed on its own payments only`() {
        assertTrue(fits("30.60", "30.00", fromProvider = true))
        assertFalse(fits("30.60", "30.00", fromProvider = false))
        assertTrue(fits("31.50", "30.00", fromProvider = true))
        assertFalse(fits("31.60", "30.00", fromProvider = true))
        // Less than the share is another payment, whoever says it.
        assertFalse(fits("29.60", "30.00", fromProvider = true))
        assertTrue(fits("29.75", "30.00", fromProvider = false))
        assertFalse(fits("10.00", "0.00", fromProvider = true))
    }

    @Test fun `the share itself ranks before a share with a fee`() {
        fun rank(paid: String) = PayLaterAmounts.rank(BigDecimal(paid), BigDecimal("30.00"))
        assertEquals(0.0, rank("30.00"), 0.0)
        assertEquals(0.0, rank("30.20"), 0.0)
        assertTrue(rank("30.60") < rank("31.20"))
    }
}

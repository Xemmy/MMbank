package com.xemmy.mmbank.ui.util

import com.xemmy.mmbank.domain.repository.NoExchangeRatesException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FetchErrorTextTest {

    @Test
    fun `a failed update says what to do, never the exception's own words`() {
        val offline = ratesErrorText(UnknownHostException("Unable to resolve host \"open.er-api.com\""))
        assertTrue(offline, "internet connection" in offline)
        assertFalse(offline, "resolve host" in offline)
        assertEquals(offline, ratesErrorText(SocketTimeoutException("timeout")))
        assertEquals("There are no exchange rates for XYZ.", ratesErrorText(NoExchangeRatesException("XYZ")))
        assertEquals("Couldn't update the exchange rates. Try again later.", ratesErrorText(IllegalStateException("HTTP 503")))
    }

    @Test
    fun `a failed Binance sync says the last balances are kept`() {
        assertTrue("last ones are kept" in binanceErrorText())
    }
}

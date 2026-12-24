package com.xemmy.mmbank.ui.util

import com.xemmy.mmbank.domain.ai.AiNoAnswerException
import com.xemmy.mmbank.domain.ai.AiServerException
import com.xemmy.mmbank.domain.ai.AiSetupException
import com.xemmy.mmbank.domain.repository.NoExchangeRatesException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.UnknownServiceException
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

    private fun server(code: Int, words: String? = null) = AiServerException("AI generation failed: HTTP $code — {json}", code, words)

    @Test
    fun `an AI server that refuses is told apart from one that can't be reached`() {
        assertTrue("API key" in aiErrorText(server(401), online = true))
        assertTrue("error 403" in aiErrorText(server(403), online = false))
        assertTrue("address or model" in aiErrorText(server(404), online = true))
        assertTrue("limit" in aiErrorText(server(429), online = true))
        assertTrue("problem of its own" in aiErrorText(server(503), online = true))
        assertTrue("error 422" in aiErrorText(server(422), online = true))
        assertTrue("internet connection" in aiErrorText(UnknownHostException("Unable to resolve host"), online = true))
        assertTrue("is running" in aiErrorText(ConnectException("ECONNREFUSED"), online = false))
        assertTrue("too long" in aiErrorText(SocketTimeoutException("timeout"), online = true))
        assertTrue("https://" in aiErrorText(UnknownServiceException("CLEARTEXT communication not permitted"), online = true))
        assertTrue("how it is written" in aiErrorText(IllegalArgumentException("Expected URL scheme"), online = true))
        assertTrue("without any text" in aiErrorText(AiNoAnswerException(), online = true))
        assertTrue("API key" in aiErrorText(AiSetupException("x"), online = true))
        assertTrue("127.0.0.1" in aiErrorText(AiSetupException("x"), online = false))
    }

    @Test
    fun `the server's own words are kept, but not without end, and never the raw reply`() {
        val said = aiErrorText(server(400, "Model gemma is not loaded"), online = false)
        assertTrue(said, said.endsWith("Its answer: “Model gemma is not loaded”"))
        assertFalse(said, "json" in said)
        assertTrue(aiErrorText(server(400, "x".repeat(900)), online = true).length < 300)
    }
}

package com.xemmy.mmbank.domain.account

import com.xemmy.mmbank.domain.model.ExchangeRateOnDay
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RateTableTest {

    private fun rates(vararg pairs: Pair<String, String>) = pairs.associate { it.first to BigDecimal(it.second) }
    private fun assertAmount(expected: String, actual: BigDecimal?) =
        assertEquals(BigDecimal(expected).toDouble(), actual!!.toDouble(), 1e-9)

    @Test
    fun `coins kept at a dollar take the dollar's rate`() {
        val complete = RateTable.complete("AED", rates("USD" to "0.25", "EUR" to "0.23"))
        assertAmount("0.25", complete["USDT"])
        assertAmount("0.25", complete["USDC"])
        assertAmount("0.23", complete["EUR"])
        assertAmount("1", RateTable.complete("USD", rates("AED" to "4"))["USDT"])
    }

    @Test
    fun `a rate the provider gives for a coin is kept, and no dollar means no coin`() {
        assertAmount("0.26", RateTable.complete("AED", rates("USD" to "0.25", "USDT" to "0.26"))["USDT"])
        assertEquals(setOf("EUR"), RateTable.complete("AED", rates("EUR" to "0.23")).keys)
    }

    @Test
    fun `the rates of one currency are turned around for another`() {
        val fromEur = RateTable.rebase("AED", "EUR", rates("EUR" to "0.25", "USD" to "0.5"))
        assertEquals(setOf("AED", "USD"), fromEur.keys)
        assertAmount("4", fromEur["AED"])
        assertAmount("2", fromEur["USD"])
        assertTrue(RateTable.rebase("AED", "BGN", rates("EUR" to "0.25")).isEmpty())
    }

    @Test
    fun `recorded days are turned around only where the new currency was recorded`() {
        val first = LocalDate.of(2026, 12, 1)
        val history = listOf(
            ExchangeRateOnDay("AED", "EUR", first, BigDecimal("0.25")),
            ExchangeRateOnDay("AED", "USD", first, BigDecimal("0.5")),
            ExchangeRateOnDay("AED", "USD", first.plusDays(1), BigDecimal("0.5")),
            ExchangeRateOnDay("GBP", "EUR", first.plusDays(1), BigDecimal("1.1")),
        )
        val turned = RateTable.rebase(history, "AED", "EUR")
        assertEquals(setOf(first), turned.map { it.day }.toSet())
        assertEquals(setOf("AED", "USD"), turned.map { it.quoteCode }.toSet())
        assertTrue(turned.all { it.baseCode == "EUR" })
    }

    @Test
    fun `rates are fetched only when another currency is in use and they are old or missing`() {
        val now = 1_000_000_000_000L
        val hour = 60 * 60 * 1000L
        fun due(inUse: List<String>, fetchedAt: Long?) = RateTable.isDue("AED", inUse, fetchedAt, now)
        assertFalse("nothing to convert", due(listOf("AED", "aed", ""), null))
        assertTrue("never fetched", due(listOf("AED", "USD"), null))
        assertFalse("fresh", due(listOf("USD"), now - 11 * hour))
        assertTrue("half a day old", due(listOf("USD"), now - 12 * hour))
        assertTrue("fetched while the phone's clock was ahead", due(listOf("USD"), now + hour))
    }
}

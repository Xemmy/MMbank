package com.xemmy.mmbank.data.repository

import com.xemmy.mmbank.data.local.dao.ExchangeRateDao
import com.xemmy.mmbank.data.local.dao.ExchangeRateHistoryDao
import com.xemmy.mmbank.data.local.entity.ExchangeRateEntity
import com.xemmy.mmbank.data.local.entity.ExchangeRateHistoryEntity
import com.xemmy.mmbank.data.remote.forex.ErApiLatestDto
import com.xemmy.mmbank.data.remote.forex.ForexApi
import com.xemmy.mmbank.domain.repository.NoExchangeRatesException
import java.io.IOException
import java.math.BigDecimal
import java.net.UnknownHostException
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class RatesRepositoryImplTest {

    private val day = LocalDate.of(2026, 12, 23)

    private class Rates : ExchangeRateDao {
        val rows = MutableStateFlow(emptyList<ExchangeRateEntity>())
        var inUse = MutableStateFlow(emptyList<String>())
        override suspend fun upsertAll(entities: List<ExchangeRateEntity>) {
            rows.value = (rows.value + entities).associateBy { it.baseCode to it.quoteCode }.values.toList()
        }
        override fun observeAll(): Flow<List<ExchangeRateEntity>> = rows
        override suspend fun getForBase(baseCode: String) = rows.value.filter { it.baseCode == baseCode }
        override fun observeCurrenciesInUse(): Flow<List<String>> = inUse
    }

    private class History(val held: List<String>) : ExchangeRateHistoryDao {
        val rows = MutableStateFlow(emptyList<ExchangeRateHistoryEntity>())
        override suspend fun upsertAll(entities: List<ExchangeRateHistoryEntity>) {
            rows.value = (rows.value + entities).associateBy { Triple(it.baseCode, it.quoteCode, it.day) }.values.toList()
        }
        override fun observeForBase(baseCode: String) = rows.map { list -> list.filter { it.baseCode == baseCode } }
        override suspend fun getForBase(baseCode: String) = rows.value.filter { it.baseCode == baseCode }
        override suspend fun heldCurrencyCodes() = held
    }

    private val rates = Rates()
    private val history = History(listOf("AED", "USD", "EUR"))
    private val main = MutableStateFlow("AED")
    private var time = 1_000L
    private var answer: () -> ErApiLatestDto = {
        ErApiLatestDto("success", baseCode = "AED", rates = mapOf("AED" to 1.0, "USD" to 0.25, "EUR" to 0.2, "XXX" to 0.0))
    }
    private val api = object : ForexApi {
        override suspend fun latest(base: String) = answer()
    }
    private val repository = RatesRepositoryImpl(api, rates, history, main, today = { day }, now = { time })

    private suspend fun rate(base: String, quote: String) =
        repository.observeRates().first().single { it.baseCode == base && it.quoteCode == quote }.rate.toDouble()

    @Test
    fun `a fetch stores every usable rate, the dollar coins and the day`() = runBlocking {
        assertTrue(repository.refresh("aed ").isSuccess)
        val stored = repository.observeRates().first()
        assertEquals(setOf("USD", "EUR", "USDT", "USDC", "BUSD"), stored.map { it.quoteCode }.toSet())
        assertEquals(0.25, rate("AED", "USDT"), 0.0)
        assertEquals(1_000L, repository.fetchedAt("AED"))
        assertNull(repository.fetchedAt("EUR"))
        assertEquals(setOf("USD", "EUR"), repository.observeHistory().first().map { it.quoteCode }.toSet())
    }

    @Test
    fun `a new main currency has rates and past days at once, without the internet`() = runBlocking {
        repository.refresh("AED").getOrThrow()
        time = 5_000L
        repository.rebase("AED", "EUR")
        main.value = "EUR"
        assertEquals(5.0, rate("EUR", "AED"), 1e-9)
        assertEquals(1.25, rate("EUR", "USD"), 1e-9)
        assertEquals("as old as the rates they come from, so the next opening fetches", 1_000L, repository.fetchedAt("EUR"))
        val past = repository.observeHistory().first()
        assertEquals(setOf("AED", "USD"), past.map { it.quoteCode }.toSet())
        assertTrue(past.all { it.baseCode == "EUR" && it.day == day })
    }

    @Test
    fun `newer rates of the new currency are not replaced by worked-out ones`() = runBlocking {
        rates.upsertAll(listOf(ExchangeRateEntity("AED", "EUR", BigDecimal("0.2"), 1_000L), ExchangeRateEntity("EUR", "AED", BigDecimal("4.9"), 2_000L)))
        repository.rebase("AED", "EUR")
        assertEquals(4.9, rate("EUR", "AED"), 0.0)
        assertEquals(2_000L, repository.fetchedAt("EUR"))
    }

    @Test
    fun `a currency the provider doesn't know is said to have no rates`() = runBlocking {
        answer = { ErApiLatestDto("error", errorType = "unsupported-code") }
        assertEquals("XYZ", (repository.refresh("xyz").exceptionOrNull() as NoExchangeRatesException).code)
        answer = { throw HttpException(Response.error<Unit>(404, "".toResponseBody())) }
        assertTrue(repository.refresh("XYZ").exceptionOrNull() is NoExchangeRatesException)
    }

    @Test
    fun `without a connection the stored rates stay`() = runBlocking {
        repository.refresh("AED").getOrThrow()
        answer = { throw UnknownHostException("open.er-api.com") }
        assertTrue(repository.refresh("AED").exceptionOrNull() is IOException)
        assertEquals(0.25, rate("AED", "USD"), 0.0)
        assertEquals(1_000L, repository.fetchedAt("AED"))
    }

    @Test
    fun `currencies in use are tidied and named once`() = runBlocking {
        rates.inUse.value = listOf("aed", "USD", " AED", "")
        assertEquals(listOf("AED", "USD"), repository.observeCurrenciesInUse().first())
    }
}

package com.xemmy.mmbank.data.repository

import com.xemmy.mmbank.domain.model.ExchangeRate
import com.xemmy.mmbank.domain.model.ExchangeRateOnDay
import com.xemmy.mmbank.domain.repository.NoExchangeRatesException
import com.xemmy.mmbank.domain.repository.RatesRepository
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RatesUpdaterTest {

    private val minute = 60_000L
    private var time = 1_000_000_000_000L
    private var failure: Exception? = null

    private inner class Rates : RatesRepository {
        val inUse = MutableStateFlow(listOf("AED", "USD"))
        val fetched = mutableMapOf<String, Long>()
        val asked = mutableListOf<String>()
        override fun observeRates(): Flow<List<ExchangeRate>> = emptyFlow()
        override fun observeHistory(): Flow<List<ExchangeRateOnDay>> = emptyFlow()
        override fun observeCurrenciesInUse(): Flow<List<String>> = inUse
        override suspend fun fetchedAt(baseCurrency: String): Long? = fetched[baseCurrency]
        override suspend fun rebase(from: String, to: String) = Unit
        override suspend fun refresh(baseCurrency: String): Result<Int> {
            asked += baseCurrency
            failure?.let { return Result.failure(it) }
            fetched[baseCurrency] = time
            return Result.success(1)
        }
    }

    private val rates = Rates()
    private val main = MutableStateFlow("AED")
    private val logged = mutableListOf<Throwable>()
    // Unconfined: everything has happened by the time start() returns.
    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())
    private val updater = RatesUpdater(rates, main, scope, { _, e -> logged += e }, { time })

    @After
    fun tearDown() = scope.coroutineContext[Job]!!.cancel()

    private fun openAgain() {
        updater.stop()
        updater.start()
    }

    @Test
    fun `opening the app fetches rates once a day at most`() {
        updater.start()
        time += 60 * minute
        openAgain()
        assertEquals(listOf("AED"), rates.asked)
        time += 11 * 60 * minute
        openAgain()
        assertEquals(listOf("AED", "AED"), rates.asked)
    }

    @Test
    fun `with only one currency the app never asks`() {
        rates.inUse.value = listOf("AED")
        updater.start()
        assertTrue(rates.asked.isEmpty())
        rates.inUse.value = listOf("AED", "EUR")
        assertEquals("the first payment in euros", listOf("AED"), rates.asked)
    }

    @Test
    fun `a new main currency is fetched while the app is open, not after it is left`() {
        updater.start()
        main.value = "EUR"
        assertEquals(listOf("AED", "EUR"), rates.asked)
        updater.stop()
        main.value = "GBP"
        assertEquals(listOf("AED", "EUR"), rates.asked)
    }

    @Test
    fun `without a connection it waits before trying again, but not for another currency`() {
        failure = IOException("offline")
        updater.start()
        openAgain()
        assertEquals(listOf("AED"), rates.asked)
        main.value = "EUR"
        assertEquals(listOf("AED", "EUR"), rates.asked)
        time += 10 * minute
        openAgain()
        assertEquals(listOf("AED", "EUR", "EUR"), rates.asked)
        assertTrue("being offline is not an error of the app", logged.isEmpty())
    }

    @Test
    fun `asked for by hand it always fetches, and an unexpected failure is logged`() = runBlocking {
        updater.start()
        assertTrue(updater.refreshNow().isSuccess)
        assertEquals(listOf("AED", "AED"), rates.asked)
        failure = NoExchangeRatesException("AED")
        assertTrue(updater.refreshNow().isFailure)
        assertTrue(logged.isEmpty())
        failure = IllegalStateException("Rate provider error")
        assertTrue(updater.refreshNow().isFailure)
        assertEquals(1, logged.size)
    }
}

package com.xemmy.mmbank.data.repository

import com.xemmy.mmbank.domain.account.RateTable
import com.xemmy.mmbank.domain.repository.NoExchangeRatesException
import com.xemmy.mmbank.domain.repository.RatesRepository
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps the exchange rates of the day without being asked (0.197.0). Only while the app is open, only
 * when something is in another currency than the default one, and about once a day ([RateTable.isDue]):
 * totals used to be converted at whatever rates were last fetched by hand, months old or none at all.
 */
class RatesUpdater(
    private val rates: RatesRepository,
    private val defaultCurrency: StateFlow<String>,
    private val scope: CoroutineScope,
    private val recordError: (String, Throwable) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val fetching = Mutex()
    private var watching: Job? = null

    /** The base a fetch last failed for, and when. */
    @Volatile
    private var lastFailure: Pair<String, Long>? = null

    /** The app came to the foreground: check now, and again when a new currency or default currency turns up. */
    fun start() {
        watching?.cancel()
        watching = scope.launch {
            combine(rates.observeCurrenciesInUse(), defaultCurrency, ::Pair)
                .distinctUntilChanged()
                // Its own job: a fetch under way is finished, not cancelled, when the app is left.
                .collect { (inUse, base) -> scope.launch { refreshIfDue(base, inUse) } }
        }
    }

    fun stop() {
        watching?.cancel()
        watching = null
    }

    /** What "Update now" and pulling Home down do: always asks, and waits for a fetch under way first. */
    suspend fun refreshNow(): Result<Int> = fetching.withLock { fetch(defaultCurrency.value) }

    private suspend fun refreshIfDue(base: String, inUse: List<String>) = fetching.withLock {
        val failedRecently = lastFailure?.let { (code, at) -> code == base && now() - at in 0 until RETRY_MILLIS } == true
        if (failedRecently || !RateTable.isDue(base, inUse, rates.fetchedAt(base), now())) return@withLock
        fetch(base)
    }

    private suspend fun fetch(base: String): Result<Int> = rates.refresh(base)
        .onSuccess { lastFailure = null }
        .onFailure { e ->
            lastFailure = base to now()
            // No connection, or a currency the provider doesn't know: nothing is wrong with the app.
            if (e !is IOException && e !is NoExchangeRatesException) recordError("RatesUpdater.fetch", e)
        }

    private companion object {
        /** After a failed fetch, opening the app again within this time doesn't try again. */
        const val RETRY_MILLIS = 10L * 60 * 1000
    }
}

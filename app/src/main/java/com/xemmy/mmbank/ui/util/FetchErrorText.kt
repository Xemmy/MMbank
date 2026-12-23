package com.xemmy.mmbank.ui.util

import com.xemmy.mmbank.domain.repository.NoExchangeRatesException
import java.io.IOException

/**
 * Why a fetch the user asked for failed, in words they can act on (0.197.0). The exception's own text
 * ("Unable to resolve host …", "HTTP 503") used to be shown; it goes to the error log instead.
 */
internal fun ratesErrorText(error: Throwable, say: Say = Say.English): String = when (error) {
    is NoExchangeRatesException -> say("rates_none_for", "There are no exchange rates for %1\$s.", error.code)
    is IOException -> say("rates_offline", "Couldn't update the exchange rates. Check your internet connection and try again.")
    else -> say("rates_failed", "Couldn't update the exchange rates. Try again later.")
}

/** Binance answers a wrong key and no connection alike here: every wallet is asked, and none answered. */
internal fun binanceErrorText(say: Say = Say.English): String = say(
    "binance_failed",
    "Couldn't read your Binance balances, so the last ones are kept. Check your internet connection and the API key.",
)

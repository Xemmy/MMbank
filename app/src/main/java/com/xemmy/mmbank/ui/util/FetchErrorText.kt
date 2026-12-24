package com.xemmy.mmbank.ui.util

import com.xemmy.mmbank.domain.ai.AiNoAnswerException
import com.xemmy.mmbank.domain.ai.AiServerException
import com.xemmy.mmbank.domain.ai.AiSetupException
import com.xemmy.mmbank.domain.repository.NoExchangeRatesException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownServiceException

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

/**
 * Why the AI server gave no answer (0.202.1). [online] is the mode it was asked in: an online service
 * needs the internet, a server on this phone needs to be running.
 */
internal fun aiErrorText(error: Throwable, online: Boolean, say: Say = Say.English): String = when (error) {
    is AiServerException -> {
        val reason = when (error.code) {
            401, 403 -> if (online) {
                say("ai_error_key", "The AI service didn't accept the API key. Check that it is complete and still valid.")
            } else {
                say("ai_error_refused", "The AI server refused the request (error %1\$s).", error.code)
            }
            404 -> say("ai_error_not_found", "The AI server doesn't know this address or model. Check both.")
            429 -> say("ai_error_limit", "The AI service's limit is used up for now. Try again later.")
            in 500..599 -> say("ai_error_server", "The AI server has a problem of its own. Try again later.")
            else -> say("ai_error_refused", "The AI server refused the request (error %1\$s).", error.code)
        }
        error.serverWords
            ?.let { say("ai_error_with_answer", "%1\$s Its answer: “%2\$s”", reason, it.shortened()) }
            ?: reason
    }
    is AiNoAnswerException -> say("ai_error_no_text", "The AI server answered without any text. Try again, or use another model.")
    is AiSetupException -> if (online) {
        say("ai_error_setup_online", "An online AI service needs its address and an API key.")
    } else {
        say("ai_error_setup_local", "An AI server on this phone has an address that starts with http://127.0.0.1 or http://localhost.")
    }
    is SocketTimeoutException -> say("ai_error_slow", "The AI server took too long to answer. Try again.")
    // Android refuses plain http to other machines.
    is UnknownServiceException -> say("ai_error_https", "The address has to start with https://.")
    is IllegalArgumentException -> say("ai_error_address", "The address can't be read. Check how it is written.")
    is IOException -> if (online) {
        say("ai_error_offline", "The AI service can't be reached. Check your internet connection and the address.")
    } else {
        say("ai_error_not_running", "No AI server answers on this phone. Check that it is running, and the address.")
    }
    else -> say("action_failed", "That didn't work. Please try again.")
}

private const val MAX_SERVER_WORDS = 200

private fun String.shortened(): String = if (length <= MAX_SERVER_WORDS) this else take(MAX_SERVER_WORDS).trimEnd() + "…"

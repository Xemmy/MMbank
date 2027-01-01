package com.xemmy.mmbank.domain.cashback

import java.math.BigDecimal

/**
 * Encodes/decodes the per-category monthly spend the user typed to a flat prefs string. A typed 0 is
 * kept: it says "I spend nothing here", which a missing key (use the estimate) does not.
 */
object CashbackSpendCodec {

    fun encode(spend: Map<String, BigDecimal>): String =
        spend.filterValues { it.signum() >= 0 }
            .entries
            .joinToString(";") { "${it.key}=${it.value.toPlainString()}" }

    fun decode(raw: String): Map<String, BigDecimal> {
        if (raw.isBlank()) return emptyMap()
        return raw.split(";").mapNotNull { part ->
            val eq = part.indexOf('=')
            if (eq <= 0) return@mapNotNull null
            val key = part.substring(0, eq).trim()
            val amount = part.substring(eq + 1).trim().toBigDecimalOrNull() ?: return@mapNotNull null
            key to amount
        }.toMap()
    }
}

package com.xemmy.mmbank.domain.usecase

import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection

/** Up to three shops used before that fit what is being typed, offered while a payment is added. */
object ShopSuggestions {

    data class Shop(val name: String, val uses: Int, val lastUsedMillis: Long)

    const val MAX = 3

    /** The names paid (or, for money in, paid by) before, each once, as it was last written. */
    fun index(transactions: List<Transaction>, direction: TransactionDirection): List<Shop> =
        transactions.asSequence()
            .filter { it.direction == direction && !it.kind.isInternalMove && !it.merchant.isNullOrBlank() }
            .groupBy { it.merchant!!.trim().lowercase() }
            .values
            .map { rows ->
                val last = rows.maxBy { it.timestampMillis }
                Shop(last.merchant!!.trim(), rows.size, last.timestampMillis)
            }

    /**
     * The names in [shops] that contain [typed]: one that starts a word with it first, then the one
     * used most, then the one used last. A name already typed in full isn't offered.
     */
    fun matching(shops: List<Shop>, typed: String, max: Int = MAX): List<String> {
        val wanted = typed.trim()
        if (wanted.isEmpty()) return emptyList()
        return shops
            .filter { it.name.contains(wanted, ignoreCase = true) && !it.name.equals(wanted, ignoreCase = true) }
            .sortedWith(
                compareByDescending<Shop> { startsAWord(it.name, wanted) }
                    .thenByDescending { it.uses }
                    .thenByDescending { it.lastUsedMillis },
            )
            .take(max)
            .map { it.name }
    }

    private fun startsAWord(name: String, part: String): Boolean {
        var at = name.indexOf(part, ignoreCase = true)
        while (at >= 0) {
            if (at == 0 || !name[at - 1].isLetterOrDigit()) return true
            at = name.indexOf(part, at + 1, ignoreCase = true)
        }
        return false
    }
}

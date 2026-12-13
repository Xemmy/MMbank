package com.xemmy.mmbank.domain.split

import com.xemmy.mmbank.domain.model.GroupExpense
import com.xemmy.mmbank.util.AmountInput
import java.math.BigDecimal

/** Pure pieces of the group expense form and the group screen's writes; JVM-testable. */
object GroupExpenseForm {

    /**
     * The per-person amounts typed into the form, read like every other amount field
     * ([AmountInput]: "12,50", "1,250.00"). Blank fields are left out. Null when any filled-in
     * field doesn't parse: the form then disables Save instead of quietly saving an equal split.
     */
    fun <K> parseFields(fieldValues: Map<K, String>): Map<K, BigDecimal>? {
        val parsed = mutableMapOf<K, BigDecimal>()
        for ((key, text) in fieldValues) {
            if (text.isBlank()) continue
            parsed[key] = AmountInput.parse(text) ?: return null
        }
        return parsed
    }

    /**
     * The expense to write. An edit keeps the stored expense's currency and date; only a new
     * expense ([stored] null) takes [defaultCurrency] and the current time.
     */
    fun expenseToSave(
        stored: GroupExpense?,
        groupId: Long,
        description: String,
        amount: BigDecimal,
        paidByFriendId: Long?,
        splitType: com.xemmy.mmbank.domain.model.SplitType,
        defaultCurrency: String,
        now: Long,
    ): GroupExpense =
        stored?.copy(
            description = description,
            amount = amount,
            paidByFriendId = paidByFriendId,
            splitType = splitType,
        ) ?: GroupExpense(
            groupId = groupId,
            description = description,
            amount = amount,
            currencyCode = defaultCurrency,
            paidByFriendId = paidByFriendId,
            splitType = splitType,
            createdAt = now,
        )

    /** A suggested settle-up payment in one currency. */
    data class CurrencySettlement(val currency: String, val settlement: DebtSimplifier.Settlement<Long?>)

    /** Settle-up suggestions per currency, in [GroupBalances.byCurrency]'s order. */
    fun settlements(balancesByCurrency: Map<String, Map<Long?, BigDecimal>>): List<CurrencySettlement> =
        balancesByCurrency.flatMap { (currency, balances) ->
            DebtSimplifier.simplify(balances).map { CurrencySettlement(currency, it) }
        }

    /**
     * What a Record tap writes, for [com.xemmy.mmbank.util.WriteOnce]: the settlement and how
     * many expenses the group had when it was shown. A double tap repeats the key and is
     * ignored; the same debt arising again later (more expenses) gets a new key.
     */
    data class RecordKey(val settlement: CurrencySettlement, val expenseCount: Int)
}

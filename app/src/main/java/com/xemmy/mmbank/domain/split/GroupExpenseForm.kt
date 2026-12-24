package com.xemmy.mmbank.domain.split

import com.xemmy.mmbank.domain.model.Currencies
import com.xemmy.mmbank.domain.model.GroupExpense
import com.xemmy.mmbank.domain.model.SplitType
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

    /** What the form's shares come to: everyone's part, or what still stops them from adding up. */
    sealed interface Shares {
        data class Ready(val owed: Map<Long?, BigDecimal>) : Shares

        /** There is no amount to share yet. */
        data object NoAmount : Shares

        /** Nobody is ticked, or no field is filled in. */
        data object Nobody : Shares

        /** A field holds something that isn't a number yet, like a lone minus. */
        data object Unreadable : Shares

        /** Exact amounts that come to [assigned], not to [total]. */
        data class AmountsOff(val assigned: BigDecimal, val total: BigDecimal) : Shares

        /** Percentages that come to [percent], not to 100. */
        data class PercentOff(val percent: BigDecimal) : Shares

        /** Changes to an equal split that don't cancel out: [off] is left over. */
        data class ChangesOff(val off: BigDecimal) : Shares

        /** A change larger than the share it is taken from. */
        data object BelowZero : Shares
    }

    /**
     * Everyone's share of [total] for what is typed, or why there is none yet: the form keeps Save off
     * and says which. [included] counts for an equal split, [fields] for the others; an empty field, or
     * a 0, leaves that person out.
     */
    fun shares(
        type: SplitType,
        total: BigDecimal?,
        currency: String,
        participants: List<Long?>,
        included: Set<Long?>,
        fields: Map<Long?, String>,
    ): Shares {
        if (total == null || total.signum() <= 0) return Shares.NoAmount
        val decimals = Currencies.decimals(currency)
        if (type == SplitType.EQUAL) {
            val chosen = participants.filter { it in included }
            return if (chosen.isEmpty()) Shares.Nobody else Shares.Ready(SplitAllocator.splitEqually(total, chosen, decimals))
        }
        val typed = parseFields(fields) ?: return Shares.Unreadable
        val parts = typed.filterValues { it.signum() > 0 }
        val sum = typed.values.fold(BigDecimal.ZERO) { a, b -> a + b }
        return when (type) {
            SplitType.EXACT -> when {
                parts.isEmpty() -> Shares.Nobody
                else -> SplitAllocator.splitByExactAmounts(total, parts)?.let { Shares.Ready(it) } ?: Shares.AmountsOff(sum, total)
            }
            SplitType.PERCENTAGE -> when {
                parts.isEmpty() -> Shares.Nobody
                else -> SplitAllocator.splitByPercentages(total, parts.mapValues { it.value.toDouble() }, decimals)?.let { Shares.Ready(it) }
                    ?: Shares.PercentOff(sum)
            }
            SplitType.ADJUSTMENT -> {
                val owed = SplitAllocator.splitByAdjustments(total, participants, typed, decimals)
                when {
                    owed == null -> Shares.ChangesOff(sum)
                    owed.values.any { it.signum() < 0 } -> Shares.BelowZero
                    else -> Shares.Ready(owed)
                }
            }
            // Never offered in the form: a settlement is recorded from the Settle up section.
            SplitType.EQUAL, SplitType.SETTLEMENT -> Shares.Nobody
        }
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
        splitType: SplitType,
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

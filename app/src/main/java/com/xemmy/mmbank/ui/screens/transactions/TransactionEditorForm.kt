package com.xemmy.mmbank.ui.screens.transactions

import com.xemmy.mmbank.domain.ledger.TransferLegs
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.Currencies
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.util.AmountInput
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Everything the add/edit transaction screen holds while it is open, as plain data so the rules
 * are testable on the JVM and the whole form survives rotation ([toSaveable] / [fromSaveable]).
 */
data class TransactionEditorForm(
    val amount: String = "",
    val currency: String,
    val kind: TransactionKind = TransactionKind.SPEND,
    val merchant: String = "",
    val accountId: Long? = null,
    val person: String? = null,
    /** null = follow the merchant-derived suggestion; a value = an explicit choice. */
    val categoryOverride: Long? = null,
    val excludeFromStats: Boolean = false,
    val date: LocalDate,
    val time: LocalTime,
    val fromAccountId: Long? = null,
    val toAccountId: Long? = null,
    val toAmount: String = "",
    val outside: TransferLegs.OutsideParty = TransferLegs.OutsideParty.MY_OTHER_ACCOUNT,
    val note: String = "",
    val labelIds: Set<Long> = emptySet(),
    val repeat: com.xemmy.mmbank.domain.bills.Repeat = com.xemmy.mmbank.domain.bills.Repeat.NEVER,
) {
    /** Only used for a kind that goes either way: an edited transfer leg keeps the side it was on. */
    fun direction(existing: Transaction?): TransactionDirection =
        kind.fixedDirection ?: existing?.direction ?: TransactionDirection.DEBIT

    /**
     * The form after choosing [picked] for a new payment. A transfer or card payment starts from the
     * account a new payment goes to, and a card payment goes to the only card there is; whatever
     * was already picked stays.
     */
    fun choose(picked: TransactionKind, accounts: List<Account>): TransactionEditorForm {
        val next = copy(kind = picked)
        if (!picked.isInternalMove) return next
        val from = accounts.firstOrNull { it.id == accountId && it.type in MONEY_ACCOUNTS }
            .takeIf { fromAccountId == null && toAccountId == null }
        val to = accounts.singleOrNull { it.type == AccountType.CREDIT_CARD }
            ?.takeIf { picked == TransactionKind.CARD_PAYMENT && toAccountId == null && it.id != fromAccountId }
        return next.copy(
            fromAccountId = fromAccountId ?: from?.id,
            toAccountId = toAccountId ?: to?.id,
            currency = from?.currencyCode ?: to?.currencyCode?.takeIf { fromAccountId == null } ?: currency,
        )
    }

    /** Adding a transfer or card payment means two accounts and two legs. */
    fun transferMode(isEdit: Boolean): Boolean = !isEdit && kind.isInternalMove

    val amountValue: BigDecimal? get() = AmountInput.parse(amount)
    val toAmountValue: BigDecimal? get() = AmountInput.parse(toAmount)

    fun crossCurrency(accounts: List<Account>, isEdit: Boolean): Boolean {
        if (!transferMode(isEdit)) return false
        val from = accounts.firstOrNull { it.id == fromAccountId }
        val to = accounts.firstOrNull { it.id == toAccountId }
        return from != null && to != null && !from.currencyCode.equals(to.currencyCode, ignoreCase = true)
    }

    private fun endpoint(account: Account?) = account?.let { TransferLegs.Endpoint(it.id, it.name, it.type, it.currencyCode) }

    fun transferDraft(accounts: List<Account>, isEdit: Boolean, zone: ZoneId): TransferLegs.Draft? {
        if (!transferMode(isEdit)) return null
        val value = amountValue ?: return null
        return TransferLegs.Draft(
            from = endpoint(accounts.firstOrNull { it.id == fromAccountId }),
            to = endpoint(accounts.firstOrNull { it.id == toAccountId }),
            amount = value,
            toAmount = if (crossCurrency(accounts, isEdit)) toAmountValue else null,
            timestampMillis = timestamp(zone),
            note = merchant,
            memo = note,
            person = person,
            outside = outside,
        )
    }

    /** What stops a transfer from being saved, or null. */
    fun transferError(accounts: List<Account>, isEdit: Boolean, zone: ZoneId, say: Say = Say.English): String? {
        if (!transferMode(isEdit)) return null
        val draft = transferDraft(accounts, isEdit, zone)
        return draft?.let { TransferLegs.validate(it, say) }
            ?: if (crossCurrency(accounts, isEdit) && toAmountValue == null) say("transfer_error_received_missing", "Enter the amount received") else null
    }

    fun valid(accounts: List<Account>, isEdit: Boolean, zone: ZoneId): Boolean {
        val value = amountValue
        if (value == null || value.signum() <= 0) return false
        if (!transferMode(isEdit) && Currencies.codeIn(currency) == null) return false
        if (transferMode(isEdit)) {
            val draft = transferDraft(accounts, isEdit, zone) ?: return false
            return transferError(accounts, isEdit, zone) == null && draft.amount.signum() > 0
        }
        return true
    }

    fun timestamp(zone: ZoneId): Long = date.atTime(time).atZone(zone).toInstant().toEpochMilli()

    /** Primitive form for `rememberSaveable`. */
    fun toSaveable(): List<Any?> = listOf(
        amount, currency, kind.name, merchant, accountId, person, categoryOverride, excludeFromStats,
        date.toString(), time.toString(), fromAccountId, toAccountId, toAmount, outside.name,
        note, labelIds.sorted().joinToString(","), repeat.name,
    )

    companion object {
        /** A blank form for a new entry, or one filled from [existing] keeping its exact time of day. */
        fun initial(
            existing: Transaction?,
            defaultCurrency: String,
            zone: ZoneId,
            now: LocalDateTime,
            existingLabelIds: Set<Long> = emptySet(),
            prefill: com.xemmy.mmbank.domain.bills.BillPrefill? = null,
            /** Where a new entry starts ([com.xemmy.mmbank.domain.account.DefaultAccount]); an edit keeps its own. */
            defaultAccountId: Long? = null,
            /** Who a new entry belongs to (Settings, "New transactions belong to"); an edit keeps its own. */
            defaultPerson: String? = null,
        ): TransactionEditorForm {
            val at = existing?.let { Instant.ofEpochMilli(it.timestampMillis).atZone(zone).toLocalDateTime() } ?: now
            return TransactionEditorForm(
                amount = (existing?.amount ?: prefill?.amount)?.let(::amountForField).orEmpty(),
                currency = existing?.currencyCode ?: prefill?.currency ?: defaultCurrency,
                kind = existing?.kind ?: TransactionKind.SPEND,
                merchant = existing?.merchant ?: prefill?.merchant.orEmpty(),
                accountId = if (existing != null) existing.accountId else defaultAccountId,
                person = if (existing != null) existing.person else defaultPerson,
                categoryOverride = existing?.categoryId,
                excludeFromStats = existing?.excludeFromStats ?: false,
                note = existing?.note.orEmpty(),
                labelIds = existingLabelIds,
                date = at.toLocalDate(),
                time = if (existing != null) at.toLocalTime() else at.toLocalTime().withSecond(0).withNano(0),
            )
        }

        @Suppress("UNCHECKED_CAST")
        fun fromSaveable(values: List<Any?>): TransactionEditorForm? = runCatching {
            TransactionEditorForm(
                amount = values[0] as String,
                currency = values[1] as String,
                kind = TransactionKind.valueOf(values[2] as String),
                merchant = values[3] as String,
                accountId = (values[4] as Number?)?.toLong(),
                person = values[5] as String?,
                categoryOverride = (values[6] as Number?)?.toLong(),
                excludeFromStats = values[7] as Boolean,
                date = LocalDate.parse(values[8] as String),
                time = LocalTime.parse(values[9] as String),
                fromAccountId = (values[10] as Number?)?.toLong(),
                toAccountId = (values[11] as Number?)?.toLong(),
                toAmount = values[12] as String,
                outside = TransferLegs.OutsideParty.valueOf(values[13] as String),
                note = values[14] as String,
                labelIds = (values[15] as String).split(',').mapNotNull { it.trim().toLongOrNull() }.toSet(),
                repeat = com.xemmy.mmbank.domain.bills.Repeat.fromStored(values[16] as String?),
            )
        }.getOrNull()
    }
}

/** The accounts money is moved or paid from; a card or a loan is what gets paid. */
private val MONEY_ACCOUNTS = setOf(AccountType.CHECKING, AccountType.SAVINGS, AccountType.CASH)

/** [amount] as it is shown in the field: "85", and cents in full ("85.50"); extra decimals are kept. */
internal fun amountForField(amount: BigDecimal): String {
    val plain = amount.stripTrailingZeros()
    return (if (plain.scale() <= 0) plain.setScale(0) else plain.setScale(maxOf(2, plain.scale()))).toPlainString()
}

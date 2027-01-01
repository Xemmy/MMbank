package com.xemmy.mmbank.domain.ledger

import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.AssignmentSource
import com.xemmy.mmbank.domain.model.SpendingCategory
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.parser.TextNormalizer
import com.xemmy.mmbank.domain.usecase.TransferMatcher
import java.math.BigDecimal

/**
 * Money the user moves between places of their own (0.204.0). Pure.
 *
 * A bank's message of a transfer doesn't say whose the other side is, so a transfer counted as
 * spending until its type was changed by hand. Now the payment asks once, "Where did it go?" (or
 * "Where did it come from?" for money in), and the answer files it: someone else (it stays spending
 * or income), one of the user's accounts (the other side is added, or linked when it is in Activity
 * already), or the user's own money outside the app (not spending).
 */
object OwnMove {

    /** Rule label of the side added for an account that sent no message of it. */
    const val LABEL = "own.move"

    /** The other side in Activity can be this far away in time. */
    const val LINK_WINDOW_MILLIS = 24L * 60 * 60 * 1000

    /** A message of an added side can still arrive this much later: a transfer abroad takes days. */
    const val LATE_MILLIS = 72L * 60 * 60 * 1000

    /** The two sides of a move can differ by this part of the amount: fees and exchange rates. */
    const val TOLERANCE = 0.03

    private val SALARY = Regex("(?<![A-Za-z])(?:salary|payroll|wages?)(?![A-Za-z])|راتب", RegexOption.IGNORE_CASE)

    /** "You have received AED 200 from Omar": money in from someone, or from one of the user's own. */
    private val RECEIVED_FROM = Regex(
        "(?<![A-Za-z])received(?![A-Za-z]).{0,60}?(?<![A-Za-z])from(?![A-Za-z])|(?:استلام|استلمت).{0,60}?\\sمن\\s",
        RegexOption.IGNORE_CASE,
    )

    /** Money that arrived another way than by a transfer: it never stands for an added side. */
    private val NOT_A_TRANSFER = Regex(
        "(?<![A-Za-z])(?:salary|payroll|refund(?:ed)?|reversal|cashback|cheque|cash\\s+deposit|interest|profit)(?![A-Za-z])" +
            "|راتب|استرداد|استرجاع|شيك",
        RegexOption.IGNORE_CASE,
    )

    // --- Which payments ask ---

    /**
     * Whether [tx] is asked where it went or came from: a bank transfer nobody has filed yet. Its
     * category is none, or only the guess that it was a transfer.
     */
    fun asks(tx: Transaction): Boolean =
        !tx.kindUserSet && !tx.excludeFromStats && tx.refundOfId == null && canAnswer(tx) &&
            tx.kind == TransactionKind.defaultFor(tx.direction) &&
            (tx.categorySource == AssignmentSource.DEFAULT || tx.categorySource == AssignmentSource.KEYWORD) &&
            (tx.categoryId == null || tx.spendingCategory == SpendingCategory.TRANSFERS) &&
            looksLikeTransfer(tx)

    /** Whether the bank's own words say the money moved by a transfer. */
    fun looksLikeTransfer(tx: Transaction): Boolean {
        val text = tx.rawMessage?.takeIf { it.isNotBlank() } ?: return false
        val said = TextNormalizer.normalize(text)
        if (SALARY.containsMatchIn(said)) return false
        if (tx.direction == TransactionDirection.CREDIT) {
            return TransferHalf.saysTransfer(text) || (RECEIVED_FROM.containsMatchIn(said) && !NOT_A_TRANSFER.containsMatchIn(said))
        }
        if (CaptureCopies.parse(tx.captureCopies).any { it.half == Half.ORDER }) return true
        return when (TransferHalf.of(text)) {
            Half.ORDER -> true
            // A bare "debited from your account" that names nobody.
            Half.DEDUCTION -> tx.merchant.isNullOrBlank() || TransferHalf.saysTransfer(text)
            null -> TransferHalf.saysTransfer(text)
        }
    }

    /** Which payments an answer can be given about: real money in or out that is no side of a move yet. */
    fun canAnswer(tx: Transaction): Boolean =
        tx.linkedTransactionId == null && tx.loanAccountId == null &&
            tx.kind != TransactionKind.ADJUSTMENT && tx.kind != TransactionKind.REFUND && tx.kind != TransactionKind.CASHBACK

    // --- What the question offers ---

    /**
     * Rows in Activity that can be the other side of [tx]: the other way, another account or none,
     * within a day and [TOLERANCE] in value, nearest in time first. [inTxCurrency] restates a row in
     * [tx]'s currency (null when there is no rate).
     */
    fun candidates(
        tx: Transaction,
        rows: List<Transaction>,
        accountTypes: Map<Long, AccountType>,
        inTxCurrency: (Transaction) -> BigDecimal?,
    ): List<Transaction> =
        rows.filter { other ->
            other.id != tx.id && other.direction != tx.direction && other.isDemo == tx.isDemo &&
                canAnswer(other) && !other.excludeFromStats && !other.historyOnly &&
                // A row the user said was someone else's is no side of this move.
                (!other.kindUserSet || other.kind.isInternalMove) &&
                (other.accountId == null || other.accountId != tx.accountId) &&
                // A purchase made on a credit card is never money moved out.
                !(other.direction == TransactionDirection.DEBIT && accountTypes[other.accountId] == AccountType.CREDIT_CARD) &&
                kotlin.math.abs(other.timestampMillis - tx.timestampMillis) <= LINK_WINDOW_MILLIS &&
                inTxCurrency(other)?.let { close(tx.amount, it) } == true
        }.sortedBy { kotlin.math.abs(it.timestampMillis - tx.timestampMillis) }

    /** The accounts money can have gone to (or come from): the ones used last with [tx]'s account first. */
    fun destinations(tx: Transaction, accounts: List<Account>, rows: List<Transaction>): List<Account> {
        val byId = rows.associateBy { it.id }
        val lastUsed = HashMap<Long, Long>()
        for (row in rows) {
            val partner = row.linkedTransactionId?.let(byId::get)?.accountId ?: continue
            if (row.accountId != tx.accountId) continue
            lastUsed[partner] = maxOf(lastUsed[partner] ?: Long.MIN_VALUE, row.timestampMillis)
        }
        return accounts
            .filter { !it.archived && it.id != tx.accountId && it.isDemo == tx.isDemo }
            .sortedByDescending { lastUsed[it.id] ?: Long.MIN_VALUE }
    }

    /** The question for one or more payments: what it can offer. */
    data class Choices(
        val rows: List<Transaction>,
        /** Rows in Activity that can be the other side; for a single payment only. */
        val candidates: List<Transaction>,
        /** The accounts, the ones used last with the payment's account first. */
        val accounts: List<Account>,
        /** A connected exchange to offer, when no account stands for it. */
        val exchange: String?,
        /** For a single payment: its amount in each account's currency, null where there is no rate. */
        val arriving: Map<Long, BigDecimal?>,
    ) {
        /** Every payment is money in: "Where did it come from?". */
        val incoming: Boolean get() = rows.all { it.direction == TransactionDirection.CREDIT }
    }

    /**
     * What to ask about [ids] among [rows]; null when none of them can be moved. [convert] restates an
     * amount from one currency in another, or null without a rate. [connected] names a connected
     * exchange.
     */
    fun choices(
        ids: List<Long>,
        rows: List<Transaction>,
        accounts: List<Account>,
        connected: String?,
        convert: (BigDecimal, String, String) -> BigDecimal?,
    ): Choices? {
        val asked = rows.filter { it.id in ids && canAnswer(it) }
        if (asked.isEmpty()) return null
        val single = asked.singleOrNull()
        val first = asked.first()
        val shown = accounts.filter { it.isDemo == first.isDemo }
        val types = shown.associate { it.id to it.type }
        val destinations = destinations(first, shown, rows)
            // Several payments: an account one of them is on can still take the others.
            .let { list -> if (single != null) list else shown.filter { !it.archived } }
        return Choices(
            rows = asked,
            candidates = single?.let { row ->
                candidates(row, rows, types) { other -> convert(other.amount, other.currencyCode, row.currencyCode) }
            }.orEmpty(),
            accounts = destinations,
            exchange = connected?.takeIf { name -> shown.none { standsFor(it, name) } },
            arriving = single?.let { row ->
                destinations.associate { it.id to convert(row.amount, row.currencyCode, it.currencyCode) }
            }.orEmpty(),
        )
    }

    /** Whether [account] is the one the user keeps by hand for the exchange called [name]. */
    fun standsFor(account: Account, name: String): Boolean =
        account.type == AccountType.CRYPTO_SPOT &&
            (account.name.contains(name, ignoreCase = true) || account.bankName?.contains(name, ignoreCase = true) == true)

    // --- What an answer changes ---

    sealed interface Answer {
        /** Spending or income after all. */
        data object SomeoneElse : Answer

        /** The user's own money, to or from somewhere the app doesn't keep. */
        data object NotInApp : Answer

        /** A connected exchange: its balance is read from it, so no side is added. */
        data class Exchange(val name: String) : Answer

        /** One of the accounts; [arrived] holds the amount in its currency, per payment in another one. */
        data class ToAccount(val accountId: Long, val arrived: Map<Long, BigDecimal> = emptyMap()) : Answer

        /** The other side is this row in Activity. */
        data class Existing(val otherId: Long) : Answer
    }

    /** What an answer did, so that Undo can put it back. */
    data class Done(
        /** The changed payments as they were before. */
        val before: List<Transaction> = emptyList(),
        val addedIds: List<Long> = emptyList(),
        /** How far opening balances were moved so that old payments changed no corrected balance. */
        val shifts: Map<Long, BigDecimal> = emptyMap(),
    ) {
        /** How many of the user's payments the answer changed. */
        val count: Int get() = before.size
    }

    data class Plan(
        /** Rows to save as they are here. */
        val changed: List<Transaction> = emptyList(),
        /** Sides to add, each with the id of the payment it is the other side of. */
        val added: List<Pair<Long, Transaction>> = emptyList(),
    ) {
        val isEmpty: Boolean get() = changed.isEmpty() && added.isEmpty()
    }

    /**
     * What [answer] does to [rows]. [accounts] are the ones on the rows' side (real or Demo); [other]
     * is the row an [Answer.Existing] names. Rows that can't take the answer are left out.
     */
    fun plan(rows: List<Transaction>, answer: Answer, accounts: Map<Long, Account>, other: Transaction? = null): Plan {
        val eligible = rows.filter(::canAnswer)
        return when (answer) {
            Answer.SomeoneElse -> Plan(
                changed = eligible.map { it.copy(kind = TransactionKind.defaultFor(it.direction), kindUserSet = true) },
            )
            Answer.NotInApp -> Plan(changed = eligible.map { outside(it) })
            is Answer.Exchange -> Plan(
                changed = eligible.map { row ->
                    val where = if (row.direction == TransactionDirection.DEBIT) "To ${answer.name}" else "From ${answer.name}"
                    outside(row).copy(note = row.note?.takeIf { it.isNotBlank() } ?: where)
                },
            )
            is Answer.ToAccount -> {
                val to = accounts[answer.accountId] ?: return Plan()
                val legs = eligible.filter { it.accountId != to.id }.mapNotNull { row ->
                    val arrived = answer.arrived[row.id]
                        ?: row.amount.takeIf { row.currencyCode.equals(to.currencyCode, ignoreCase = true) }
                        ?: return@mapNotNull null
                    if (arrived.signum() <= 0) return@mapNotNull null
                    row to leg(row, row.accountId?.let(accounts::get), to, arrived)
                }
                Plan(
                    changed = legs.map { (row, leg) -> moved(row, leg.kind) },
                    added = legs.map { (row, leg) -> row.id to leg },
                )
            }
            is Answer.Existing -> {
                val row = eligible.singleOrNull() ?: return Plan()
                if (other == null || !canAnswer(other) || other.direction == row.direction) return Plan()
                val types = accounts.mapValues { it.value.type }
                val kind = TransferMatcher.pairKind(row, other, types)
                Plan(
                    changed = listOf(
                        moved(row, kind).copy(linkedTransactionId = other.id),
                        moved(other, kind).copy(linkedTransactionId = row.id),
                    ),
                )
            }
        }
    }

    /** [row] as one side of a move: not spending or income, and decided by the user. */
    private fun moved(row: Transaction, kind: TransactionKind): Transaction =
        row.copy(kind = kind, kindUserSet = true, spendingCategory = SpendingCategory.TRANSFERS, refundOfId = null)

    /** A move to somewhere the app doesn't keep. A payment in no account then needs none either. */
    private fun outside(row: Transaction): Transaction {
        val kind = if (row.kind == TransactionKind.CARD_PAYMENT) TransactionKind.CARD_PAYMENT else TransactionKind.TRANSFER
        return moved(row, kind).copy(historyOnly = row.historyOnly || row.accountId == null)
    }

    /** The other side of [row] on [to], where [arrived] landed (or left from, for money in). */
    private fun leg(row: Transaction, own: Account?, to: Account, arrived: BigDecimal): Transaction {
        val here = own?.let(::endpoint)
        val there = endpoint(to)
        val out = row.direction == TransactionDirection.DEBIT
        val draft = TransferLegs.Draft(
            from = if (out) here else there,
            to = if (out) there else here,
            amount = if (out) row.amount else arrived,
            toAmount = if (out) arrived else row.amount,
            timestampMillis = row.timestampMillis,
            note = "Transfer".takeIf { own == null },
        )
        val legs = TransferLegs.build(draft, label = LABEL)
        return (if (out) legs.second else legs.first)!!.copy(isDemo = row.isDemo)
    }

    private fun endpoint(account: Account) = TransferLegs.Endpoint(account.id, account.name, account.type, account.currencyCode)

    // --- A message that arrives for a side already added ---

    /**
     * Which added side the bank's message [row] stands for: the same account and way, close in value,
     * and no earlier than a day before it. Null when the message is money of its own.
     */
    fun replacedBy(row: Transaction, added: List<Transaction>): Transaction? {
        if (row.accountId == null || row.kind == TransactionKind.ATM || !canAnswer(row)) return null
        if (row.rawMessage?.let { NOT_A_TRANSFER.containsMatchIn(TextNormalizer.normalize(it)) } == true) return null
        // Money out must say it was a transfer (a purchase of the same amount is common); money in
        // must say so or name nobody.
        if ((row.direction == TransactionDirection.DEBIT || !row.merchant.isNullOrBlank()) && !looksLikeTransfer(row)) return null
        return added
            .filter {
                it.matchedRuleName == LABEL && it.linkedTransactionId != null && it.isDemo == row.isDemo &&
                    it.accountId == row.accountId && it.direction == row.direction &&
                    it.currencyCode.equals(row.currencyCode, ignoreCase = true) &&
                    row.timestampMillis - it.timestampMillis in -LINK_WINDOW_MILLIS..LATE_MILLIS &&
                    close(it.amount, row.amount)
            }
            .minWithOrNull(
                compareBy<Transaction> { (it.amount - row.amount).abs() }
                    .thenBy { kotlin.math.abs(row.timestampMillis - it.timestampMillis) },
            )
    }

    /** Whether [other] is within [TOLERANCE] of [amount]. */
    fun close(amount: BigDecimal, other: BigDecimal): Boolean {
        val expected = amount.toDouble()
        return expected > 0.0 && kotlin.math.abs(other.toDouble() - expected) / expected <= TOLERANCE
    }
}

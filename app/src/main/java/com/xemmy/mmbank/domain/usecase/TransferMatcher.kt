package com.xemmy.mmbank.domain.usecase

import com.xemmy.mmbank.domain.ledger.OwnMove
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.paylater.PayLaterProviders
import com.xemmy.mmbank.domain.paylater.TabbyMoney
import kotlin.math.abs

/**
 * Pairs the two messages one movement of the user's own money generates -- a
 * debit leaving one account and a credit landing on another -- into a linked
 * pair, so neither leg is counted as spending or income. The classic case is
 * a credit-card payment: "AED 2,700 debited from *541" plus "your payment of
 * AED 2,700 for card ending *392 has been credited".
 *
 * [com.xemmy.mmbank.data.repository.TransactionRepositoryImpl] fetches the
 * (already amount/currency/opposite-direction/unlinked-filtered) candidates
 * from Room; this is the pure decision of which one -- if any -- is the real
 * counterpart.
 *
 * A pairing is only ever made when at least one side is already known to be
 * an internal move ([TransactionKind.isInternalMove], set by
 * [com.xemmy.mmbank.domain.ledger.TransactionKindDetector]). Two ordinary
 * same-amount transactions are never linked just for coinciding in time --
 * and, unlike the old keyword-based check, an ATM withdrawal or a message
 * that merely mentions "transfer" no longer qualifies a row on its own.
 *
 * Other guards:
 *  - both legs on the same account is never a transfer;
 *  - a leg the user explicitly classified as something else
 *    ([Transaction.kindUserSet]) is never pulled into a pair;
 *  - card payments get a [CARD_PAYMENT_WINDOW_MILLIS] window, because banks
 *    often post the card-side credit a day or two after the debit; plain
 *    transfers keep the tight [MATCH_WINDOW_MILLIS].
 *
 * Rapid back-to-back identical-amount payments still pair correctly: the
 * caller only passes candidates with `linkedTransactionId IS NULL`, and the
 * closest in time wins.
 */
object TransferMatcher {

    /** How close in time the two legs of a plain transfer must land to be paired. */
    const val MATCH_WINDOW_MILLIS = 10 * 60 * 1000L

    /** Card-side credits often post a day or two late. */
    const val CARD_PAYMENT_WINDOW_MILLIS = 72 * 60 * 60 * 1000L

    /** The widest window any pairing can use -- what the candidate query should fetch. */
    const val MAX_WINDOW_MILLIS = CARD_PAYMENT_WINDOW_MILLIS

    /**
     * The best still-unlinked candidate to pair with [inserted], or null if
     * none qualifies. [accountTypes] maps account ids to their type, so a
     * credit landing on a credit card is recognized as a card payment.
     */
    fun bestMatch(
        inserted: Transaction,
        candidates: List<Transaction>,
        accountTypes: Map<Long, AccountType> = emptyMap(),
    ): Transaction? {
        if (!canBeLeg(inserted, accountTypes)) return null
        return candidates
            .asSequence()
            .filter { it.id != inserted.id }
            .filter { it.direction != inserted.direction }
            .filter { canBeLeg(it, accountTypes) }
            .filter { it.accountId == null || inserted.accountId == null || it.accountId != inserted.accountId }
            .filter { inserted.kind.isInternalMove || it.kind.isInternalMove || isTopUpPair(inserted, it) }
            .filter { tabbyMayPair(inserted, it, accountTypes) && tabbyMayPair(it, inserted, accountTypes) }
            .filter { abs(it.timestampMillis - inserted.timestampMillis) <= windowFor(inserted, it, accountTypes) }
            .minByOrNull { abs(it.timestampMillis - inserted.timestampMillis) }
    }

    /**
     * A Tabby top-up and the bank's transfer that paid it: neither says "my own money", the two
     * together do. With no such debit the top-up stays money received.
     */
    private fun isTopUpPair(a: Transaction, b: Transaction): Boolean {
        val (topUp, paid) = when {
            TabbyMoney.isTopUp(a) -> a to b
            TabbyMoney.isTopUp(b) -> b to a
            else -> return false
        }
        return paid.direction == TransactionDirection.DEBIT && !PayLaterProviders.isProviderSender(paid.sender) &&
            OwnMove.looksLikeTransfer(paid)
    }

    /** A payment of the Tabby Card pairs only with money landing on a card. */
    private fun tabbyMayPair(leg: Transaction, other: Transaction, accountTypes: Map<Long, AccountType>): Boolean =
        !TabbyMoney.isCardPayment(leg) || other.accountId?.let { accountTypes[it] } == AccountType.CREDIT_CARD

    /** The kind both legs of a linked pair get. */
    fun pairKind(a: Transaction, b: Transaction, accountTypes: Map<Long, AccountType> = emptyMap()): TransactionKind =
        if (isCardPayment(a, b, accountTypes)) TransactionKind.CARD_PAYMENT else TransactionKind.TRANSFER

    /**
     * Whether [t] can be either leg of a pair, whichever leg arrived last. A one-sided kind (ATM,
     * refund, cashback) or a purchase made ON a credit card never is; a kind the user chose is final.
     */
    private fun canBeLeg(t: Transaction, accountTypes: Map<Long, AccountType>): Boolean {
        if (t.kindUserSet) return t.kind.isInternalMove
        if (!t.kind.isInternalMove && t.kind != TransactionKind.defaultFor(t.direction)) return false
        return !(t.direction == TransactionDirection.DEBIT && t.accountId?.let { accountTypes[it] } == AccountType.CREDIT_CARD)
    }

    private fun windowFor(a: Transaction, b: Transaction, accountTypes: Map<Long, AccountType>): Long =
        if (isCardPayment(a, b, accountTypes)) CARD_PAYMENT_WINDOW_MILLIS else MATCH_WINDOW_MILLIS

    private fun isCardPayment(a: Transaction, b: Transaction, accountTypes: Map<Long, AccountType>): Boolean =
        a.kind == TransactionKind.CARD_PAYMENT || b.kind == TransactionKind.CARD_PAYMENT ||
            listOf(a, b).any { leg -> leg.accountId?.let { accountTypes[it] } == AccountType.CREDIT_CARD }
}

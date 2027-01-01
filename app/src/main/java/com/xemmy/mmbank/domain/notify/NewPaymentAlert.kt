package com.xemmy.mmbank.domain.notify

import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.CategoryFlow
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.parser.CategorySuggestionEngine

/**
 * The opt-in "new payment" alert (L7, 0.182.0): a payment captured with no category gets a phone
 * notification with up to [MAX_CHOICES] likely categories as buttons, so one tap files it (and
 * teaches the app that shop) without opening the app. Pure: the app side only fetches the data,
 * posts the notification and writes the pick.
 */
object NewPaymentAlert {

    /** Buttons for categories; Android shows three actions at most and the third is "More". */
    const val MAX_CHOICES = 2

    /**
     * How long to wait after capture before deciding. Capture's own matching (a Pay Later
     * payment taking its purchase's category, a bill) runs right after the row lands; a row it
     * files needs no alert. Kept short: the capture's broadcast has already finished by then.
     */
    const val SETTLE_MILLIS = 3_000L

    /** How far back "the categories you use most" looks. */
    const val RECENT_DAYS = 90L

    /** One button: the category it files the payment under. */
    data class Choice(val categoryId: Long, val name: String, val icon: String)

    /**
     * Whether [tx] may raise the alert: the switch is on, and it is a real, live (SMS or bank
     * app), fresh purchase from a named shop that is still without a category. Never a Demo row,
     * a pasted or imported message, a hand-entered row, a transfer, a card payment or a refund.
     */
    fun shouldSend(tx: Transaction, nowMillis: Long, enabled: Boolean): Boolean =
        enabled &&
            tx.id > 0 &&
            !tx.isDemo &&
            tx.categoryId == null &&
            tx.direction == TransactionDirection.DEBIT &&
            LedgerMath.isSpend(tx) &&
            !tx.merchant.isNullOrBlank() &&
            tx.source in LIVE_SOURCES &&
            nowMillis - tx.timestampMillis in -CLOCK_SKEW_MILLIS..FRESHNESS_MILLIS

    /**
     * Up to [limit] categories to offer for [tx], best first, each with a reason behind it:
     * 1. what the user filed this shop's earlier payments under (most often first);
     * 2. the suggestion engine's evidence: a waiting AI pick that matches a category, the
     *    built-in keyword guess, a category named in the text (never its "whatever's left" fill);
     * 3. the expense categories the user files payments under most over the last [RECENT_DAYS].
     * Only existing expense categories (never "Uncategorized", never a not-yet-created AI name),
     * each once. Empty when nothing qualifies: the alert then offers only "More".
     */
    fun choices(
        tx: Transaction,
        categories: List<Category>,
        history: List<Transaction>,
        nowMillis: Long,
        limit: Int = MAX_CHOICES,
    ): List<Choice> {
        val byId = categories
            .filter { it.flow == CategoryFlow.EXPENSE && !it.name.equals(UNCATEGORIZED, ignoreCase = true) }
            .associateBy { it.id }
        val ranked = LinkedHashSet<Long>()
        ranked += sameShop(tx, history)
        CategorySuggestionEngine.suggest(tx, categories, limit = categories.size.coerceAtLeast(1), fillWithRest = false)
            .mapNotNullTo(ranked) { it.categoryId }
        ranked += mostUsed(history, nowMillis - RECENT_DAYS * DAY_MILLIS)
        return ranked.asSequence()
            .mapNotNull { byId[it] }
            .take(limit)
            .map { Choice(it.id, it.name, it.icon) }
            .toList()
    }

    /** Categories of this shop's earlier real payments, most used first (ties: the newer first). */
    internal fun sameShop(tx: Transaction, history: List<Transaction>): List<Long> {
        val key = shopKey(tx) ?: return emptyList()
        return rank(history.filter { it.id != tx.id && shopKey(it) == key })
    }

    /** Expense categories of real purchases since [sinceMillis], most used first. */
    internal fun mostUsed(history: List<Transaction>, sinceMillis: Long): List<Long> =
        rank(history.filter { it.timestampMillis >= sinceMillis && LedgerMath.isSpend(it) })

    private fun rank(rows: List<Transaction>): List<Long> = rows
        .filter { !it.isDemo && it.categoryId != null }
        .groupBy { it.categoryId!! }
        .entries
        .sortedWith(
            compareByDescending<Map.Entry<Long, List<Transaction>>> { it.value.size }
                .thenByDescending { entry -> entry.value.maxOf { it.timestampMillis } }
                .thenBy { it.key },
        )
        .map { it.key }

    private fun shopKey(tx: Transaction): String? = tx.merchant?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    private val LIVE_SOURCES = setOf(TransactionSource.SMS, TransactionSource.PUSH_NOTIFICATION)

    private const val UNCATEGORIZED = "Uncategorized"
    private const val DAY_MILLIS = 24L * 60 * 60 * 1000

    /** An alert about a payment from two days ago is noise; capture that late is a backlog. */
    private const val FRESHNESS_MILLIS = 48L * 60 * 60 * 1000

    /** A notification's post time can run slightly ahead of this device's clock. */
    private const val CLOCK_SKEW_MILLIS = 5L * 60 * 1000
}

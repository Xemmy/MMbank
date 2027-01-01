package com.xemmy.mmbank.ui.screens.search

import com.xemmy.mmbank.ui.designsystem.moneyDisplayString
import com.xemmy.mmbank.ui.designsystem.parseMoneyInput
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.ParsingRule
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.parser.MerchantNormalizer
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.dates
import com.xemmy.mmbank.ui.util.join
import java.time.Instant
import java.time.ZoneId

/** Somewhere a search result can take the user. Pure data; the screen maps it to navigation. */
sealed interface SearchTarget {
    data class Route(val route: String) : SearchTarget
    data class Merchant(val merchant: String) : SearchTarget
    data class Rule(val ruleId: Long) : SearchTarget

    /** One saved payment: the search screen opens its detail sheet in place. */
    data class Payment(val transactionId: Long) : SearchTarget
}

enum class SearchKind {
    DESTINATION, MERCHANT, TRANSACTION, ACCOUNT, RULE;

    /** The heading over this kind's results. */
    fun label(say: Say = Say.English): String = when (this) {
        DESTINATION -> say("search_kind_destination", "Go to")
        MERCHANT -> say("search_kind_merchant", "Shops")
        TRANSACTION -> say("merchant_payments", "Transactions")
        ACCOUNT -> say("tab_accounts", "Accounts")
        RULE -> say("settings_row_rules", "Parsing rules")
    }
}

data class SearchResult(
    val kind: SearchKind,
    val title: String,
    val subtitle: String,
    val target: SearchTarget,
    val score: Int,
)

/** A screen or setting the user can jump to by name. [keywords] are extra words that should find it. */
data class SearchDestination(val title: String, val keywords: String, val route: String)

/**
 * One search across screens and settings, merchants, transactions, accounts
 * and parsing rules (backlog B.5 #2). Pure, so the whole ranking is unit
 * tested.
 *
 * Every word of the query must appear (in any order, as a prefix or inside a
 * word) for a row to match. Ranking: exact title > title starts with the
 * query > every word starts a word of the title > plain contains. Results of one
 * [SearchKind] stay together under one heading; the kind with the best match
 * comes first (screens first on a tie), and each kind is capped so one chatty
 * merchant can't push everything else off the list.
 */
object GlobalSearch {

    const val MIN_QUERY_CHARS = 2
    const val PER_KIND_LIMIT = 5
    const val TOTAL_LIMIT = 30
    const val RECENT_LIMIT = 5

    fun search(
        query: String,
        transactions: List<Transaction>,
        accounts: List<Account>,
        rules: List<ParsingRule>,
        destinations: List<SearchDestination>,
        zone: ZoneId = ZoneId.systemDefault(),
        hideAmounts: Boolean = false,
        say: Say = Say.English,
    ): List<SearchResult> {
        val q = normalize(query)
        if (q.length < MIN_QUERY_CHARS) return emptyList()
        val words = q.split(' ')

        val all = buildList {
            addAll(destinationResults(q, words, destinations))
            addAll(merchantResults(q, words, transactions, say))
            addAll(transactionResults(q, words, transactions, zone, hideAmounts, say))
            addAll(accountResults(q, words, accounts, say))
            addAll(ruleResults(q, words, rules, say))
        }
        return all
            .groupBy { it.kind }
            .mapValues { (_, rows) -> rows.sortedByDescending { it.score }.take(PER_KIND_LIMIT) }
            .entries
            .sortedWith(compareByDescending<Map.Entry<SearchKind, List<SearchResult>>> { it.value.first().score }.thenBy { it.key.ordinal })
            .flatMap { it.value }
            .take(TOTAL_LIMIT)
    }

    /** The newest payments, offered before anything is typed. */
    fun recent(
        transactions: List<Transaction>,
        zone: ZoneId = ZoneId.systemDefault(),
        hideAmounts: Boolean = false,
        say: Say = Say.English,
    ): List<SearchResult> = transactions
        .sortedByDescending { it.timestampMillis }
        .take(RECENT_LIMIT)
        .map { paymentResult(it, 0, zone, hideAmounts, say) }

    private val SPACES = Regex("\\s+")

    private fun normalize(text: String): String = text.trim().lowercase().replace(SPACES, " ")

    /** 0 = no match; otherwise higher is better. */
    internal fun score(text: String, query: String, words: List<String>): Int {
        val t = normalize(text)
        if (t.isEmpty()) return 0
        if (t == query) return 100
        if (words.any { !t.contains(it) }) return 0
        if (t.startsWith(query)) return 80
        val titleWords = t.split(' ', '-', '.', '/', '&')
        if (words.all { w -> titleWords.any { it.startsWith(w) } }) return 60
        return 40
    }

    private fun destinationResults(q: String, words: List<String>, destinations: List<SearchDestination>) =
        destinations.mapNotNull { d ->
            val s = maxOf(score(d.title, q, words), score(d.keywords, q, words) / 2)
            if (s == 0) null else SearchResult(SearchKind.DESTINATION, d.title, "", SearchTarget.Route(d.route), s)
        }

    private fun merchantResults(q: String, words: List<String>, transactions: List<Transaction>, say: Say): List<SearchResult> =
        transactions
            .filter { !it.merchant.isNullOrBlank() }
            .groupBy { MerchantNormalizer.key(it.merchant).ifEmpty { it.merchant!!.trim().lowercase() } }
            .values
            .mapNotNull { rows ->
                val name = rows.maxByOrNull { it.timestampMillis }!!.merchant!!.trim()
                val s = score(name, q, words)
                if (s == 0) null else Triple(name, rows.size, s)
            }
            .sortedByDescending { (_, _, s) -> s }
            .take(PER_KIND_LIMIT)
            .map { (name, payments, s) ->
                SearchResult(
                    SearchKind.MERCHANT, name,
                    say("search_payments", "Payments: %1\$s", payments.toString()),
                    SearchTarget.Merchant(name), s,
                )
            }

    private fun transactionResults(
        q: String,
        words: List<String>,
        transactions: List<Transaction>,
        zone: ZoneId,
        hideAmounts: Boolean,
        say: Say,
    ): List<SearchResult> {
        // "1,250" and Arabic digits ("١٢٠٫٥") are amounts too.
        val queryAmount = if (words.size == 1) parseMoneyInput(q)?.takeIf { it.signum() > 0 } else null
        // A shop's name comes back hundreds of times: score each spelling once.
        val nameScores = HashMap<String, Int>()
        return transactions
            .mapNotNull { tx ->
                val merchantScore = nameScores.getOrPut(tx.merchant.orEmpty()) { score(tx.merchant.orEmpty(), q, words) }
                // A typed number matches an amount exactly ("120.5" finds AED 120.50), never as a loose substring.
                val amountScore = if (queryAmount != null && tx.amount.compareTo(queryAmount) == 0) 70 else 0
                val s = maxOf(merchantScore, amountScore)
                if (s == 0) null else tx to s
            }
            // Only the rows that will be shown are worded: with years of history a short word matches thousands.
            .sortedWith(compareByDescending<Pair<Transaction, Int>> { it.second }.thenByDescending { it.first.timestampMillis })
            .take(PER_KIND_LIMIT)
            .map { (tx, s) -> paymentResult(tx, s, zone, hideAmounts, say) }
    }

    private fun paymentResult(tx: Transaction, score: Int, zone: ZoneId, hideAmounts: Boolean, say: Say): SearchResult {
        val date = Instant.ofEpochMilli(tx.timestampMillis).atZone(zone).toLocalDate()
        // Hide balances masks the figure (the row still matches a typed amount).
        val amount = moneyDisplayString(tx.amount.toDouble(), tx.currencyCode, tx.kind, hideAmounts)
        return SearchResult(
            SearchKind.TRANSACTION,
            tx.merchant?.takeIf { it.isNotBlank() } ?: say("no_merchant", "No merchant"),
            say.join(listOf(amount, say.dates().date(date))),
            when {
                tx.id > 0 -> SearchTarget.Payment(tx.id)
                !tx.merchant.isNullOrBlank() -> SearchTarget.Merchant(tx.merchant.trim())
                else -> SearchTarget.Route("transactions")
            },
            score,
        )
    }

    private fun accountResults(q: String, words: List<String>, accounts: List<Account>, say: Say): List<SearchResult> =
        accounts.mapNotNull { a ->
            val s = maxOf(
                score(a.name, q, words),
                score(a.bankName.orEmpty(), q, words),
                // The visible ending: "1234" finds the account whose number ends in it.
                if (words.size == 1 && a.accountNumber?.takeLast(4)?.let { it == q } == true) 70 else 0,
            )
            if (s == 0) {
                null
            } else {
                val detail = say.join(listOfNotNull(a.bankName?.takeIf { it.isNotBlank() }, a.currencyCode))
                SearchResult(SearchKind.ACCOUNT, a.name, detail, SearchTarget.Route("accounts"), s)
            }
        }

    private fun ruleResults(q: String, words: List<String>, rules: List<ParsingRule>, say: Say): List<SearchResult> =
        rules.mapNotNull { r ->
            val s = score(r.name, q, words)
            if (s == 0) null else SearchResult(
                SearchKind.RULE, r.name,
                if (r.enabled) say("search_rule_on", "On") else say("search_rule_off", "Off"),
                SearchTarget.Rule(r.id), s,
            )
        }
}

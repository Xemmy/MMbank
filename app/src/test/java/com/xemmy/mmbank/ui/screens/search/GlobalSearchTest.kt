package com.xemmy.mmbank.ui.screens.search

import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.ParsingRule
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.ui.screens.plan.PlanEntry
import com.xemmy.mmbank.ui.screens.settings.SettingsEntry
import java.math.BigDecimal
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlobalSearchTest {

    private val utc = ZoneOffset.UTC
    private var nextTime = 1_700_000_000_000L

    private fun tx(
        merchant: String?,
        amount: String = "50.00",
        direction: TransactionDirection = TransactionDirection.DEBIT,
        id: Long = 0,
    ) =
        Transaction(
            id = id, amount = BigDecimal(amount), currencyCode = "AED", direction = direction, merchant = merchant,
            source = TransactionSource.SMS, timestampMillis = nextTime.also { nextTime += 60_000 },
        )

    private fun account(name: String, bank: String? = null, number: String? = null) =
        Account(name = name, type = AccountType.CHECKING, currencyCode = "AED", accountNumber = number, bankName = bank)

    private fun rule(id: Long, name: String, enabled: Boolean = true) =
        ParsingRule(id = id, name = name, pattern = "x", direction = TransactionDirection.DEBIT, enabled = enabled)

    private fun run(
        query: String,
        txs: List<Transaction> = emptyList(),
        accounts: List<Account> = emptyList(),
        rules: List<ParsingRule> = emptyList(),
        destinations: List<SearchDestination> = SearchDestinations.all(),
        hidden: Boolean = false,
    ) = GlobalSearch.search(query, txs, accounts, rules, destinations, utc, hideAmounts = hidden)

    @Test
    fun `a blank or one-character query finds nothing`() {
        assertTrue(run("", txs = listOf(tx("Noon"))).isEmpty())
        assertTrue(run(" a ", txs = listOf(tx("Aster"))).isEmpty())
    }

    @Test
    fun `merchants are grouped by brand with a count and open the merchant screen`() {
        val result = run("carrefour", txs = listOf(tx("CARREFOUR DUBAI"), tx("Carrefour"), tx("Noon")))
            .single { it.kind == SearchKind.MERCHANT }
        assertEquals("Payments: 2", result.subtitle)
        assertTrue(result.target is SearchTarget.Merchant)
    }

    @Test
    fun `an exact title outranks a prefix, which outranks a mid-word match`() {
        val rows = run("noon", txs = listOf(tx("Noon"), tx("Noon Food"), tx("Afternoon Cafe")))
            .filter { it.kind == SearchKind.MERCHANT }
        assertEquals(listOf("Noon", "Noon Food", "Afternoon Cafe"), rows.map { it.title })
    }

    @Test
    fun `every word has to match, in any order`() {
        val txs = listOf(tx("Union Coop Dubai"), tx("Union Bank"))
        val rows = run("coop union", txs = txs).filter { it.kind == SearchKind.MERCHANT }
        assertEquals(listOf("Union Coop Dubai"), rows.map { it.title })
    }

    @Test
    fun `a typed amount finds the transaction with exactly that amount`() {
        val rows = run("120.5", txs = listOf(tx("Noon", "120.50"), tx("Lulu", "1120.50"), tx("Zara", "20")))
            .filter { it.kind == SearchKind.TRANSACTION }
        assertEquals(listOf("Noon"), rows.map { it.title })
    }

    @Test
    fun `transaction rows show the signed amount and date`() {
        val row = run("noon", txs = listOf(tx("Noon", "12.50", TransactionDirection.CREDIT)))
            .single { it.kind == SearchKind.TRANSACTION }
        assertTrue(row.subtitle, row.subtitle.startsWith("+12.50 AED · 14 Nov 2023"))
    }

    @Test
    fun `accounts match by name, bank or the last four digits of the number`() {
        val accounts = listOf(account("Daily", bank = "ADCB", number = "9876541234"), account("Savings", bank = "ENBD"))
        assertEquals(listOf("Daily"), run("adcb", accounts = accounts).filter { it.kind == SearchKind.ACCOUNT }.map { it.title })
        assertEquals(listOf("Daily"), run("1234", accounts = accounts).filter { it.kind == SearchKind.ACCOUNT }.map { it.title })
        assertTrue(run("876", accounts = accounts).none { it.kind == SearchKind.ACCOUNT })
    }

    @Test
    fun `rules open the rule editor and say when they are off`() {
        val rows = run("adcb", rules = listOf(rule(7, "ADCB debit card", enabled = false)))
            .filter { it.kind == SearchKind.RULE }
        assertEquals(SearchTarget.Rule(7), rows.single().target)
        assertEquals("Off", rows.single().subtitle)
    }

    @Test
    fun `screens and settings are found by title or by keyword`() {
        fun titles(q: String) = run(q).filter { it.kind == SearchKind.DESTINATION }.map { it.title }
        assertTrue(titles("budgets").contains("Budgets"))
        assertTrue(titles("pin").contains("App lock & PIN"))
        assertTrue(titles("forex").contains("Currency & preferences"))
        assertTrue(titles("export").contains("Backup & restore"))
    }

    @Test
    fun `a title match outranks a keyword-only match`() {
        val results = run("backup").filter { it.kind == SearchKind.DESTINATION }
        assertEquals("Backup & restore", results.first().title)
    }

    @Test
    fun `each kind is capped so one merchant cannot flood the list`() {
        val txs = listOf("Alpha", "Bravo", "Charlie", "Delta", "Echo", "Foxtrot", "Golf", "Hotel").map { tx("Noon $it") }
        val rows = run("noon", txs = txs)
        assertEquals(GlobalSearch.PER_KIND_LIMIT, rows.count { it.kind == SearchKind.MERCHANT })
        assertEquals(GlobalSearch.PER_KIND_LIMIT, rows.count { it.kind == SearchKind.TRANSACTION })
    }

    @Test
    fun `every settings row and plan tool is searchable`() {
        assertEquals(SettingsEntry.entries.toSet(), SearchDestinations.settingsEntriesCovered)
        val routes = SearchDestinations.all().map { it.route }
        PlanEntry.entries.forEach { assertTrue(it.route, it.route in routes) }
        SettingsEntry.entries.forEach { assertTrue(it.route, it.route in routes) }
    }

    @Test
    fun `a transaction with no merchant opens Activity instead`() {
        val row = run("50", txs = listOf(tx(null, "50"))).single { it.kind == SearchKind.TRANSACTION }
        assertEquals(SearchTarget.Route("transactions"), row.target)
    }

    @Test
    fun `a saved transaction opens its own detail sheet`() {
        val row = run("noon", txs = listOf(tx("Noon", id = 42))).single { it.kind == SearchKind.TRANSACTION }
        assertEquals(SearchTarget.Payment(42), row.target)
        // The merchant row still opens the merchant screen.
        assertTrue(run("noon", txs = listOf(tx("Noon", id = 42))).single { it.kind == SearchKind.MERCHANT }.target is SearchTarget.Merchant)
    }

    @Test
    fun `hide balances masks the amount but a typed amount still finds the row`() {
        val row = run("12.5", txs = listOf(tx("Noon", "12.50", id = 3)), hidden = true)
            .single { it.kind == SearchKind.TRANSACTION }
        assertFalse(row.subtitle, row.subtitle.contains("12.5"))
        assertFalse(row.subtitle, row.subtitle.contains("AED"))
        assertTrue(row.subtitle, row.subtitle.startsWith("••••••"))
        assertTrue(row.subtitle, row.subtitle.endsWith("14 Nov 2023"))
    }

    @Test
    fun `results of one kind stay together, the kind with the best match first`() {
        val rows = run(
            "noon",
            txs = listOf(tx("Noon"), tx("Afternoon Cafe"), tx("Noon Food")),
            accounts = listOf(account("Afternoon savings")),
            rules = listOf(rule(1, "Noon refunds")),
        )
        val kinds = rows.map { it.kind }
        assertEquals("kinds are mixed: $kinds", kinds.distinct().size, kinds.zipWithNext().count { (a, b) -> a != b } + 1)
        assertEquals(SearchKind.MERCHANT, kinds.first())
        assertEquals(SearchKind.ACCOUNT, kinds.last())
        val best = rows.groupBy { it.kind }.values.map { group -> group.maxOf { it.score } }
        assertEquals(best.sortedDescending(), best)
    }

    @Test
    fun `before anything is typed the newest five payments are offered`() {
        val txs = (1L..8L).map { tx("Shop $it", id = it) }
        val rows = GlobalSearch.recent(txs.shuffled(java.util.Random(1)), utc)
        assertEquals(listOf("Shop 8", "Shop 7", "Shop 6", "Shop 5", "Shop 4"), rows.map { it.title })
        assertEquals(SearchTarget.Payment(8), rows.first().target)
        assertTrue(GlobalSearch.recent(emptyList(), utc).isEmpty())
        val masked = GlobalSearch.recent(txs, utc, hideAmounts = true).first().subtitle
        assertFalse(masked, masked.contains("50"))
    }

    @Test
    fun `every place offered before typing exists and is offered once`() {
        val often = SearchDestinations.often().map { it.route }
        assertEquals(6, often.size)
        assertEquals(often.distinct(), often)
    }

    @Test
    fun `no two places share a name or a route`() {
        val all = SearchDestinations.all()
        assertEquals(all.map { it.route }.distinct().size, all.size)
        assertEquals(all.map { it.title }.distinct().size, all.size)
    }

    @Test
    fun `in Arabic a place answers to its Arabic and its English name`() {
        val arabic = object : Say {
            override fun invoke(key: String, english: String, vararg args: Any?): String =
                if (key == "plan_entry_budgets") "الميزانيات" else english
        }
        val places = SearchDestinations.all(arabic)
        fun first(q: String) = run(q, destinations = places).first { it.kind == SearchKind.DESTINATION }.title
        assertEquals("الميزانيات", first("الميز"))
        assertTrue(run("budgets", destinations = places).any { it.title == "الميزانيات" })
    }

    @Test
    fun `with thousands of matches the best come first and the newest of those`() {
        // Every other payment is at a shop that only contains the word; the exact name still leads.
        val txs = (1L..4_000L).map { tx(if (it % 2 == 0L) "Noon" else "Afternoon Cafe", id = it) }.shuffled(java.util.Random(5))
        val rows = run("noon", txs = txs)
        val payments = rows.filter { it.kind == SearchKind.TRANSACTION }
        assertEquals(listOf(4_000L, 3_998L, 3_996L, 3_994L, 3_992L), payments.map { (it.target as SearchTarget.Payment).transactionId })
        val shops = rows.filter { it.kind == SearchKind.MERCHANT }
        assertEquals(listOf("Noon" to "Payments: 2000", "Afternoon Cafe" to "Payments: 2000"), shops.map { it.title to it.subtitle })
    }
}

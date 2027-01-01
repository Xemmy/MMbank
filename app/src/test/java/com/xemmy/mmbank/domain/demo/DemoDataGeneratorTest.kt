package com.xemmy.mmbank.domain.demo

import com.xemmy.mmbank.data.local.entity.TransactionEntity
import com.xemmy.mmbank.data.local.entity.toDomain
import com.xemmy.mmbank.domain.account.CreditCardStatusCalculator
import com.xemmy.mmbank.domain.intelligence.SubscriptionRadarEngine
import com.xemmy.mmbank.domain.ledger.IntegrityChecker
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.TransactionCategory
import com.xemmy.mmbank.domain.model.TransactionDirection
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Validity of the disposable demo batch. Pure JVM: the clock and RNG are
 * injected, so output is deterministic and no Room/Android is involved. These
 * pin the invariants Demo mode relies on — everything tagged demo, referentially
 * intact, and a realistic spread.
 */
class DemoDataGeneratorTest {

    private val now = 1_700_000_000_000L

    /** Fake "inserted ids" — the temp key doubles as the row id for the test. */
    private fun idMap(batch: DemoDataGenerator.Batch) =
        batch.accounts.associate { it.key to it.key.toLong() }

    @Test
    fun `all accounts are demo and span several types including a card`() {
        val batch = DemoDataGenerator.generate(random = Random(1), now = now)
        assertTrue(batch.accounts.all { it.entity.isDemo })
        val types = batch.accounts.map { it.entity.type }.toSet()
        assertTrue("expected a credit card", AccountType.CREDIT_CARD in types)
        assertTrue("expected a variety of account types", types.size >= 4)
    }

    @Test
    fun `all transactions are demo, positive, and in the batch currency`() {
        val batch = DemoDataGenerator.generate(currency = "EUR", random = Random(2), now = now)
        val txns = batch.transactions(idMap(batch))
        assertTrue(txns.isNotEmpty())
        assertTrue(txns.all { it.isDemo })
        assertTrue(txns.all { it.amount > BigDecimal.ZERO })
        assertTrue(txns.all { it.currencyCode == "EUR" })
    }

    @Test
    fun `every transaction references an account in the batch`() {
        val batch = DemoDataGenerator.generate(random = Random(3), now = now)
        val ids = idMap(batch)
        val validIds = ids.values.toSet()
        assertTrue(batch.transactions(ids).all { it.accountId in validIds })
    }

    @Test
    fun `both directions and earned cashback are represented`() {
        val batch = DemoDataGenerator.generate(random = Random(4), now = now)
        val txns = batch.transactions(idMap(batch))
        assertTrue(txns.any { it.direction == TransactionDirection.CREDIT })
        assertTrue(txns.any { it.direction == TransactionDirection.DEBIT })
        assertTrue(txns.any { it.category == TransactionCategory.CASHBACK_EARNED })
    }

    @Test
    fun `timestamps fall within a recent window ending at now`() {
        val batch = DemoDataGenerator.generate(random = Random(5), now = now)
        val window = 200L * 86_400_000L
        assertTrue(batch.transactions(idMap(batch)).all { it.timestamp in (now - window)..now })
    }

    @Test
    fun `same seed produces identical output`() {
        fun run() = DemoDataGenerator.generate(random = Random(42), now = now)
            .let { b -> b.transactions(idMap(b)).map { it.amount to it.timestamp } }
        assertEquals(run(), run())
    }

    @Test
    fun `debit transactions are shared among the demo people`() {
        val batch = DemoDataGenerator.generate(random = Random(6), now = now)
        val txns = batch.transactions(idMap(batch))
        val people = txns.mapNotNull { it.person }.toSet()
        assertTrue("demo debits should carry demo people", people.isNotEmpty())
        assertTrue("only demo people are used", DemoDataGenerator.DEMO_PEOPLE.containsAll(people))
        assertTrue(
            "credits stay unassigned",
            txns.filter { it.direction == TransactionDirection.CREDIT }.all { it.person == null },
        )
    }

    @Test
    fun `demo rules are all flagged demo and cover both directions`() {
        val rules = DemoDataGenerator.generate(random = Random(7), now = now).rules
        assertTrue(rules.isNotEmpty())
        assertTrue(rules.all { it.isDemo })
        assertTrue(rules.any { it.direction == TransactionDirection.DEBIT })
        assertTrue(rules.any { it.direction == TransactionDirection.CREDIT })
    }

    // --- One story, whatever day Demo mode is switched on ---

    private val zone: ZoneId = ZoneOffset.ofHours(4)

    /** Month ends, month starts, a leap day, the days around the salary, the instalment and the savings transfer. */
    private val days = listOf(
        "2026-01-01", "2026-01-31", "2026-02-28", "2026-03-01", "2026-03-04", "2026-03-31", "2026-05-05", "2026-07-15",
        "2026-08-31", "2026-10-03", "2026-12-24", "2026-12-31", "2028-02-29",
    ).map(LocalDate::parse)

    private class Story(val today: LocalDate, val batch: DemoDataGenerator.Batch, val rows: List<TransactionEntity>) {
        val accounts = batch.accounts.map { it.entity.copy(id = it.key.toLong()).toDomain() }
        val payments = rows.map { it.toDomain() }

        fun balanceOf(account: Account): BigDecimal = payments.filter { it.accountId == account.id }
            .fold(account.openingBalance) { sum, t -> if (t.direction == TransactionDirection.CREDIT) sum + t.amount else sum - t.amount }
    }

    /** What the app holds once the batch is in, a move's two sides linked: at noon and in the first minutes of each day. */
    private fun stories(seeds: IntRange = 1..4): List<Story> = days.flatMap { day ->
        listOf(day.atTime(12, 0), day.atTime(0, 5)).flatMap { moment ->
            seeds.map { seed ->
                val batch = DemoDataGenerator.generate(random = Random(seed), now = moment.toInstant(ZoneOffset.ofHours(4)).toEpochMilli(), zone = zone)
                val rows = batch.transactions(idMap(batch)).mapIndexed { i, row -> row.copy(id = i + 1L) }.toMutableList()
                batch.moves.forEach { (a, b) ->
                    rows[a] = rows[a].copy(linkedTransactionId = rows[b].id)
                    rows[b] = rows[b].copy(linkedTransactionId = rows[a].id)
                }
                Story(day, batch, rows)
            }
        }
    }

    private fun Long.day(): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()

    @Test
    fun `no payment is still to come`() {
        stories().forEach { s ->
            val now = s.batch.accounts.first().entity.createdAt
            assertTrue("${s.today}", s.rows.all { it.timestamp in (now - 200L * 86_400_000L)..now })
        }
    }

    @Test
    fun `the app finds the two sample subscriptions and mistakes nothing else for one`() {
        // Many seeds: two purchases at one price a month apart are enough to look like a subscription.
        stories(1..40).forEach { s ->
            val found = SubscriptionRadarEngine.scan(s.payments, zone)
            assertEquals("${s.today}", setOf("Netflix", "Spotify"), found.active.map { it.subscription.merchant }.toSet())
            assertEquals("${s.today}", emptyList<String>(), found.possible.map { it.subscription.merchant })
        }
    }

    @Test
    fun `money moved between accounts has both sides and nothing needs repair`() {
        stories().forEach { s ->
            s.batch.moves.forEach { (a, b) ->
                assertEquals(0, s.rows[a].amount.compareTo(s.rows[b].amount))
                assertEquals(setOf(TransactionDirection.DEBIT, TransactionDirection.CREDIT), setOf(s.rows[a].direction, s.rows[b].direction))
                assertTrue(s.rows[a].accountId != s.rows[b].accountId)
            }
            val now = s.batch.accounts.first().entity.createdAt
            assertEquals("${s.today}", emptyList<IntegrityChecker.Issue>(), IntegrityChecker.check(s.accounts, s.payments, now).issues)
        }
    }

    @Test
    fun `the card owes its last statement, due in a few days, and is well within its limit`() {
        stories().forEach { s ->
            val card = s.accounts.single { it.type == AccountType.CREDIT_CARD }
            val status = CreditCardStatusCalculator.status(card, s.balanceOf(card), s.payments, s.today, zone)
            assertEquals("${s.today}", CreditCardStatusCalculator.Status.DUE_SOON, status.status)
            assertEquals("${s.today}", 6L, status.daysUntilDue)
            assertTrue("${s.today}: ${status.outstanding}", status.outstanding > BigDecimal.ZERO && status.utilisation!! < 0.7)
        }
    }

    @Test
    fun `a salary comes on the first of every month and the accounts stay above zero`() {
        stories().forEach { s ->
            val salaries = s.rows.filter { it.merchant == "Acme Corp Payroll" }.map { it.timestamp.day() }
            assertEquals("${s.today}", 4, salaries.size)
            assertTrue("${s.today}", salaries.all { it.dayOfMonth == 1 })
            if (s.today.dayOfMonth > 1) assertTrue("${s.today}", YearMonth.from(s.today) in salaries.map(YearMonth::from))
            s.accounts.filter { it.type == AccountType.CHECKING || it.type == AccountType.SAVINGS }.forEach { account ->
                val balance = s.balanceOf(account)
                assertTrue("${s.today} ${account.name}: $balance", balance > BigDecimal.ZERO)
            }
        }
    }

    @Test
    fun `the bills were paid and are due again a month later`() {
        stories().forEach { s ->
            assertEquals(2, s.batch.bills.size)
            s.batch.bills.forEach { bill ->
                val paid = s.rows.filter { it.merchant == bill.name }
                assertEquals(4, paid.size)
                val last = paid.maxBy { it.timestamp }
                assertEquals(last.timestamp, bill.lastPaidMillis)
                assertEquals(0, last.amount.compareTo(bill.amount))
                assertEquals(last.timestamp.day().plusMonths(1), bill.nextDueDateMillis.day())
                assertTrue("${s.today} ${bill.name}", bill.nextDueDateMillis.day() > s.today)
            }
        }
    }

    @Test
    fun `the instalments paid belong to the loan`() {
        stories().forEach { s ->
            val loan = s.accounts.single { it.type == AccountType.LOAN }
            val paid = s.rows.filter { it.loanAccountId != null }
            assertEquals(4, paid.size)
            assertTrue(paid.all { it.loanAccountId == loan.id && it.amount.compareTo(loan.nextInstallmentAmount) == 0 && it.accountId != loan.id })
        }
    }

    @Test
    fun `bills, goals, friends and the group are all flagged demo`() {
        val batch = DemoDataGenerator.generate(random = Random(8), now = now)
        assertTrue(batch.bills.isNotEmpty() && batch.bills.all { it.isDemo })
        assertTrue(batch.goals.isNotEmpty() && batch.goals.all { it.isDemo })
        assertTrue(batch.group.friends.isNotEmpty() && batch.group.friends.all { it.isDemo })
        assertTrue(batch.group.entity.isDemo)
    }

    @Test
    fun `a shared expense is shared by everyone and adds up`() {
        val group = DemoDataGenerator.generate(random = Random(9), now = now).group
        val friendIds = List(group.friends.size) { it + 11L }
        group.expenses.forEach { seed ->
            val expense = seed.toEntity(groupId = 5L, friendIds = friendIds, currencyCode = "USD")
            assertTrue(expense.paidByFriendId == null || expense.paidByFriendId in friendIds)
            val shares = seed.shares(expenseId = 7L, friendIds = friendIds, currencyCode = "USD")
            assertEquals(listOf<Long?>(null) + friendIds, shares.map { it.friendId })
            assertEquals(0, seed.amount.compareTo(shares.fold(BigDecimal.ZERO) { sum, share -> sum + share.owedAmount }))
        }
    }

    @Test
    fun `a pay later purchase is half paid and due soon`() {
        val batch = DemoDataGenerator.generate(currency = "EUR", random = Random(4), now = now, zone = ZoneOffset.UTC)
        val plan = batch.payLater.plan(payFromAccountId = 3, categoryId = null)
        val payments = batch.payLater.installments(planId = 7)
        assertTrue(plan.isDemo)
        assertEquals("EUR", plan.currencyCode)
        assertEquals(4, plan.installmentCount)
        assertEquals(0, plan.totalAmount.compareTo(payments.sumOf { it.amount }))
        assertEquals(listOf(1, 2, 3, 4), payments.map { it.number })
        assertTrue(payments.all { it.planId == 7L })
        assertEquals(listOf(true, true, false, false), payments.map { it.paidAtMillis != null })
        assertTrue("paid in the past", payments.take(2).all { it.paidAtMillis!! < now })
        assertTrue("the next one is still to come", payments[2].dueDateMillis > now)
    }
}

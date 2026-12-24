package com.xemmy.mmbank.domain.demo

import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.data.local.entity.AccountEntity
import com.xemmy.mmbank.data.local.entity.BillEntity
import com.xemmy.mmbank.data.local.entity.ExpenseSplitEntity
import com.xemmy.mmbank.data.local.entity.FriendEntity
import com.xemmy.mmbank.data.local.entity.GroupExpenseEntity
import com.xemmy.mmbank.data.local.entity.ParsingRuleEntity
import com.xemmy.mmbank.data.local.entity.PayLaterInstallmentEntity
import com.xemmy.mmbank.data.local.entity.PayLaterPlanEntity
import com.xemmy.mmbank.data.local.entity.SavingsGoalEntity
import com.xemmy.mmbank.data.local.entity.SplitGroupEntity
import com.xemmy.mmbank.data.local.entity.TransactionEntity
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.BillRecurrence
import com.xemmy.mmbank.domain.model.Currencies
import com.xemmy.mmbank.domain.model.PayLaterCadence
import com.xemmy.mmbank.domain.model.SpendingCategory
import com.xemmy.mmbank.domain.model.SplitType
import com.xemmy.mmbank.domain.model.TransactionCategory
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.paylater.PayLaterSchedule
import com.xemmy.mmbank.domain.split.SplitAllocator
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

/**
 * Builds a realistic, disposable batch of sample accounts (incl. a credit card
 * and a loan), plus transactions spanning several months, spending categories
 * and both directions, two bills, two savings goals, a Pay Later purchase and a shared group. They tell
 * one story, whatever day it is: a salary on the 1st, bills and the loan paid on
 * time, every card statement but the latest paid in full. Every row
 * is tagged `isDemo = true` so the "Demo mode" toggle can show them in place of
 * the real ledger and delete them cleanly. The sample subscriptions are not made
 * here: the app finds them in the sample payments, like it does in real ones.
 *
 * Pure Kotlin: the clock and the RNG are injected, so output is deterministic
 * under a seeded [Random] and the whole thing is unit-testable on the JVM.
 * Accounts carry temporary [SeedAccount.key]s; once inserted (and Room assigns
 * real ids) [Batch.transactions] resolves each transaction to its account id.
 */
object DemoDataGenerator {

    const val KEY_CHECKING = 1
    const val KEY_SAVINGS = 2
    const val KEY_CARD = 3
    const val KEY_LOAN = 4
    const val KEY_CRYPTO = 5

    /** Sample people demo transactions are shared between while Demo mode is on. */
    val DEMO_PEOPLE = listOf("Alex Rivera", "Sam Carter", "Jordan Blake")

    /** The monthly budget Demo mode starts with. */
    const val DEMO_MONTHLY_BUDGET = 1500.0

    /** An account to insert, paired with the temp key its transactions reference. */
    data class SeedAccount(val key: Int, val entity: AccountEntity)

    class Batch internal constructor(
        val accounts: List<SeedAccount>,
        val rules: List<ParsingRuleEntity>,
        val bills: List<BillEntity>,
        val goals: List<SavingsGoalEntity>,
        val group: SeedGroup,
        val payLater: SeedPayLater,
        private val pending: List<PendingTransaction>,
    ) {
        /**
         * Resolves each demo transaction's temp account key to the real
         * inserted row id, and its [SpendingCategory] to a dynamic category id
         * (see [com.xemmy.mmbank.domain.model.CategoryMigrationMapping]) when
         * the caller supplies one -- so demo mode showcases the unified
         * Categories screen the same way real captured transactions do.
         */
        fun transactions(idByKey: Map<Int, Long>, categoryIdByEnum: Map<SpendingCategory, Long> = emptyMap()): List<TransactionEntity> =
            pending.map {
                it.toEntity(idByKey.getValue(it.accountKey), categoryIdByEnum[it.spendingCategory], it.loanKey?.let(idByKey::getValue))
            }

        /** The two sides of each move between accounts, as places in [transactions]; link them once they have ids. */
        val moves: List<Pair<Int, Int>> =
            pending.indices.filter { pending[it].pair != null }.groupBy { pending[it].pair }.values.map { (a, b) -> a to b }
    }

    /**
     * A purchase being paid in parts, the first [paid] of them already. The payments are marked paid
     * without rows of their own, so nothing in the ledger reads as a subscription.
     */
    data class SeedPayLater(
        val merchant: String,
        val instalment: BigDecimal,
        val currencyCode: String,
        val dueDates: List<Long>,
        val paid: Int,
        val createdAt: Long,
    ) {
        fun plan(payFromAccountId: Long?, categoryId: Long?) = PayLaterPlanEntity(
            merchant = merchant,
            provider = "Tabby",
            totalAmount = instalment * BigDecimal(dueDates.size),
            currencyCode = currencyCode,
            installmentCount = dueDates.size,
            cadence = PayLaterCadence.MONTHLY,
            payFromAccountId = payFromAccountId,
            categoryId = categoryId,
            createdAt = createdAt,
            isDemo = true,
        )

        fun installments(planId: Long): List<PayLaterInstallmentEntity> = dueDates.mapIndexed { i, due ->
            PayLaterInstallmentEntity(
                planId = planId,
                number = i + 1,
                amount = instalment,
                dueDateMillis = due,
                paidAtMillis = due.takeIf { i < paid },
            )
        }
    }

    /** A shared group to insert: [friends] first, then [entity], then each expense with the ids those two got. */
    data class SeedGroup(val entity: SplitGroupEntity, val friends: List<FriendEntity>, val expenses: List<SeedExpense>)

    /** An expense everyone shares equally. [paidBy] is a friend's place in [SeedGroup.friends]; null = the user. */
    data class SeedExpense(val description: String, val amount: BigDecimal, val paidBy: Int?, val createdAt: Long) {

        fun toEntity(groupId: Long, friendIds: List<Long>, currencyCode: String) = GroupExpenseEntity(
            groupId = groupId,
            description = description,
            amount = amount,
            currencyCode = currencyCode,
            paidByFriendId = paidBy?.let(friendIds::get),
            splitType = SplitType.EQUAL,
            createdAt = createdAt,
        )

        /** What each person owes of it, the user (a null id) included. */
        fun shares(expenseId: Long, friendIds: List<Long>, currencyCode: String): List<ExpenseSplitEntity> =
            SplitAllocator.splitEqually(amount, listOf<Long?>(null) + friendIds, Currencies.decimals(currencyCode)).map { (id, owed) ->
                ExpenseSplitEntity(expenseId = expenseId, friendId = id, owedAmount = owed)
            }
    }

    internal data class PendingTransaction(
        val accountKey: Int,
        val amount: BigDecimal,
        val currencyCode: String,
        val direction: TransactionDirection,
        val merchant: String,
        val spendingCategory: SpendingCategory,
        val category: TransactionCategory,
        val timestampMillis: Long,
        val createdAt: Long,
        val kind: TransactionKind,
        val person: String? = null,
        /** The loan this pays an instalment of. */
        val loanKey: Int? = null,
        /** The same number on both sides of a move between two accounts. */
        val pair: Int? = null,
    ) {
        fun toEntity(accountId: Long, categoryId: Long?, loanAccountId: Long?) = TransactionEntity(
            accountId = accountId,
            amount = amount,
            currencyCode = currencyCode,
            direction = direction,
            merchant = merchant,
            source = TransactionSource.MANUAL,
            timestamp = timestampMillis,
            createdAt = createdAt,
            category = category,
            spendingCategory = spendingCategory,
            categoryId = categoryId,
            person = person,
            isDemo = true,
            kind = kind,
            loanAccountId = loanAccountId,
        )
    }

    fun generate(
        currency: String = "USD",
        random: Random = Random,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Batch {
        val accounts = listOf(
            SeedAccount(
                KEY_CHECKING,
                AccountEntity(
                    name = "Everyday Checking",
                    type = AccountType.CHECKING,
                    currencyCode = currency,
                    openingBalance = BigDecimal("1350.00"),
                    createdAt = now,
                    bankName = "Demo Bank",
                    accountNumber = "1002",
                    isDemo = true,
                ),
            ),
            SeedAccount(
                KEY_SAVINGS,
                AccountEntity(
                    name = "Rainy Day Savings",
                    type = AccountType.SAVINGS,
                    currencyCode = currency,
                    openingBalance = BigDecimal("6400.00"),
                    createdAt = now,
                    bankName = "Demo Bank",
                    accountNumber = "3007",
                    isDemo = true,
                ),
            ),
            SeedAccount(
                KEY_CARD,
                AccountEntity(
                    name = "Platinum Rewards Card",
                    type = AccountType.CREDIT_CARD,
                    currencyCode = currency,
                    openingBalance = BigDecimal.ZERO,
                    createdAt = now,
                    bankName = "Demo Bank",
                    accountNumber = "4821",
                    creditLimit = BigDecimal("6000.00"),
                    statementCycleDay = now.dayIn(zone).minusDays(CARD_STATEMENT_DAYS_AGO).dayOfMonth,
                    dueDayOfMonth = now.dayIn(zone).plusDays(CARD_DUE_IN_DAYS).dayOfMonth,
                    isDemo = true,
                ),
            ),
            SeedAccount(
                KEY_LOAN,
                AccountEntity(
                    name = "Auto Loan",
                    type = AccountType.LOAN,
                    currencyCode = currency,
                    openingBalance = BigDecimal.ZERO,
                    createdAt = now,
                    bankName = "Demo Finance",
                    outstandingBalance = BigDecimal("18450.00"),
                    nextInstallmentAmount = LOAN_INSTALMENT,
                    dueDayOfMonth = LOAN_DUE_DAY,
                    profitRatePa = 5.49,
                    maturityDateMillis = now + 900L * DAY_MS,
                    loanNotes = "48-month term, no early-settlement fee",
                    isDemo = true,
                ),
            ),
            SeedAccount(
                KEY_CRYPTO,
                AccountEntity(
                    name = "Crypto Spot",
                    type = AccountType.CRYPTO_SPOT,
                    currencyCode = currency,
                    openingBalance = BigDecimal("850.00"),
                    createdAt = now,
                    isDemo = true,
                ),
            ),
        )

        val today = now.dayIn(zone)

        /** Some time of that day, between 8 in the morning and 9 at night. */
        fun at(daysAgo: Int): Long =
            today.minusDays(daysAgo.toLong()).atTime(8, 0).plusMinutes(random.nextLong(13 * 60)).atZone(zone).toInstant().toEpochMilli()

        /** The same day every month, the latest first; a day still to come this month starts a month back. */
        fun monthly(day: LocalDate): List<Long> {
            val latest = day.atTime(9, 12).let { if (it.atZone(zone).toInstant().toEpochMilli() > now) it.minusMonths(1) else it }
            return (0L until MONTHS).map { latest.minusMonths(it).atZone(zone).toInstant().toEpochMilli() }
        }

        fun row(
            accountKey: Int,
            direction: TransactionDirection,
            merchant: String,
            spendingCategory: SpendingCategory,
            amount: BigDecimal,
            timestampMillis: Long,
            category: TransactionCategory = TransactionCategory.NORMAL,
            kind: TransactionKind = TransactionKind.defaultFor(direction),
        ) = PendingTransaction(
            accountKey = accountKey,
            amount = amount,
            currencyCode = currency,
            direction = direction,
            merchant = merchant,
            spendingCategory = spendingCategory,
            category = category,
            timestampMillis = timestampMillis,
            createdAt = now,
            kind = kind,
        )

        /** What went out on the same day every month, the latest amount first. */
        fun monthlyPayments(accountKey: Int, merchant: String, category: SpendingCategory, daysAgo: Long, vararg amounts: String) =
            monthly(today.minusDays(daysAgo)).mapIndexed { i, paidAt ->
                row(accountKey, TransactionDirection.DEBIT, merchant, category, BigDecimal(amounts[i % amounts.size]), paidAt)
            }

        val txns = mutableListOf<PendingTransaction>()
        monthly(today.withDayOfMonth(1)).forEach { paidAt ->
            txns += row(KEY_CHECKING, TransactionDirection.CREDIT, "Acme Corp Payroll", SpendingCategory.INCOME, BigDecimal("4200.00"), paidAt)
        }
        SPENDS.forEach { spend ->
            spend.daysAgo.forEach { daysAgo ->
                txns += row(spend.accountKey, TransactionDirection.DEBIT, spend.merchant, spend.category, amount(random, spend.min, spend.max), at(daysAgo))
            }
        }
        txns += monthlyPayments(KEY_CARD, "Netflix", SpendingCategory.ENTERTAINMENT, daysAgo = 9, "15.99")
        txns += monthlyPayments(KEY_CARD, "Spotify", SpendingCategory.ENTERTAINMENT, daysAgo = 17, "11.99")

        // Never two amounts close enough to read as one price: these are bills, not subscriptions.
        val power = monthlyPayments(KEY_CHECKING, "City Power & Light", SpendingCategory.UTILITIES, daysAgo = 12, "118.40", "142.75", "97.20", "163.10")
        val internet = monthlyPayments(KEY_CHECKING, "Fiber Internet", SpendingCategory.UTILITIES, daysAgo = 20, "79.00", "94.50", "65.25", "112.10")
        txns += power
        txns += internet
        monthly(today.withDayOfMonth(LOAN_DUE_DAY)).forEach { paidAt ->
            txns += row(KEY_CHECKING, TransactionDirection.DEBIT, "Demo Finance", SpendingCategory.LOANS, LOAN_INSTALMENT, paidAt)
                .copy(loanKey = KEY_LOAN)
        }
        listOf(32, 63).forEach { daysAgo ->
            txns += row(
                KEY_CARD, TransactionDirection.CREDIT, "Rewards Cashback", SpendingCategory.INCOME, amount(random, 6.0, 34.0), at(daysAgo),
                category = TransactionCategory.CASHBACK_EARNED, kind = TransactionKind.CASHBACK,
            )
        }

        /** Money moved between two of the accounts: both sides, as a real transfer has them. */
        fun move(from: Int, to: Int, merchant: String, amount: BigDecimal, movedAt: Long, kind: TransactionKind) {
            val pair = txns.size
            txns += row(from, TransactionDirection.DEBIT, merchant, SpendingCategory.TRANSFERS, amount, movedAt, kind = kind).copy(pair = pair)
            txns += row(to, TransactionDirection.CREDIT, merchant, SpendingCategory.TRANSFERS, amount, movedAt, kind = kind).copy(pair = pair)
        }
        monthly(today.withDayOfMonth(3)).forEach { movedAt ->
            move(KEY_CHECKING, KEY_SAVINGS, "To Rainy Day Savings", BigDecimal("1200.00"), movedAt, TransactionKind.TRANSFER)
        }
        move(KEY_CHECKING, KEY_CRYPTO, "To Crypto Spot", BigDecimal("200.00"), at(15), TransactionKind.TRANSFER)

        // Each card statement but the latest was paid in full, so the card is due in a few days and never late.
        val statement = today.minusDays(CARD_STATEMENT_DAYS_AGO)
        for (monthsAgo in MONTHS - 1 downTo 1) {
            val from = statement.minusMonths(monthsAgo.toLong())
            val closed = from.atStartOfDay(zone).toInstant().toEpochMilli()
            val owed = txns.filter { it.accountKey == KEY_CARD && it.timestampMillis < closed }
                .fold(BigDecimal.ZERO) { sum, t -> if (t.direction == TransactionDirection.DEBIT) sum + t.amount else sum - t.amount }
            if (owed.signum() > 0) {
                val paidAt = from.plusDays(CARD_PAID_AFTER_DAYS).atTime(10, 30).atZone(zone).toInstant().toEpochMilli()
                move(KEY_CHECKING, KEY_CARD, "Card payment", owed, paidAt, TransactionKind.CARD_PAYMENT)
            }
        }

        // Share the spending among the demo people; leave income and moved money
        // unassigned so the people list looks like a real mix.
        var personIdx = 0
        val withPeople = txns.sortedByDescending { it.timestampMillis }.map { t ->
            if (t.direction == TransactionDirection.DEBIT && !t.kind.isInternalMove) {
                t.copy(person = DEMO_PEOPLE[personIdx++ % DEMO_PEOPLE.size])
            } else {
                t
            }
        }

        return Batch(
            accounts = accounts,
            rules = demoRules(now),
            bills = listOf(power, internet).map { bill(it.maxBy { payment -> payment.timestampMillis }, currency, now, zone) },
            goals = demoGoals(now, zone),
            group = demoGroup(now),
            payLater = demoPayLater(currency, now, zone),
            pending = withPeople,
        )
    }

    /** A monthly bill last paid with [payment], due again a month later. */
    private fun bill(payment: PendingTransaction, currency: String, now: Long, zone: ZoneId): BillEntity {
        val paid = payment.timestampMillis.dayIn(zone)
        return BillEntity(
            name = payment.merchant,
            amount = payment.amount,
            currencyCode = currency,
            recurrence = BillRecurrence.MONTHLY,
            nextDueDateMillis = paid.plusMonths(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            createdAt = now,
            dueDayAnchor = paid.dayOfMonth,
            lastPaidMillis = payment.timestampMillis,
            isDemo = true,
        )
    }

    private fun demoGoals(now: Long, zone: ZoneId): List<SavingsGoalEntity> {
        val today = now.dayIn(zone)
        return listOf(
            SavingsGoalEntity(
                title = "Summer holiday",
                targetAmount = BigDecimal("3000.00"),
                currentAmount = BigDecimal("1150.00"),
                targetDateMillis = today.plusMonths(7).atStartOfDay(zone).toInstant().toEpochMilli(),
                icon = "🏖️",
                createdAt = now,
                isDemo = true,
            ),
            SavingsGoalEntity(
                title = "New laptop",
                targetAmount = BigDecimal("1800.00"),
                currentAmount = BigDecimal("1260.00"),
                icon = "💻",
                createdAt = now - DAY_MS,
                isDemo = true,
            ),
        )
    }

    /** Four monthly payments: two made, the third due in a few days. */
    private fun demoPayLater(currency: String, now: Long, zone: ZoneId): SeedPayLater {
        val first = now.dayIn(zone).plusDays(PAY_LATER_DUE_IN_DAYS).minusMonths(2)
        return SeedPayLater(
            merchant = "Best Buy",
            instalment = BigDecimal("60.00"),
            currencyCode = currency,
            dueDates = (0L until 4).map { PayLaterSchedule.millisOf(first.plusMonths(it), zone) },
            paid = 2,
            createdAt = now,
        )
    }

    private fun demoGroup(now: Long) = SeedGroup(
        entity = SplitGroupEntity(name = "Weekend trip", icon = "🚗", createdAt = now, isDemo = true),
        friends = DEMO_PEOPLE.drop(1).map { FriendEntity(name = it, createdAt = now, isDemo = true) },
        expenses = listOf(
            SeedExpense("Cabin", BigDecimal("360.00"), paidBy = null, createdAt = now - 6 * DAY_MS),
            SeedExpense("Dinner", BigDecimal("96.00"), paidBy = 0, createdAt = now - 5 * DAY_MS),
        ),
    )

    /** A few illustrative parsing rules shown on the Rules screen during a demo. */
    private fun demoRules(now: Long): List<ParsingRuleEntity> = listOf(
        ParsingRuleEntity(
            name = "Demo Bank card spend",
            pattern = "You spent (?<currency>[A-Z]{3}) (?<amount>[\\d,]+(?:\\.\\d+)?) " +
                "at (?<merchant>[^.]+?)\\.",
            senderPattern = "demobank",
            direction = TransactionDirection.DEBIT,
            priority = 110,
            sampleText = "You spent USD 42.90 at BLUE BOTTLE COFFEE. Card ending 4821.",
            createdAt = now,
            isDemo = true,
        ),
        ParsingRuleEntity(
            name = "Demo Bank salary credit",
            pattern = "Salary of (?<currency>[A-Z]{3}) (?<amount>[\\d,]+(?:\\.\\d+)?) credited",
            senderPattern = "demobank",
            direction = TransactionDirection.CREDIT,
            priority = 110,
            sampleText = "Salary of USD 4200.00 credited to your Everyday Checking account.",
            createdAt = now,
            isDemo = true,
        ),
        ParsingRuleEntity(
            name = "Demo Finance loan installment",
            pattern = "Installment of (?<currency>[A-Z]{3}) (?<amount>[\\d,]+(?:\\.\\d+)?) received",
            senderPattern = "demofinance",
            direction = TransactionDirection.DEBIT,
            priority = 100,
            sampleText = "Installment of USD 512.30 received for your Auto Loan.",
            createdAt = now,
            isDemo = true,
        ),
    )

    /** Everyday spending at one shop: an amount between [min] and [max], on each of [daysAgo]. */
    private class Spend(
        val merchant: String,
        val category: SpendingCategory,
        val min: Double,
        val max: Double,
        vararg val daysAgo: Int,
        val accountKey: Int = KEY_CARD,
    )

    /**
     * About four months of it, on uneven days, and never two visits to a shop a month or three apart (unless the app
     * knows the kind of shop): at a similar price those would read as a subscription.
     */
    private val SPENDS = listOf(
        Spend("Whole Foods Market", SpendingCategory.GROCERIES, 35.0, 140.0, 1, 23, 39, 60, 80, 103),
        Spend("Trader Joe's", SpendingCategory.GROCERIES, 22.0, 95.0, 11, 33, 48, 72, 91, 113),
        Spend("Safeway", SpendingCategory.GROCERIES, 18.0, 88.0, 7, 30, 50, 69, 87, 110),
        Spend("Blue Bottle Coffee", SpendingCategory.DINING, 5.0, 24.0, 1, 4, 10, 17, 22, 33, 45, 49, 61, 72, 84, 97, 110),
        Spend("Shake Shack", SpendingCategory.DINING, 14.0, 58.0, 11, 28, 47, 68, 91),
        Spend("Uber", SpendingCategory.TRANSPORT, 8.0, 42.0, 3, 8, 21, 36, 54, 70, 91),
        Spend("Shell", SpendingCategory.FUEL, 30.0, 78.0, 6, 29, 45, 65, 86, 108),
        Spend("Amazon", SpendingCategory.SHOPPING, 12.0, 220.0, 16, 38, 57, 96),
        Spend("IKEA", SpendingCategory.SHOPPING, 45.0, 310.0, 43),
        Spend("Skyline Airlines", SpendingCategory.TRAVEL, 180.0, 640.0, 62),
        Spend("CVS Pharmacy", SpendingCategory.HEALTH, 8.0, 65.0, 28, 79, accountKey = KEY_CHECKING),
    )

    private fun amount(random: Random, min: Double, max: Double): BigDecimal =
        BigDecimal(min + random.nextDouble() * (max - min)).setScale(2, RoundingMode.HALF_UP)

    private fun Long.dayIn(zone: ZoneId): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()

    /** How many months of history the sample payments go back. */
    private const val MONTHS = 4
    private const val LOAN_DUE_DAY = 5
    private val LOAN_INSTALMENT = BigDecimal("512.30")
    private const val CARD_STATEMENT_DAYS_AGO = 14L
    private const val CARD_DUE_IN_DAYS = 6L
    private const val CARD_PAID_AFTER_DAYS = 17L
    private const val PAY_LATER_DUE_IN_DAYS = 9L
    private const val DAY_MS = 86_400_000L
}

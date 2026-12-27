package com.xemmy.mmbank.data.repository

import com.xemmy.mmbank.data.local.dao.AccountChangeDao
import com.xemmy.mmbank.data.local.dao.AccountDao
import com.xemmy.mmbank.data.local.dao.BillDao
import com.xemmy.mmbank.data.local.dao.ExchangeRateDao
import com.xemmy.mmbank.data.local.dao.ExchangeRateHistoryDao
import com.xemmy.mmbank.data.local.dao.FriendDao
import com.xemmy.mmbank.data.local.dao.GroupExpenseDao
import com.xemmy.mmbank.data.local.dao.IgnoredKeywordDao
import com.xemmy.mmbank.data.local.dao.IgnoredMessagePatternDao
import com.xemmy.mmbank.data.local.dao.ParsingRuleDao
import com.xemmy.mmbank.data.local.dao.PayLaterDao
import com.xemmy.mmbank.data.local.dao.SavingsGoalDao
import com.xemmy.mmbank.data.local.dao.SenderLabelDao
import com.xemmy.mmbank.data.local.dao.SplitGroupDao
import com.xemmy.mmbank.data.local.dao.SubscriptionDao
import com.xemmy.mmbank.data.local.dao.TransactionDao
import androidx.room.withTransaction
import com.xemmy.mmbank.domain.account.BalanceNeutralFiling
import com.xemmy.mmbank.domain.repository.PayLaterRepository.PayResult
import com.xemmy.mmbank.data.local.AppDatabase
import com.xemmy.mmbank.data.local.entity.AccountEntity
import com.xemmy.mmbank.data.local.entity.ExchangeRateEntity
import com.xemmy.mmbank.data.local.entity.IgnoredKeywordEntity
import com.xemmy.mmbank.data.local.entity.IgnoredMessagePatternEntity
import com.xemmy.mmbank.data.local.entity.ParsingRuleEntity
import com.xemmy.mmbank.data.local.entity.SenderLabelEntity
import com.xemmy.mmbank.data.local.entity.SplitGroupMemberEntity
import com.xemmy.mmbank.data.local.entity.toDomain
import com.xemmy.mmbank.data.local.entity.toEntity
import com.xemmy.mmbank.data.remote.forex.ForexApi
import com.xemmy.mmbank.domain.account.AccountChangeDiff
import com.xemmy.mmbank.domain.account.RateTable
import com.xemmy.mmbank.domain.intelligence.BillAdvancer
import com.xemmy.mmbank.domain.intelligence.SubscriptionLists
import com.xemmy.mmbank.domain.intelligence.SubscriptionRescan
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountChange
import com.xemmy.mmbank.domain.model.Bill
import com.xemmy.mmbank.domain.model.ExchangeRate
import com.xemmy.mmbank.domain.model.ExpenseSplit
import com.xemmy.mmbank.domain.model.Friend
import com.xemmy.mmbank.domain.model.GroupExpense
import com.xemmy.mmbank.domain.model.IgnoredKeyword
import com.xemmy.mmbank.domain.model.IgnoredMessagePattern
import com.xemmy.mmbank.domain.model.ParsingRule
import com.xemmy.mmbank.domain.model.SavingsGoal
import com.xemmy.mmbank.domain.model.SplitGroup
import com.xemmy.mmbank.domain.model.Subscription
import com.xemmy.mmbank.domain.model.SubscriptionLink
import com.xemmy.mmbank.domain.intelligence.SubscriptionRadarEngine
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.parser.MessageSimilarity
import com.xemmy.mmbank.domain.repository.AccountRepository
import com.xemmy.mmbank.domain.repository.BillRepository
import com.xemmy.mmbank.domain.repository.FriendRepository
import com.xemmy.mmbank.domain.repository.IgnoredKeywordRepository
import com.xemmy.mmbank.domain.repository.IgnoredMessageRepository
import com.xemmy.mmbank.domain.repository.NoExchangeRatesException
import com.xemmy.mmbank.domain.repository.ParsingRuleRepository
import com.xemmy.mmbank.domain.repository.RatesRepository
import com.xemmy.mmbank.domain.repository.SavingsGoalRepository
import com.xemmy.mmbank.domain.repository.SenderLabelRepository
import com.xemmy.mmbank.domain.repository.SplitGroupRepository
import com.xemmy.mmbank.domain.repository.RescanCounts
import com.xemmy.mmbank.domain.repository.SubscriptionRepository
import java.math.BigDecimal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import retrofit2.HttpException

class AccountRepositoryImpl(
    private val dao: AccountDao,
    private val parsingRuleDao: ParsingRuleDao,
    /** Whether "Demo mode" is on; see TransactionRepositoryImpl. */
    private val demoMode: StateFlow<Boolean>,
    /**
     * Where the account change log is written (see [AccountChange]). Null
     * disables logging, which keeps the hand-written test fakes working as before.
     */
    private val changes: AccountChangeDao? = null,
    /** When given, each change and its log entry commit in one Room transaction. */
    private val database: AppDatabase? = null,
    /** Tables that point at an account without a foreign key; cleared when it is deleted. */
    private val payLaterDao: PayLaterDao? = null,
    private val transactionDao: TransactionDao? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) : AccountRepository {

    private suspend fun <T> atomically(block: suspend () -> T): T =
        if (database != null) database.withTransaction { block() } else block()

    private suspend fun log(vararg entries: AccountChange) {
        if (changes != null && entries.isNotEmpty()) changes.insertAll(entries.map { it.toEntity() })
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeActive(): Flow<List<Account>> =
        demoMode.flatMapLatest { demo -> dao.observeActive(demo) }
            .map { list -> list.map(AccountEntity::toDomain) }

    override fun observeActiveReal(): Flow<List<Account>> =
        dao.observeActive(false).map { list -> list.map(AccountEntity::toDomain) }

    override suspend fun setOrder(orderedIds: List<Long>) = atomically {
        orderedIds.forEachIndexed { index, id -> dao.setSortOrder(id, index) }
    }

    override suspend fun save(account: Account): Long = atomically {
        if (account.id == 0L) {
            // A new account goes to the end of the list unless the caller chose a position.
            val order = if (account.sortOrder == 0) dao.maxSortOrder() + 1 else account.sortOrder
            // An account added while Demo mode is on belongs to the sample data and goes with it.
            val added = account.copy(sortOrder = order, isDemo = account.isDemo || demoMode.value)
            val id = dao.insert(added.toEntity())
            // Logged as it was stored, or the line about a sample account stays among the real ones.
            log(AccountChangeDiff.created(added.copy(id = id), clock()))
            id
        } else {
            val old = dao.getById(account.id)?.toDomain()
            dao.update(account.toEntity())
            if (old != null) log(*AccountChangeDiff.diff(old, account, clock()).toTypedArray())
            account.id
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeArchived(): Flow<List<Account>> =
        demoMode.flatMapLatest { demo -> dao.observeArchived(demo) }
            .map { list -> list.map(AccountEntity::toDomain) }

    override suspend fun archive(account: Account) = atomically {
        dao.update(account.copy(archived = true).toEntity())
        log(AccountChangeDiff.archived(account, clock()))
    }

    override suspend fun unarchive(account: Account) = atomically {
        dao.update(account.copy(archived = false).toEntity())
        log(AccountChangeDiff.restored(account, clock()))
    }

    override suspend fun delete(account: Account) = atomically {
        // Logged first, as a snapshot: the account row (and the link on its transactions) is about to go.
        log(AccountChangeDiff.deleted(account, clock()))
        parsingRuleDao.clearAssignAccountId(account.id)
        // A plan still naming the deleted card made every later installment match fail on the foreign key.
        payLaterDao?.clearAccount(account.id)
        transactionDao?.clearLoanAccount(account.id)
        dao.delete(account.toEntity())
    }

    override fun observeChanges(accountId: Long): Flow<List<AccountChange>> =
        changes?.observeForAccount(accountId)?.map { rows -> rows.map { it.toDomain() } } ?: flowOf(emptyList())
}

class ParsingRuleRepositoryImpl(
    private val dao: ParsingRuleDao,
    /** Whether "Demo mode" is on; see TransactionRepositoryImpl. */
    private val demoMode: StateFlow<Boolean>,
) : ParsingRuleRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeAll(): Flow<List<ParsingRule>> =
        demoMode.flatMapLatest { demo -> dao.observeAll(demo) }
            .map { list -> list.map(ParsingRuleEntity::toDomain) }

    override fun observeAllReal(): Flow<List<ParsingRule>> =
        dao.observeAll(false).map { list -> list.map(ParsingRuleEntity::toDomain) }

    override suspend fun getEnabled(): List<ParsingRule> =
        dao.getEnabled().map(ParsingRuleEntity::toDomain)

    override suspend fun getById(id: Long): ParsingRule? = dao.getById(id)?.toDomain()

    override suspend fun save(rule: ParsingRule): Long = dao.upsert(rule.toEntity())

    override suspend fun saveFromScreen(rule: ParsingRule): Long =
        save(if (rule.id == 0L) rule.copy(isDemo = rule.isDemo || demoMode.value) else rule)

    override suspend fun delete(id: Long) = dao.deleteById(id)
}

class SenderLabelRepositoryImpl(private val dao: SenderLabelDao) : SenderLabelRepository {

    override fun observeLabels(): Flow<Map<String, String>> =
        dao.observeAll().map { list -> list.associate { it.sender to it.label } }

    override suspend fun setLabel(sender: String, label: String) =
        dao.upsert(SenderLabelEntity(sender = sender, label = label))

    override suspend fun clearLabel(sender: String) = dao.delete(sender)
}

class IgnoredMessageRepositoryImpl(
    private val dao: IgnoredMessagePatternDao,
) : IgnoredMessageRepository {

    override fun observeAll(): Flow<List<IgnoredMessagePattern>> =
        dao.observeAll().map { list -> list.map(IgnoredMessagePatternEntity::toDomain) }

    override suspend fun add(sample: String, now: Long): Boolean {
        val trimmed = sample.trim()
        val fingerprint = MessageSimilarity.fingerprint(trimmed)
        // No fingerprint means nothing to match on later, so there is nothing
        // worth storing -- see IgnoredMessageRepository.add.
        if (fingerprint.isEmpty()) return false
        dao.upsert(
            IgnoredMessagePatternEntity(fingerprint = fingerprint, sample = trimmed, createdAt = now),
        )
        return true
    }

    override suspend fun delete(id: Long) = dao.deleteById(id)
}

class IgnoredKeywordRepositoryImpl(
    private val dao: IgnoredKeywordDao,
) : IgnoredKeywordRepository {

    override fun observeAll(): Flow<List<IgnoredKeyword>> =
        dao.observeAll().map { list -> list.map(IgnoredKeywordEntity::toDomain) }

    override suspend fun add(keyword: String, now: Long): Boolean {
        val normalized = keyword.trim().lowercase()
        if (normalized.length < IgnoredKeywordRepository.MIN_LENGTH) return false
        dao.upsert(IgnoredKeywordEntity(keyword = normalized, createdAt = now))
        return true
    }

    override suspend fun delete(id: Long) = dao.deleteById(id)
}

class RatesRepositoryImpl(
    private val api: ForexApi,
    private val dao: ExchangeRateDao,
    private val historyDao: ExchangeRateHistoryDao,
    private val defaultCurrency: Flow<String>,
    private val today: () -> java.time.LocalDate = { java.time.LocalDate.now() },
    private val now: () -> Long = System::currentTimeMillis,
) : RatesRepository {

    override fun observeRates(): Flow<List<ExchangeRate>> =
        combine(dao.observeAll(), defaultCurrency) { list, _ -> list.map(ExchangeRateEntity::toDomain) }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeHistory(): Flow<List<com.xemmy.mmbank.domain.model.ExchangeRateOnDay>> =
        defaultCurrency.flatMapLatest { base -> historyDao.observeForBase(base.trim().uppercase()) }
            .map { list -> list.map { it.toDomain() } }

    override fun observeCurrenciesInUse(): Flow<List<String>> =
        dao.observeCurrenciesInUse().map { list ->
            list.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
        }.distinctUntilChanged()

    override suspend fun fetchedAt(baseCurrency: String): Long? =
        dao.getForBase(baseCurrency.trim().uppercase()).maxOfOrNull { it.fetchedAt }

    override suspend fun rebase(from: String, to: String) {
        val old = from.trim().uppercase()
        val new = to.trim().uppercase()
        if (old == new) return
        val rows = dao.getForBase(old)
        val fetchedAt = rows.maxOfOrNull { it.fetchedAt } ?: return
        // Rates already fetched for the new currency, and not older, are the provider's own: keep them.
        if ((fetchedAt(new) ?: Long.MIN_VALUE) < fetchedAt) {
            dao.upsertAll(
                RateTable.rebase(old, new, rows.associate { it.quoteCode to it.rate })
                    .map { (quote, rate) -> ExchangeRateEntity(new, quote, rate, fetchedAt) },
            )
        }
        val recorded = historyDao.getForBase(new).mapTo(mutableSetOf()) { it.toDomain().day }
        historyDao.upsertAll(
            RateTable.rebase(historyDao.getForBase(old).map { it.toDomain() }, old, new)
                .filter { it.day !in recorded }
                .map { it.toEntity() },
        )
    }

    override suspend fun refresh(baseCurrency: String): Result<Int> = runCatching {
        val base = baseCurrency.trim().uppercase()
        val response = try {
            api.latest(base)
        } catch (e: HttpException) {
            throw if (e.code() == HTTP_NOT_FOUND) NoExchangeRatesException(base) else e
        }
        if (response.result != "success") {
            if (response.errorType == "unsupported-code") throw NoExchangeRatesException(base)
            error("Rate provider error: ${response.errorType ?: "unknown"}")
        }
        val fetchedAt = now()
        val rates = response.rates.filterValues { it > 0.0 }
            .map { (quote, rate) -> quote.uppercase() to BigDecimal.valueOf(rate) }.toMap()
        val entities = RateTable.complete(response.baseCode.uppercase(), rates)
            .filterKeys { !it.equals(response.baseCode, ignoreCase = true) }
            .map { (quote, rate) ->
                ExchangeRateEntity(
                    baseCode = response.baseCode.uppercase(),
                    quoteCode = quote,
                    rate = rate,
                    fetchedAt = fetchedAt,
                )
            }
        dao.upsertAll(entities)
        // Keep today's rates for the currencies in use, so a later look at this
        // day uses this day's rate (see RateHistory). A failure here must not
        // fail the refresh itself: the latest rates are already stored.
        runCatching {
            historyDao.upsertAll(
                com.xemmy.mmbank.domain.account.RateHistory.snapshot(
                    base = response.baseCode,
                    ratesFromBase = entities.associate { it.quoteCode to it.rate },
                    heldCodes = historyDao.heldCurrencyCodes(),
                    day = today(),
                ).map { it.toEntity() },
            )
        }
        entities.size
    }.onFailure { if (it is CancellationException) throw it }

    private companion object {
        const val HTTP_NOT_FOUND = 404
    }
}

class SubscriptionRepositoryImpl(
    private val dao: SubscriptionDao,
    /** Whether "Demo mode" is on; see TransactionRepositoryImpl. */
    private val demoMode: StateFlow<Boolean>,
    /** The shops the user said are never a subscription; the sample data has its own. */
    private val neverKeys: (demo: Boolean) -> Set<String> = { emptySet() },
    /** Account id -> its own foreign-currency price tolerance (a fraction); accounts without one are absent. */
    private val fxTolerances: suspend () -> Map<Long, Double> = { emptyMap() },
) : SubscriptionRepository {

    /**
     * Every write to the subscription tables goes through this lock. A rescan reads the table,
     * plans, then writes; two rescans at once (one per captured SMS of a pasted batch, or the
     * screen's scan during a capture) each inserted the same new detection, and a rescan that
     * read the table before the user tapped Track wrote the row back as detected.
     */
    private val writeLock = kotlinx.coroutines.sync.Mutex()

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeActive(): Flow<List<Subscription>> =
        demoMode.flatMapLatest { demo -> dao.observeActive(demo) }.map { list -> list.map { it.toDomain() } }

    override fun observeActiveReal(): Flow<List<Subscription>> =
        dao.observeActive(false).map { list -> list.map { it.toDomain() } }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeLists(): Flow<SubscriptionLists> =
        demoMode.flatMapLatest { demo -> dao.observeAll(demo) }
            .map { list -> SubscriptionLists.of(list.map { it.toDomain() }) }

    override suspend fun chargesOf(row: Subscription, ledger: List<Transaction>): List<Transaction> {
        val links = links()
        val fxTolerance = fxTolerance()
        return withContext(Dispatchers.Default) { SubscriptionRescan.chargesBehind(row, links, ledger, fxTolerance = fxTolerance) }
    }

    private suspend fun fxTolerance(): (Transaction) -> Double {
        val byAccount = fxTolerances()
        return { tx -> tx.accountId?.let(byAccount::get) ?: SubscriptionRadarEngine.LOOSE_VARIANCE_THRESHOLD }
    }

    /** Identical twins share one row: linking their charges would count two lines as one long series. */
    private suspend fun linkBehind(id: Long, lines: Int, charges: List<Transaction>) {
        if (lines <= 1) charges.forEach { dao.upsertLink(SubscriptionLink(it.id, id).toEntity()) }
    }

    override suspend fun track(id: Long, charges: List<Transaction>): Unit = writeLock.withLock {
        val row = dao.getAll().firstOrNull { it.id == id } ?: return@withLock
        linkBehind(id, row.lines, charges)
        dao.upsert(row.copy(isManual = true, confidence = 1.0, dismissed = false))
        Unit
    }

    override suspend fun dismiss(id: Long): Unit = writeLock.withLock { dao.dismiss(id) }

    override fun observe(id: Long): Flow<Subscription?> =
        dao.observeById(id).combine(demoMode) { row, demo -> row?.takeIf { it.isDemo == demo }?.toDomain() }

    override suspend fun end(id: Long, atMillis: Long, charges: List<Transaction>): Unit = writeLock.withLock {
        dao.getAll().firstOrNull { it.id == id }?.let { linkBehind(id, it.lines, charges) }
        dao.end(id, atMillis)
    }

    override suspend fun restore(id: Long): Unit = writeLock.withLock { dao.restore(id) }

    override suspend fun saveManual(subscription: Subscription): Long = writeLock.withLock {
        val row = subscription.copy(
            isDemo = if (subscription.id == 0L) demoMode.value else dao.isDemo(subscription.id) ?: subscription.isDemo,
            isManual = true,
            dismissed = false,
            merchantKey = SubscriptionRescan.keyOf(subscription.merchant),
        )
        dao.upsert(row.toEntity())
    }

    override suspend fun delete(id: Long): Unit = writeLock.withLock {
        dao.delete(id)
        dao.deleteLinksFor(id)
    }

    override fun observeLinks(): Flow<List<SubscriptionLink>> =
        dao.observeLinks().map { list -> list.map { it.toDomain() } }

    override suspend fun links(): List<SubscriptionLink> = dao.getAllLinks().map { it.toDomain() }

    override suspend fun link(transactionId: Long, subscriptionId: Long): Unit = writeLock.withLock {
        dao.upsertLink(SubscriptionLink(transactionId, subscriptionId).toEntity())
        // Linking a charge to a detected row makes it the user's: a rescan must not delete or re-detect it.
        val row = dao.getAll().firstOrNull { it.id == subscriptionId }
        if (row != null && !row.isManual) dao.upsert(row.copy(isManual = true))
        Unit
    }

    override suspend fun unlink(transactionId: Long): Unit = writeLock.withLock { dao.deleteLink(transactionId) }

    override suspend fun rescan(transactions: List<Transaction>, demo: Boolean): RescanCounts = writeLock.withLock {
        val (stored, others) = dao.getAll().map { it.toDomain() }.partition { it.isDemo == demo }
        val otherIds = others.mapTo(HashSet()) { it.id }
        val links = links().filter { it.subscriptionId !in otherIds }
        val fxTolerance = fxTolerance()
        // Goes over the whole ledger: never on the caller's thread, which is often the one that draws.
        val plan = withContext(Dispatchers.Default) {
            SubscriptionRescan.plan(
                stored = stored,
                links = links,
                ledger = transactions.filter { it.isDemo == demo },
                nowMillis = System.currentTimeMillis(),
                never = neverKeys(demo),
                fxTolerance = fxTolerance,
            )
        }
        plan.newLinks.forEach { dao.upsertLink(it.toEntity()) }
        plan.upserts.forEach { dao.upsert(it.copy(isDemo = demo).toEntity()) }
        if (plan.deleteIds.isNotEmpty()) {
            dao.deleteAll(plan.deleteIds)
            plan.deleteIds.forEach { dao.deleteLinksFor(it) }
        }
        RescanCounts(plan.created, plan.updated, plan.removed)
    }

    override suspend fun linkedTransactions(subscriptionId: Long): List<Transaction> =
        dao.linkedTransactions(subscriptionId).map { it.toDomain() }

    override suspend fun restoreRow(snapshot: com.xemmy.mmbank.domain.intelligence.SubscriptionSnapshot): Unit = writeLock.withLock {
        // Links added since (Track and "It ended" add them) are taken back too.
        dao.deleteLinksFor(snapshot.row.id)
        dao.upsert(snapshot.row.toEntity())
        snapshot.links.forEach { dao.upsertLink(it.toEntity()) }
    }
}

class MerchantAliasRepositoryImpl(
    private val database: com.xemmy.mmbank.data.local.AppDatabase,
    private val transactionDao: com.xemmy.mmbank.data.local.dao.TransactionDao,
    private val dao: com.xemmy.mmbank.data.local.dao.MerchantAliasDao,
    /** Whether "Demo mode" is on; see TransactionRepositoryImpl. */
    private val demoMode: StateFlow<Boolean>,
    /** Re-evaluates the subscriptions of the renamed side (wired to the subscription rescan by AppContainer). */
    private val afterRename: suspend (demo: Boolean) -> Unit = {},
) : com.xemmy.mmbank.domain.repository.MerchantAliasRepository {

    override fun observeAll(): Flow<List<com.xemmy.mmbank.domain.model.MerchantAlias>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun countMerchant(name: String): Int = transactionDao.countByMerchant(name, demoMode.value)

    override suspend fun renameMerchant(from: String, to: String, alsoFuture: Boolean): Int {
        val target = to.trim()
        if (target.isEmpty()) return 0
        val demo = demoMode.value
        val count = database.withTransaction {
            val renamed = transactionDao.renameMerchant(from, target, demo)
            // What follows this merchant's payments has to follow its new name.
            database.subscriptionDao().renameMerchant(from, target, SubscriptionRescan.keyOf(target), demo)
            database.billDao().renamePayee(from, target, demo)
            val key = com.xemmy.mmbank.domain.intelligence.MerchantAliases.keyOf(from)
            // Future messages are the user's own: a sample shop's new name must not rename them.
            if (alsoFuture && !demo && key.isNotEmpty() && key != com.xemmy.mmbank.domain.intelligence.MerchantAliases.keyOf(target)) {
                dao.upsert(com.xemmy.mmbank.data.local.entity.MerchantAliasEntity(key, target))
            }
            renamed
        }
        afterRename(demo)
        return count
    }

    override suspend fun delete(fromKey: String) = dao.delete(fromKey)
}

class BillRepositoryImpl(
    private val dao: BillDao,
    /** Whether "Demo mode" is on; see TransactionRepositoryImpl. */
    private val demoMode: StateFlow<Boolean>,
) : BillRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeAll(): Flow<List<Bill>> =
        demoMode.flatMapLatest { demo -> dao.observeAll(demo) }.map { list -> list.map { it.toDomain() } }

    override fun observeAllReal(): Flow<List<Bill>> =
        dao.observeAll(false).map { list -> list.map { it.toDomain() } }

    override suspend fun save(bill: Bill): Long =
        if (bill.id == 0L) {
            dao.insert(bill.copy(isDemo = demoMode.value).toEntity())
        } else {
            dao.update(bill.copy(isDemo = dao.isDemo(bill.id) ?: bill.isDemo).toEntity())
            bill.id
        }

    /**
     * [BillAdvancer] decides the outcome: a recurring bill's row is updated
     * with the advanced due date, a one-off bill's row is deleted instead
     * (see [BillRepository.markPaid]).
     */
    override suspend fun markPaid(billId: Long, paidAtMillis: Long, amount: BigDecimal?) {
        val current = dao.getById(billId)?.toDomain() ?: return
        val paid = BillAdvancer.markPaid(current, paidAtMillis)
        if (paid != null) {
            dao.update(paid.copy(amount = amount ?: paid.amount).toEntity())
        } else {
            dao.delete(billId)
        }
    }

    override suspend fun delete(billId: Long) = dao.delete(billId)
}

class SavingsGoalRepositoryImpl(
    private val dao: SavingsGoalDao,
    /** Whether "Demo mode" is on; see TransactionRepositoryImpl. */
    private val demoMode: StateFlow<Boolean>,
) : SavingsGoalRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeActive(): Flow<List<SavingsGoal>> =
        demoMode.flatMapLatest { demo -> dao.observeActive(demo) }.map { list -> list.map { it.toDomain() } }

    override fun observeActiveReal(): Flow<List<SavingsGoal>> =
        dao.observeActive(false).map { list -> list.map { it.toDomain() } }

    override suspend fun save(goal: SavingsGoal): Long =
        if (goal.id == 0L) {
            dao.insert(goal.copy(isDemo = demoMode.value).toEntity())
        } else {
            dao.update(goal.copy(isDemo = dao.isDemo(goal.id) ?: goal.isDemo).toEntity())
            goal.id
        }

    override suspend fun allocate(goalId: Long, amount: BigDecimal) {
        val current = dao.getById(goalId) ?: return
        dao.setCurrentAmount(goalId, current.currentAmount + amount)
    }

    override suspend fun archive(goalId: Long) = dao.archive(goalId)

    override suspend fun delete(goalId: Long) = dao.delete(goalId)
}

class FriendRepositoryImpl(
    private val dao: FriendDao,
    /** Whether "Demo mode" is on; see TransactionRepositoryImpl. */
    private val demoMode: StateFlow<Boolean>,
) : FriendRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeActive(): Flow<List<Friend>> =
        demoMode.flatMapLatest { demo -> dao.observeActive(demo) }.map { list -> list.map { it.toDomain() } }

    override suspend fun save(friend: Friend): Long =
        if (friend.id == 0L) {
            dao.insert(friend.copy(isDemo = demoMode.value).toEntity())
        } else {
            dao.update(friend.copy(isDemo = dao.isDemo(friend.id) ?: friend.isDemo).toEntity())
            friend.id
        }

    override suspend fun archive(friendId: Long) = dao.archive(friendId)
}

class SplitGroupRepositoryImpl(
    private val groupDao: SplitGroupDao,
    private val expenseDao: GroupExpenseDao,
    /** Whether "Demo mode" is on; see TransactionRepositoryImpl. */
    private val demoMode: StateFlow<Boolean>,
) : SplitGroupRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeActive(): Flow<List<SplitGroup>> =
        combine(demoMode.flatMapLatest { groupDao.observeActive(it) }, groupDao.observeAllMemberships()) { groups, memberships ->
            val membersByGroup = memberships.groupBy { it.groupId }
            groups.map { group -> group.toDomain(membersByGroup[group.id].orEmpty().map { it.friendId }) }
        }

    /** Member list is replaced wholesale on every save -- simpler than diffing adds/removes for a handful of friends. */
    override suspend fun save(group: SplitGroup): Long {
        val id = if (group.id == 0L) {
            groupDao.insert(group.copy(isDemo = demoMode.value).toEntity())
        } else {
            groupDao.update(group.copy(isDemo = groupDao.isDemo(group.id) ?: group.isDemo).toEntity())
            group.id
        }
        groupDao.clearMembers(id)
        if (group.memberFriendIds.isNotEmpty()) {
            groupDao.insertMembers(group.memberFriendIds.map { SplitGroupMemberEntity(id, it) })
        }
        return id
    }

    override suspend fun archive(groupId: Long) = groupDao.archive(groupId)

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeAllExpenses(): Flow<List<GroupExpense>> =
        demoMode.flatMapLatest { expenseDao.observeAll(it) }.map { list -> list.map { it.toDomain() } }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeAllSplits(): Flow<List<ExpenseSplit>> =
        demoMode.flatMapLatest { expenseDao.observeAllSplits(it) }.map { list -> list.map { it.toDomain() } }

    override suspend fun saveExpense(expense: GroupExpense, splits: List<ExpenseSplit>): Long {
        val expenseId = if (expense.id == 0L) {
            expenseDao.insert(expense.toEntity())
        } else {
            expenseDao.update(expense.toEntity())
            expenseDao.deleteSplitsForExpense(expense.id)
            expense.id
        }
        expenseDao.insertSplits(splits.map { it.copy(expenseId = expenseId).toEntity() })
        return expenseId
    }

    override suspend fun deleteExpense(expenseId: Long) = expenseDao.delete(expenseId)
}

class PayLaterRepositoryImpl(
    private val database: com.xemmy.mmbank.data.local.AppDatabase,
    private val dao: com.xemmy.mmbank.data.local.dao.PayLaterDao,
    private val transactionDao: com.xemmy.mmbank.data.local.dao.TransactionDao,
    private val accountDao: com.xemmy.mmbank.data.local.dao.AccountDao,
    private val transactions: com.xemmy.mmbank.domain.repository.TransactionRepository,
    /** Whether "Demo mode" is on; see TransactionRepositoryImpl. */
    private val demoMode: StateFlow<Boolean>,
    /** Person a recorded payment takes when its split has none to follow (Settings > Default person). */
    private val defaultPersonProvider: () -> String? = { null },
    /** Told when filing an old payment left a corrected balance where it was; see [AccountChangeRecorder]. */
    onBalanceKept: (List<BalanceNeutralFiling.Kept>, Map<Long, String>) -> Unit = { _, _ -> },
) : com.xemmy.mmbank.domain.repository.PayLaterRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observePlans(): Flow<List<com.xemmy.mmbank.domain.model.PayLaterPlan>> =
        demoMode.flatMapLatest { demo -> dao.observePlans(demo) }.map { list -> list.map { it.toDomain() } }

    override fun observePlansReal(): Flow<List<com.xemmy.mmbank.domain.model.PayLaterPlan>> =
        dao.observePlans(false).map { list -> list.map { it.toDomain() } }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeInstallments(): Flow<List<com.xemmy.mmbank.domain.model.PayLaterInstallment>> =
        demoMode.flatMapLatest { demo -> dao.observeInstallments(demo) }.map { list -> list.map { it.toDomain() } }

    override fun observeInstallmentsReal(): Flow<List<com.xemmy.mmbank.domain.model.PayLaterInstallment>> =
        dao.observeInstallments(false).map { list -> list.map { it.toDomain() } }

    override suspend fun getPlan(planId: Long) = dao.getPlan(planId)?.toDomain()

    override suspend fun getInstallments(planId: Long) = dao.getInstallments(planId).map { it.toDomain() }

    override suspend fun createPlan(
        plan: com.xemmy.mmbank.domain.model.PayLaterPlan,
        installments: List<com.xemmy.mmbank.domain.model.PayLaterInstallment>,
    ): Long = database.withTransaction {
        // A Tabby purchase capture set aside counts through its payments, however its split is made.
        val source = plan.sourceTransactionId?.let { transactionDao.getById(it) }
        val setAside = source != null && source.excludeFromStats &&
            com.xemmy.mmbank.domain.paylater.PayLaterCapture.of(source.rawMessage, source.sender) ==
            com.xemmy.mmbank.domain.paylater.PayLaterCapture.Message.PURCHASE
        val saved = if (setAside) plan.copy(sourceIsInstallment = true) else plan
        val planId = dao.insertPlanWithInstallments(saved.copy(id = 0).toEntity(), installments.map { it.copy(id = 0).toEntity() })
        stampPayments(planId)
        planId
    }

    override suspend fun updatePlan(plan: com.xemmy.mmbank.domain.model.PayLaterPlan) = dao.updatePlan(plan.toEntity())

    override suspend fun deletePlan(planId: Long) = database.withTransaction {
        val plan = dao.getPlan(planId)?.toDomain()
        // A payment whose row the user deleted counts for nothing.
        val payments = dao.getInstallments(planId).map { it.toDomain() }.map { row ->
            if (row.paymentTransactionId?.let { transactionDao.getById(it) } == null) row.copy(paymentTransactionId = null) else row
        }
        if (plan != null && com.xemmy.mmbank.domain.paylater.PayLaterPayment.purchaseCountsAgain(plan, payments)) {
            val purchase = plan.sourceTransactionId?.let { transactionDao.getById(it) }
            if (purchase?.excludeFromStats == true) transactionDao.bulkSetExcludeFromStats(listOf(purchase.id), false)
        }
        dao.deletePlan(planId)
    }

    override suspend fun reschedule(dueDates: Map<Long, Long>) = database.withTransaction {
        dueDates.forEach { (id, due) ->
            val row = dao.getInstallment(id)
            if (row != null && row.paidAtMillis == null) dao.updateInstallment(row.copy(dueDateMillis = due))
        }
    }

    override suspend fun pay(
        installmentId: Long,
        fromAccountId: Long,
        paidAtMillis: Long,
    ): PayResult {
        val installment = dao.getInstallment(installmentId)?.toDomain() ?: return PayResult.NOT_FOUND
        if (installment.isPaid) return PayResult.ALREADY_PAID
        val plan = dao.getPlan(installment.planId)?.toDomain() ?: return PayResult.NOT_FOUND
        // A real plan is never paid from a demo account, nor a demo plan from a real one.
        suspend fun endpoint(id: Long?) = id?.let { accountDao.getById(it) }?.takeIf { it.isDemo == plan.isDemo }?.let {
            com.xemmy.mmbank.domain.ledger.TransferLegs.Endpoint(it.id, it.name, it.type, it.currencyCode)
        }
        val from = endpoint(fromAccountId) ?: return PayResult.NO_ACCOUNT
        val to = endpoint(plan.payToAccountId)?.takeIf { it.accountId != from.accountId }
        val source = plan.sourceTransactionId?.let { transactionDao.getById(it) }?.toDomain()
        val legs = com.xemmy.mmbank.domain.paylater.PayLaterPayment.build(
            plan, installment, from, to, paidAtMillis,
            attribution = com.xemmy.mmbank.domain.paylater.PayLaterAttribution.of(plan, source),
            defaultPerson = defaultPersonProvider(),
        )
        database.withTransaction {
            val payingId = transactionDao.insert(legs.paying.copy(isDemo = plan.isDemo).toEntity())
            if (legs.counterpart != null) {
                val otherId = transactionDao.insert(legs.counterpart.copy(isDemo = plan.isDemo).toEntity())
                val kind = legs.paying.kind
                val category = com.xemmy.mmbank.domain.model.SpendingCategory.TRANSFERS
                transactionDao.linkAsTransfer(payingId, otherId, kind, category)
                transactionDao.linkAsTransfer(otherId, payingId, kind, category)
            }
            dao.updateInstallment(
                com.xemmy.mmbank.domain.paylater.PayLaterPayment.markPaid(installment, payingId, paidAtMillis).toEntity(),
            )
        }
        return PayResult.PAID
    }

    private val changeLog = AccountChangeRecorder(database, onBalanceKept = onBalanceKept)

    /**
     * Files the rows in [ids] that are in no account on [accountId], logged like any other move: a row
     * older than the account's last balance update leaves its balance alone. Does nothing when the
     * account is gone (a plan can outlive its card). Run inside the caller's transaction.
     */
    private suspend fun fileOnAccount(
        ids: List<Long>,
        accountId: Long,
        source: com.xemmy.mmbank.domain.model.AccountChangeSource = com.xemmy.mmbank.domain.model.AccountChangeSource.USER,
    ) {
        if (accountDao.getById(accountId) == null) return
        val moving = transactionDao.getByIds(ids).map { it.toDomain() }.filter { it.accountId == null }
        if (moving.isEmpty()) return
        transactionDao.assignAccountIfNull(moving.map { it.id }, accountId)
        changeLog.recordEdits(moving.map { it to it.copy(accountId = accountId, historyOnly = false) }, source)
    }

    private suspend fun endpointOf(accountId: Long?): com.xemmy.mmbank.domain.ledger.TransferLegs.Endpoint? =
        accountId?.let { accountDao.getById(it) }?.let {
            com.xemmy.mmbank.domain.ledger.TransferLegs.Endpoint(it.id, it.name, it.type, it.currencyCode)
        }

    /**
     * The captured SMS takes the plan's payment shape ([PayLaterPayment.matchedShape]): for a plan
     * whose full price was counted at purchase, the installment SMS is hidden from spending, or
     * becomes a transfer to the provider's account when one is tracked. It used to stay an ordinary
     * spend, so a full-price purchase of 400 in four installments counted 700.
     */
    override suspend fun matchInstallment(installmentId: Long, transactionId: Long, paidAtMillis: Long) {
        val installment = dao.getInstallment(installmentId)?.toDomain() ?: return
        if (installment.isPaid) return
        val plan = dao.getPlan(installment.planId)?.toDomain()
        val matched = transactionDao.getById(transactionId)
        val shape = if (plan != null && matched != null) {
            com.xemmy.mmbank.domain.paylater.PayLaterPayment.matchedShape(plan, matched.accountId)
        } else {
            com.xemmy.mmbank.domain.paylater.PayLaterPayment.Shape.SPEND
        }
        val from = if (shape == com.xemmy.mmbank.domain.paylater.PayLaterPayment.Shape.TRANSFER_PAIR) endpointOf(matched?.accountId) else null
        val to = if (from != null) endpointOf(plan?.payToAccountId)?.takeIf { it.accountId != from.accountId } else null
        database.withTransaction {
            when (shape) {
                com.xemmy.mmbank.domain.paylater.PayLaterPayment.Shape.SPEND -> Unit
                com.xemmy.mmbank.domain.paylater.PayLaterPayment.Shape.EXCLUDED_DEBIT ->
                    transactionDao.bulkSetExcludeFromStats(listOf(transactionId), true)
                com.xemmy.mmbank.domain.paylater.PayLaterPayment.Shape.TRANSFER_PAIR -> {
                    val counterpart = if (plan != null && from != null && to != null) {
                        com.xemmy.mmbank.domain.paylater.PayLaterPayment.build(plan, installment, from, to, paidAtMillis)
                    } else {
                        null
                    }
                    val leg = counterpart?.counterpart
                    if (counterpart != null && leg != null) {
                        val otherId = transactionDao.insert(leg.copy(isDemo = plan?.isDemo ?: false).toEntity())
                        val kind = counterpart.paying.kind
                        val category = com.xemmy.mmbank.domain.model.SpendingCategory.TRANSFERS
                        transactionDao.linkAsTransfer(transactionId, otherId, kind, category)
                        transactionDao.linkAsTransfer(otherId, transactionId, kind, category)
                    } else {
                        transactionDao.bulkSetExcludeFromStats(listOf(transactionId), true)
                    }
                }
            }
            // A bank charge the parser could not name ("ADIB") reads as the provider it paid.
            plan?.provider?.takeIf { it.isNotBlank() }?.let { transactionDao.setMerchantIfBlank(transactionId, it) }
            // A charge with no card takes the one the plan is paid from. Tabby's receipt alone means the
            // money came from the Tabby balance, which is no account: the bank's message, when there
            // is one, files the payment on its card.
            val payFrom = plan?.payFromAccountId
            if (matched != null && matched.accountId == null) {
                if (com.xemmy.mmbank.domain.paylater.PayLaterProviders.isReceipt(matched.rawMessage, matched.sender)) {
                    transactionDao.setHistoryOnly(listOf(transactionId), true)
                } else if (payFrom != null) {
                    fileOnAccount(listOf(transactionId), payFrom, com.xemmy.mmbank.domain.model.AccountChangeSource.CAPTURE_SUGGESTION)
                }
            }
            // What was really paid, a provider's fee included.
            val paid = matched?.takeIf { it.currencyCode.equals(plan?.currencyCode, ignoreCase = true) }?.amount ?: installment.amount
            dao.updateInstallment(
                com.xemmy.mmbank.domain.paylater.PayLaterPayment.markPaid(installment, transactionId, paidAtMillis)
                    .copy(amount = paid).toEntity(),
            )
            // Named "Tabby", the SMS was filed under whatever "Tabby" was taught: it takes the purchase's.
            stampPayments(installment.planId)
        }
    }

    override suspend fun markInstallmentPaid(installmentId: Long, paidAtMillis: Long) {
        val installment = dao.getInstallment(installmentId)?.toDomain() ?: return
        if (installment.isPaid) return
        dao.updateInstallment(
            com.xemmy.mmbank.domain.paylater.PayLaterPayment.markPaid(installment, null, paidAtMillis).toEntity(),
        )
    }

    override suspend fun replaceRecordedPayment(installmentId: Long, transactionId: Long, paidAtMillis: Long) {
        database.withTransaction {
            undoPayment(installmentId)
            matchInstallment(installmentId, transactionId, paidAtMillis)
        }
    }

    override suspend fun undoPayment(installmentId: Long) {
        val installment = dao.getInstallment(installmentId)?.toDomain() ?: return
        if (!installment.isPaid) return
        val payingId = installment.paymentTransactionId
        val paying = payingId?.let { transactionDao.getById(it) }
        val label = com.xemmy.mmbank.domain.paylater.PayLaterPayment.LABEL
        // Only transactions this feature recorded are removed; a matched SMS or the split's own charge stays.
        if (paying != null && paying.matchedRuleName == label) {
            transactions.deleteMany(listOfNotNull(paying.id, paying.linkedTransactionId))
        } else if (paying != null) {
            // An auto-matched SMS: undo what matching did to it, and keep the SMS itself.
            val partner = paying.linkedTransactionId?.let { transactionDao.getById(it) }
            if (partner != null && partner.matchedRuleName == label) transactions.deleteMany(listOf(partner.id))
            val plan = dao.getPlan(installment.planId)?.toDomain()
            if (plan != null && paying.excludeFromStats &&
                com.xemmy.mmbank.domain.paylater.PayLaterPayment.matchedShape(plan, paying.accountId) !=
                com.xemmy.mmbank.domain.paylater.PayLaterPayment.Shape.SPEND
            ) {
                transactionDao.bulkSetExcludeFromStats(listOf(paying.id), false)
            }
        }
        dao.updateInstallment(com.xemmy.mmbank.domain.paylater.PayLaterPayment.markUnpaid(installment).toEntity())
    }

    override suspend fun createFromSplitReview(result: com.xemmy.mmbank.domain.paylater.TabbySplitPlan.Result): Long =
        database.withTransaction {
            // An old Tabby receipt stored as +income is the only record of that payment: it becomes
            // the payment's debit (what capture records for it since 0.142).
            result.convertReceiptIds.forEach { id ->
                val row = transactionDao.getById(id) ?: return@forEach
                if (row.linkedTransactionId != null) return@forEach
                transactionDao.update(
                    row.copy(
                        direction = com.xemmy.mmbank.domain.model.TransactionDirection.DEBIT,
                        kind = com.xemmy.mmbank.domain.model.TransactionKind.SPEND,
                        kindUserSet = false,
                        refundOfId = null,
                    ),
                )
            }
            // The split that counted this purchase twice goes; its installments go with it.
            result.replacePlanId?.let { dao.deletePlan(it) }
            val planId = dao.insertPlanWithInstallments(
                result.plan.copy(id = 0).toEntity(),
                result.installments.map { it.copy(id = 0).toEntity() },
            )
            if (result.countAgainIds.isNotEmpty()) transactionDao.bulkSetExcludeFromStats(result.countAgainIds, false)
            if (result.excludeIds.isNotEmpty()) transactionDao.bulkSetExcludeFromStats(result.excludeIds, true)
            result.shopNames.forEach { (id, name) -> transactionDao.nameAfterShop(id, name) }
            result.nameIfBlank.forEach { (id, name) -> transactionDao.setMerchantIfBlank(id, name) }
            // Nothing from a reviewed split may be left looking like "money in no account": payments
            // with no card of their own take the card that paid, and the purchase (which must stay
            // off every card) is set aside on purpose.
            result.assignAccountIds.entries
                .groupBy({ it.value }, { it.key })
                .forEach { (accountId, ids) -> fileOnAccount(ids, accountId) }
            if (result.historyOnlyIds.isNotEmpty()) transactionDao.setHistoryOnly(result.historyOnlyIds, true)
            if (result.deleteIds.isNotEmpty()) transactions.deleteMany(result.deleteIds)
            // Every payment found for the split is filed like the purchase, not like "Tabby".
            stampPayments(planId)
            planId
        }

    override suspend fun refileSplitOf(transactionId: Long, categoryChanged: Boolean, personChanged: Boolean): Boolean =
        database.withTransaction {
            val plans = dao.getAllPlans().map { it.toDomain() }
            val installments = dao.getAllInstallments().map { it.toDomain() }
            val plan = com.xemmy.mmbank.domain.paylater.PayLaterAttribution.planOf(transactionId, plans, installments)
                ?: return@withTransaction false
            if (!categoryChanged && !personChanged) return@withTransaction true
            val edited = transactionDao.getById(transactionId)?.toDomain() ?: return@withTransaction true
            val sourceId = plan.sourceTransactionId?.takeIf { transactionDao.getById(it) != null }
            val refile = com.xemmy.mmbank.domain.paylater.PayLaterAttribution.refileFromEdit(
                edited, plan, sourceId, categoryChanged, personChanged,
            )
            if (sourceId != null) {
                refile.sourceCategory?.let { transactionDao.setCategory(sourceId, it.value) }
                refile.sourcePerson?.let { transactionDao.setPerson(sourceId, it.value) }
            }
            if (refile.planCategoryId != plan.categoryId) dao.updatePlan(plan.copy(categoryId = refile.planCategoryId).toEntity())
            stampPayments(plan.id, overrideCategory = categoryChanged, overridePerson = personChanged)
            true
        }

    override suspend fun refileAll(): Int = database.withTransaction {
        var changed = 0
        dao.getAllPlans().forEach { changed += stampPayments(it.id) }
        changed
    }

    /**
     * Files [planId]'s payment rows under its purchase's category and person
     * ([com.xemmy.mmbank.domain.paylater.PayLaterAttribution]); run inside the caller's transaction.
     * Rows the user filed by hand are kept unless the user just re-filed the split ([overrideCategory],
     * [overridePerson]). Returns how many row fields changed.
     */
    private suspend fun stampPayments(planId: Long, overrideCategory: Boolean = false, overridePerson: Boolean = false): Int {
        val attribution = com.xemmy.mmbank.domain.paylater.PayLaterAttribution
        val plan = dao.getPlan(planId)?.toDomain() ?: return 0
        val ids = attribution.paymentIds(plan, dao.getInstallments(planId).map { it.toDomain() })
        if (ids.isEmpty()) return 0
        val source = plan.sourceTransactionId?.let { transactionDao.getById(it) }?.toDomain()
        val values = attribution.of(plan, source)
        val rows = transactionDao.getByIds(ids).map { it.toDomain() }
        val categoryIds = attribution.idsToStampCategory(rows, values, overrideCategory)
        val personIds = attribution.idsToStampPerson(rows, values, overridePerson)
        var changed = 0
        if (categoryIds.isNotEmpty()) changed += transactionDao.stampPlanCategory(categoryIds, values.categoryId, overrideCategory)
        if (personIds.isNotEmpty()) changed += transactionDao.stampPlanPerson(personIds, values.person, overridePerson)
        return changed
    }
}

package com.xemmy.mmbank.domain.repository

import com.xemmy.mmbank.domain.model.IgnoredKeyword
import com.xemmy.mmbank.domain.model.MerchantAccountMapping
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AssetBalance
import com.xemmy.mmbank.domain.model.Bill
import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.ExchangeRate
import com.xemmy.mmbank.domain.model.ExpenseSplit
import com.xemmy.mmbank.domain.model.Friend
import com.xemmy.mmbank.domain.model.GroupExpense
import com.xemmy.mmbank.domain.model.IgnoredMessagePattern
import com.xemmy.mmbank.domain.model.IngestResult
import com.xemmy.mmbank.domain.model.MerchantCategoryMapping
import com.xemmy.mmbank.domain.model.ParsedTransaction
import com.xemmy.mmbank.domain.model.ParsingRule
import com.xemmy.mmbank.domain.model.SavingsGoal
import com.xemmy.mmbank.domain.model.SpendingCategory
import com.xemmy.mmbank.domain.model.SplitGroup
import com.xemmy.mmbank.domain.model.Subscription
import com.xemmy.mmbank.domain.model.SubscriptionLink
import com.xemmy.mmbank.domain.model.Transaction
import java.math.BigDecimal
import com.xemmy.mmbank.domain.model.WalletBalance
import com.xemmy.mmbank.domain.account.AccountBalanceCalculator
import com.xemmy.mmbank.domain.intelligence.SubscriptionLists
import com.xemmy.mmbank.domain.people.RowPerson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

interface TransactionRepository {
    fun observeTransactions(): Flow<List<Transaction>>
    fun observeRecent(limit: Int): Flow<List<Transaction>>
    /**
     * Every entry balances are derived from, in the active partition. Exact
     * (BigDecimal) and includes rows belonging to no account, so the Accounts
     * and Home screens can surface money that is in no balance. Fold it with
     * [com.xemmy.mmbank.domain.account.AccountBalanceCalculator].
     */
    fun observeLedgerEntries(): Flow<List<AccountBalanceCalculator.LedgerEntry>>
    /** Dedup + insert; the heart of the automated capture pipeline. */
    /**
     * Records a parsed capture. [dedupWindow] runs the ±2-minute
     * same-amount/currency/direction check that catches one purchase arriving
     * on two channels seconds apart; the paste importer turns it off for
     * messages whose clock time it doesn't actually know, where a same-day
     * coincidence would otherwise silently swallow a real transaction (it
     * guards re-imports with [findIdByRawMessage] instead).
     */
    suspend fun recordParsed(
        parsed: ParsedTransaction,
        message: CapturedMessage,
        dedupWindow: Boolean = true,
    ): IngestResult

    /**
     * Merges [removeId], a duplicate capture of the same payment, into [keepId]: everything that
     * pointed at the removed row (labels, subscription link, Pay Later links, refund link) moves
     * to the kept one, a value the user set on the copy fills what the kept row lacks, then the
     * copy is deleted. False when either row is gone. Defaults to a no-op so test fakes needn't implement it.
     */
    suspend fun mergeCaptureDuplicate(keepId: Long, removeId: Long): Boolean = false

    /** Id of the transaction already captured from this exact message text, if any. */
    suspend fun findIdByRawMessage(rawMessage: String): Long?

    /**
     * One merchant's real purchase history, oldest first (trimmed,
     * case-insensitive match) -- the baseline
     * [com.xemmy.mmbank.domain.intelligence.SpendAnomalyDetector] judges a
     * charge against. Defaults to empty so test fakes needn't implement it.
     */
    suspend fun spendHistoryForMerchant(merchant: String): List<Transaction> = emptyList()
    /** Inserts a user-entered transaction (no dedup — a manual entry is intentional). */
    suspend fun recordManual(transaction: Transaction): Long
    /**
     * Inserts a "Balance adjustment" row and logs it with the user's [reason]
     * (a [com.xemmy.mmbank.domain.account.BalanceChangeReason] name) and [note].
     * Defaults to a plain [recordManual] so test fakes needn't implement it.
     */
    suspend fun recordAdjustment(transaction: Transaction, reason: String?, note: String?): Long =
        recordManual(transaction)
    /** Updates an existing transaction's editable fields (manual edit flow). */
    suspend fun update(transaction: Transaction)
    suspend fun assignAccount(transactionId: Long, accountId: Long?)
    /**
     * Assigns [accountId] to the already-captured transactions matched by
     * [ruleName] that are still unassigned. Returns how many rows changed.
     */
    suspend fun assignAccountForRule(ruleName: String, accountId: Long): Int
    /** Assigns/clears the person a transaction belongs to. */
    suspend fun setPerson(transactionId: Long, person: String?)
    /** Sets the spending category (groceries, dining, …) on a transaction. */
    suspend fun setSpendingCategory(transactionId: Long, category: SpendingCategory)
    /** Renames a person on every transaction carrying it; null [to] clears them. */
    suspend fun renamePerson(from: String, to: String?)
    suspend fun delete(transactionId: Long)
    /** Stores the bill line a provider SMS named on [transactionId] (only when none is stored yet). */
    suspend fun setBillRef(transactionId: Long, ref: String) {}
    /** Takes [ref] back off [transactionId], when choosing it as a bill's payment is undone. */
    suspend fun clearBillRef(transactionId: Long, ref: String) {}
    /** Links a loan payment to its LOAN account (null unlinks). */
    suspend fun setLoanAccount(transactionId: Long, loanAccountId: Long?) {}
    /** Multi-select edit: sets spending category on every id in [ids] at once. Returns affected count. */
    suspend fun bulkSetCategory(ids: List<Long>, category: SpendingCategory): Int
    /** Multi-select edit: sets the analytics-exclusion flag on every id in [ids] at once. Returns affected count. */
    suspend fun bulkSetExcludeFromStats(ids: List<Long>, excluded: Boolean): Int
    /** Multi-select delete. Returns the number of rows removed. */
    suspend fun deleteMany(ids: List<Long>): Int
    /** Multi-select edit: assigns (or clears, when null) the account on every id in [ids] at once. Returns affected count. */
    suspend fun bulkAssignAccount(ids: List<Long>, accountId: Long?): Int

    /**
     * Like [bulkAssignAccount], but every row counts toward [accountId]'s balance
     * even when it is dated before the account existed. Only for a brand-new
     * account whose opening balance was worked out to expect exactly these rows
     * (`OpeningBalanceSolver`); everywhere else, old rows must not move a balance
     * that was already corrected (see `BalanceNeutralFiling`).
     */
    suspend fun bulkAssignAccountCounted(ids: List<Long>, accountId: Long): Int = bulkAssignAccount(ids, accountId)

    /**
     * Marks (or unmarks) the rows in [ids] that are in no account as "history
     * only" -- before the user started tracking -- so they stop being reported
     * as unassigned. Moves no balance. Returns the number of rows changed.
     */
    suspend fun setHistoryOnly(ids: List<Long>, historyOnly: Boolean): Int = 0
    /** Multi-select edit: assigns (or clears, when null) the person on every id in [ids] at once. Returns affected count. */
    suspend fun bulkSetPerson(ids: List<Long>, person: String?): Int
    /**
     * A one-shot snapshot of every real (non-demo) transaction, for the
     * background retention job to plan against -- unlike [observeTransactions],
     * this never switches to the demo partition, so demo rows can never be
     * evaluated (or deleted) by a job that runs independent of Demo mode.
     */
    suspend fun getAllReal(): List<Transaction>

    /** One reading of every row the screens show now: the sample data in Demo mode, else the user's own. */
    suspend fun getAllShown(): List<Transaction> = observeTransactions().first()

    /** One row of the current view as it changes; null once it is gone. Reads that row, not the whole ledger. */
    fun observeTransaction(id: Long): Flow<Transaction?> =
        observeTransactions().map { rows -> rows.firstOrNull { it.id == id } }.distinctUntilChanged()

    /**
     * Emits now and after every change to the ledger, without reading it: for work that only needs to
     * know that something changed (redrawing the widgets).
     */
    fun observeChanges(): Flow<Unit> = observeTransactions().map { }

    /** Who each row of the current view is for, newest first. */
    fun observePeople(): Flow<List<RowPerson>> =
        observeTransactions().map { rows -> rows.map { RowPerson(it.id, it.person, it.kind) } }

    /** The rows on screen still missing a dynamic category (plain Uncategorized or a pending AI suggestion). */
    fun observeUncategorized(): Flow<List<Transaction>>
    /** How many rows [observeUncategorized] lists. */
    fun observeUncategorizedCount(): Flow<Int> = observeUncategorized().map { it.size }.distinctUntilChanged()
    /** Assigns (or clears, with null) a dynamic [Category] on a transaction; clears any pending suggestion. */
    suspend fun setCategory(transactionId: Long, categoryId: Long?)
    /** Multi-select edit: assigns (or clears, when null) a dynamic category on every id in [ids] at once. Returns affected count. */
    suspend fun bulkSetCategoryId(ids: List<Long>, categoryId: Long?): Int
    /** Dismisses a pending AI category suggestion without assigning a category. */
    suspend fun dismissCategorySuggestion(transactionId: Long)
    /** Moves every transaction on [oldCategoryId] onto [newCategoryId] (or clears it, when null). Returns affected count. */
    suspend fun reassignCategory(oldCategoryId: Long, newCategoryId: Long?): Int
}

interface AccountRepository {
    /** Active accounts for the current view — demo accounts while Demo mode is on. */
    fun observeActive(): Flow<List<Account>>
    /**
     * Active REAL accounts only, regardless of Demo mode. Config surfaces (rule
     * "assign to account", pickers) use this so a rule can't be pinned to a demo
     * account that vanishes when Demo mode is switched off.
     */
    fun observeActiveReal(): Flow<List<Account>>
    /** Archived accounts in the current view; they stay out of every list and picker. */
    fun observeArchived(): Flow<List<Account>>
    suspend fun save(account: Account): Long
    suspend fun archive(account: Account)
    suspend fun unarchive(account: Account)
    suspend fun delete(account: Account)
    /** Stores the given order (first id = position 0). A no-op by default so test fakes needn't implement it. */
    suspend fun setOrder(orderedIds: List<Long>) {}
    /** The change log of one account, newest first; empty by default so test fakes needn't implement it. */
    fun observeChanges(accountId: Long): Flow<List<com.xemmy.mmbank.domain.model.AccountChange>> = kotlinx.coroutines.flow.flowOf(emptyList())
}

interface ParsingRuleRepository {
    /** All rules for display — demo rules while Demo mode is on. */
    fun observeAll(): Flow<List<ParsingRule>>
    /** Real rules only, regardless of Demo mode — used by the capture parser. */
    fun observeAllReal(): Flow<List<ParsingRule>>
    suspend fun getEnabled(): List<ParsingRule>
    suspend fun getById(id: Long): ParsingRule?
    suspend fun save(rule: ParsingRule): Long
    /** [save] for a rule the user writes: a new one belongs to the sample data while Demo mode is on. */
    suspend fun saveFromScreen(rule: ParsingRule): Long = save(rule)
    suspend fun delete(id: Long)
}

interface SenderLabelRepository {
    /** sender -> user label. */
    fun observeLabels(): Flow<Map<String, String>>
    suspend fun setLabel(sender: String, label: String)
    suspend fun clearLabel(sender: String)
}

/** The keywords capture must skip — see [IgnoredKeyword]. */
interface IgnoredKeywordRepository {
    fun observeAll(): Flow<List<IgnoredKeyword>>
    /**
     * Stores [keyword] (trimmed, lowercased). Returns false, storing nothing,
     * when it is shorter than [MIN_LENGTH] characters: a one- or two-letter
     * keyword would mute most real bank messages. Re-adding is a no-op.
     */
    suspend fun add(keyword: String, now: Long): Boolean
    suspend fun delete(id: Long)

    companion object {
        const val MIN_LENGTH = 3
    }
}

/** The message templates capture must skip — see [IgnoredMessagePattern]. */
interface IgnoredMessageRepository {
    fun observeAll(): Flow<List<IgnoredMessagePattern>>
    /**
     * Stores [sample] as a template to ignore. Re-adding a sample whose
     * fingerprint is already stored replaces that row rather than adding a
     * second one. Returns false (storing nothing) for a sample with no
     * fingerprint at all — punctuation, or digits alone — since that would
     * match nothing and only clutter the list.
     */
    suspend fun add(sample: String, now: Long): Boolean
    suspend fun delete(id: Long)
}

interface PortfolioRepository {
    fun observeBalances(): Flow<List<AssetBalance>>
    /** Per-wallet totals (Spot, Funding, Earn, Trading Bots, …). */
    fun observeWallets(): Flow<List<WalletBalance>>
    /**
     * Pulls spot balances + USD prices from Binance, plus a best-effort
     * per-wallet overview (Earn/Funding/Bots…). Returns the number of spot
     * assets stored.
     */
    suspend fun syncSpotBalances(): Result<Int>
}

interface RatesRepository {
    /** The stored rates; emitted again when the default currency changes, so every total is worked out anew. */
    fun observeRates(): Flow<List<ExchangeRate>>
    /** Daily rate recordings (quote per 1 of the default currency) for the currencies the user holds, oldest first. */
    fun observeHistory(): Flow<List<com.xemmy.mmbank.domain.model.ExchangeRateOnDay>>
    /** Every currency the user has something in, the most used first. */
    fun observeCurrenciesInUse(): Flow<List<String>>
    /** When the rates of [baseCurrency] were fetched, or null when there are none. */
    suspend fun fetchedAt(baseCurrency: String): Long?
    /** Refreshes Forex rates for [baseCurrency]. Returns the number of rates stored. */
    suspend fun refresh(baseCurrency: String): Result<Int>
    /** Works out the rates (and the recorded days) of [to] from those of [from], as old as they are; offline. */
    suspend fun rebase(from: String, to: String)
}

/** The rate provider has no rates for [code]. */
class NoExchangeRatesException(val code: String) : Exception("No exchange rates for $code")

/**
 * Dynamic categories + learned merchant mappings (Phase 1/2 of the smart
 * categorization engine). Independent of the fixed [SpendingCategory] enum,
 * which stays in place for the Dashboard/Insights breakdowns.
 */
interface CategoryRepository {
    fun observeAll(): Flow<List<Category>>
    fun observeMappings(): Flow<List<MerchantCategoryMapping>>
    suspend fun getById(id: Long): Category?
    /** Inserts a new category (id = 0) or updates an existing one; returns its id. */
    suspend fun save(category: Category): Long
    suspend fun delete(id: Long)

    /** Stores the given order: the first id gets sortOrder 0, and so on. Ids not listed keep their place after them. */
    suspend fun setOrder(orderedIds: List<Long>)

    /** Moves a category to the Income or Expense side; never changes what it is used for. */
    suspend fun setFlow(id: Long, flow: com.xemmy.mmbank.domain.model.CategoryFlow)

    /**
     * Merges [fromId] into [intoId] in one transaction: its transactions and learned merchant rules
     * move, its sub-categories are re-parented, the kept category inherits its cap when it has none,
     * and [fromId] is deleted. Returns false when the merge is not allowed.
     */
    suspend fun merge(fromId: Long, intoId: Long): Boolean

    /**
     * Deletes category [id] in one transaction: every transaction filed under it -- real AND demo,
     * since categories are shared by both -- moves to [reassignTo] (or becomes uncategorized when
     * null), the learned merchant rules follow it, and its sub-categories become top-level.
     */
    suspend fun deleteReassigning(id: Long, reassignTo: Long?)

    /**
     * Re-homes the learned merchant rules that pointed at a category being
     * deleted: onto [newCategoryId], or dropped entirely when it is null.
     * Returns the number of rules affected.
     */
    suspend fun repointMappings(oldCategoryId: Long, newCategoryId: Long?): Int
    /** Resolves [merchant] against confirmed mappings only (see [com.xemmy.mmbank.domain.parser.CategoryMatcher]). */
    suspend fun findCategoryForMerchant(merchant: String): Long?
    /** An unconfirmed AI guess staged for [merchant], if any. */
    suspend fun findPendingSuggestion(merchant: String): MerchantCategoryMapping?
    /**
     * Case-insensitive exact-name lookup -- bridges [com.xemmy.mmbank.domain.model.CategoryMigrationMapping]'s
     * enum-to-name targets onto a real category id, at capture time
     * (see [com.xemmy.mmbank.domain.parser.CaptureCategoryResolver]) and in
     * the v21->v22 migration's backfill.
     */
    suspend fun findCategoryIdByName(name: String): Long?
    /**
     * Confirms merchant -> category and backfills every still-uncategorized
     * real transaction from that merchant onto it. Returns rows backfilled.
     */
    suspend fun learnMapping(merchant: String, categoryId: Long, isExactMatch: Boolean = true): Int
    /**
     * Stages an unconfirmed AI category guess for [merchant] and flags every
     * still-uncategorized real transaction from that merchant for review.
     * Returns rows flagged; does nothing when a confirmed rule already answers
     * for [merchant].
     */
    suspend fun suggestPending(merchant: String, name: String, icon: String?, colorHex: String?): Int
}

/**
 * Detected recurring charges (see [com.xemmy.mmbank.domain.intelligence.SubscriptionRadarEngine]),
 * persisted so the Subscriptions Radar screen has something to show without
 * re-scanning the whole ledger on every launch.
 */
interface SubscriptionRepository {
    /** Active (non-dismissed) rows, soonest renewal first. Sample rows while Demo mode is on. */
    fun observeActive(): Flow<List<Subscription>>
    /** The user's own active rows whatever Demo mode says: for reminders, the digest and everything else that runs by itself. */
    fun observeActiveReal(): Flow<List<Subscription>>
    /** Every row in the one list of the Subscriptions page it belongs to. */
    fun observeLists(): Flow<SubscriptionLists>
    /** The charges behind a row, oldest first (see [com.xemmy.mmbank.domain.intelligence.SubscriptionRescan.chargesBehind]). */
    suspend fun chargesOf(row: Subscription, ledger: List<Transaction>): List<Transaction>
    /**
     * Makes a row the user's own, fully confident subscription. [charges] are the ones behind it: they are
     * linked to it, so its count and dates go on following them.
     */
    suspend fun track(id: Long, charges: List<Transaction> = emptyList())
    suspend fun dismiss(id: Long)
    /** One row whatever its state; null once it is gone. */
    fun observe(id: Long): Flow<Subscription?>
    /** The user cancelled it: the row stays with its history ([charges], as in [track]), but counts in no total and plans no payment. */
    suspend fun end(id: Long, atMillis: Long, charges: List<Transaction> = emptyList())
    /** Brings a dismissed or ended row back. */
    suspend fun restore(id: Long)
    /** Inserts a new user-owned row (id 0) or updates the one with that id; returns its id. Never merges by merchant. */
    suspend fun saveManual(subscription: Subscription): Long
    /** Removes a subscription row and any links pointing at it. Detected rows may come back on a rescan. */
    suspend fun delete(id: Long)
    /** Every manual transaction link. */
    fun observeLinks(): Flow<List<SubscriptionLink>>
    suspend fun links(): List<SubscriptionLink>
    /** Treats [transactionId] as a charge of subscription [subscriptionId] (replacing any earlier link) and makes that row user-owned. */
    suspend fun link(transactionId: Long, subscriptionId: Long)
    suspend fun unlink(transactionId: Long)
    /**
     * Re-evaluates the user's own rows ([demo] false) or the sample ones against [transactions], the
     * whole ledger of that side -- see [com.xemmy.mmbank.domain.intelligence.SubscriptionRescan].
     */
    suspend fun rescan(transactions: List<Transaction>, demo: Boolean): RescanCounts
    /** The transactions linked to subscription [subscriptionId], oldest first, with their original merchant text. */
    suspend fun linkedTransactions(subscriptionId: Long): List<Transaction>
    /** Puts a row back exactly as it was, with its original id and links (Undo). */
    suspend fun restoreRow(snapshot: com.xemmy.mmbank.domain.intelligence.SubscriptionSnapshot)
}

/** Renaming a merchant on past charges, and optionally on future messages. */
interface MerchantAliasRepository {
    /** The saved "rename future messages" rules, by new name. */
    fun observeAll(): Flow<List<com.xemmy.mmbank.domain.model.MerchantAlias>>
    /** How many of the transactions on the screens now carry [name] (trimmed, ignoring case). */
    suspend fun countMerchant(name: String): Int
    /**
     * Renames every transaction named [from] to [to], remembers the rule when [alsoFuture],
     * then rescans subscriptions so renamed charges join their series. Returns the count renamed
     * (0 when [to] is blank). In Demo mode only sample rows are renamed and no rule is remembered.
     */
    suspend fun renameMerchant(from: String, to: String, alsoFuture: Boolean): Int
    suspend fun delete(fromKey: String)
}

/** What a rescan changed, for the "Found 2 new · 1 updated · 1 removed" message. */
data class RescanCounts(val created: Int, val updated: Int, val removed: Int) {
    /** A subscription appeared or went away: worth saying even when the user didn't ask for a check. */
    val changedTheList: Boolean get() = created > 0 || removed > 0
}

/**
 * Manually tracked bills -- see [Bill]. Unlike [SubscriptionRepository],
 * every row here exists because the user added it, so there's full CRUD
 * instead of a detection-scan replace.
 */
interface BillRepository {
    /** All bills, soonest due first. Sample bills while Demo mode is on. */
    fun observeAll(): Flow<List<Bill>>
    /** The user's own bills whatever Demo mode says: for capture matching and reminders. */
    fun observeAllReal(): Flow<List<Bill>>
    /** Inserts a new bill (id = 0) or updates an existing one; returns its id. */
    suspend fun save(bill: Bill): Long
    /**
     * Marks a bill paid: a recurring bill's due date advances one cycle
     * (see [com.xemmy.mmbank.domain.intelligence.BillAdvancer]); a one-off
     * bill is deleted instead of persisting a paid one-off forever.
     * [paidAtMillis] is when the money left; [amount] is written on the bill
     * when what was paid is its new usual amount (a phone or power bill).
     */
    suspend fun markPaid(billId: Long, paidAtMillis: Long = System.currentTimeMillis(), amount: BigDecimal? = null)
    suspend fun delete(billId: Long)
}

/**
 * Named savings/debt-payoff targets (see [com.xemmy.mmbank.ui.screens.goals.GoalsScreen]).
 * Independent of [com.xemmy.mmbank.ui.screens.dashboard.GoalState], the
 * Dashboard's single net-worth target — a ledger can hold several of these
 * at once (Emergency Fund, Vacation, Debt Payoff, …).
 */
interface SavingsGoalRepository {
    /** Non-archived goals, newest first. Sample goals while Demo mode is on. */
    fun observeActive(): Flow<List<SavingsGoal>>
    /** The user's own goals whatever Demo mode says. */
    fun observeActiveReal(): Flow<List<SavingsGoal>>
    /** Inserts a new goal (id = 0) or updates an existing one; returns its id. */
    suspend fun save(goal: SavingsGoal): Long
    /** Adds [amount] to the goal's current progress ("Auto-Allocate Surplus"). */
    suspend fun allocate(goalId: Long, amount: BigDecimal)
    suspend fun archive(goalId: Long)
    suspend fun delete(goalId: Long)
}

/** People shared expenses are split with -- see [Friend]. */
interface FriendRepository {
    /** Non-archived friends, alphabetical. */
    fun observeActive(): Flow<List<Friend>>
    /** Inserts a new friend (id = 0) or updates an existing one; returns its id. */
    suspend fun save(friend: Friend): Long
    suspend fun archive(friendId: Long)
}

/**
 * Shared-expense groups, their expenses and per-participant splits -- see
 * [SplitGroup] / [GroupExpense] / [com.xemmy.mmbank.domain.split.GroupBalances].
 */
interface SplitGroupRepository {
    /** Non-archived groups, newest first, each with its member id list already resolved. */
    fun observeActive(): Flow<List<SplitGroup>>
    /** Inserts a new group (id = 0) or updates an existing one, replacing its member list wholesale; returns its id. */
    suspend fun save(group: SplitGroup): Long
    suspend fun archive(groupId: Long)
    /** Every group's expenses at once -- balances are computed across the whole ledger, not fetched per group. */
    fun observeAllExpenses(): Flow<List<GroupExpense>>
    fun observeAllSplits(): Flow<List<ExpenseSplit>>
    /**
     * Inserts a new expense (`expense.id == 0`) or updates an existing one,
     * with its already-computed splits (see [com.xemmy.mmbank.domain.split.SplitAllocator]),
     * replacing the old split rows wholesale on an update; returns the expense id.
     */
    suspend fun saveExpense(expense: GroupExpense, splits: List<ExpenseSplit>): Long
    suspend fun deleteExpense(expenseId: Long)
}

/**
 * Learned merchant -> account rules.
 *
 * Its own interface rather than members on [TransactionRepository] or
 * [CategoryRepository]: the former already has around twenty-five members and
 * three hand-written test fakes that each pay for every new one, and the
 * latter is about categories — a category correction must never disturb
 * account knowledge, or vice versa.
 */
interface MerchantAccountRepository {
    fun observeMappings(): Flow<List<MerchantAccountMapping>>

    /** Resolves [merchant] against learned rules: exact, then normalized key. */
    suspend fun findAccountForMerchant(merchant: String): Long?

    /** Every rule currently pointing at [accountId]. */
    suspend fun findMappingForAccount(accountId: Long): List<MerchantAccountMapping>

    /**
     * Remembers merchant -> account and backfills every real transaction from
     * that merchant still left unassigned. Returns how many rows were filled.
     */
    suspend fun learnMapping(merchant: String, accountId: Long): Int

    /** Drops the rule for [merchant]; already-assigned transactions stay put. */
    suspend fun forget(merchant: String): Int
}

/**
 * What a transaction *is*, as opposed to its fields: kinds, learned kinds and
 * manual transfers (see [com.xemmy.mmbank.domain.model.TransactionKind]).
 *
 * Its own interface, implemented by the same class as [TransactionRepository]
 * (they share the transfer-linking logic), so the three hand-written
 * [TransactionRepository] test fakes don't each pay for these members.
 */
interface LedgerRepository {

    /**
     * Saves both sides of a transfer or card payment the user entered by
     * hand, linked as one pair, in one database transaction. Returns how many
     * legs were written (1 when one side is outside the tracked accounts).
     */
    suspend fun recordTransfer(draft: com.xemmy.mmbank.domain.ledger.TransferLegs.Draft): Int

    /**
     * Re-classifies one transaction (marking it user-set, so automation never
     * overrides it again). Moving a linked leg out of transfer/card payment
     * releases its partner; moving an unlinked one in tries to find its
     * other leg. With [rememberForMerchant], the merchant -> kind rule is
     * stored and applied to that merchant's other automatically-classified
     * rows; returns how many of those were changed.
     */
    suspend fun setKind(
        transactionId: Long,
        kind: com.xemmy.mmbank.domain.model.TransactionKind,
        rememberForMerchant: Boolean,
    ): Int

    /**
     * Files the payments [ids] by the user's answer to "Where did it go?"
     * ([com.xemmy.mmbank.domain.ledger.OwnMove.plan]) in one database transaction. [newAccountId]
     * names an account just made for the move with no balance of its own, so what moved there is
     * what it holds. Returns what changed, for [undoMove].
     */
    suspend fun answerMove(
        ids: List<Long>,
        answer: com.xemmy.mmbank.domain.ledger.OwnMove.Answer,
        newAccountId: Long? = null,
    ): com.xemmy.mmbank.domain.ledger.OwnMove.Done

    /** Stores [transactionId]'s merchant -> [kind] rule and applies it to its other automatically-classified rows. */
    suspend fun rememberKind(transactionId: Long, kind: com.xemmy.mmbank.domain.model.TransactionKind): Int

    /** Puts an [answerMove] back: the added sides go and the payments are as they were. */
    suspend fun undoMove(done: com.xemmy.mmbank.domain.ledger.OwnMove.Done)

    /** Files the Tabby top-ups and card payments captured before 0.206.0 as the user's own moves. */
    suspend fun fileTabbyMoves()

    /** The kind learned for [merchant] (exact, then normalized key), or null. */
    suspend fun findKindForMerchant(merchant: String): com.xemmy.mmbank.domain.model.TransactionKind?

    /** Drops the learned kind for [merchant]; past rows keep their kind. */
    suspend fun forgetMerchantKind(merchant: String): Int

    /** Every learned merchant -> kind rule, newest first. */
    fun observeMerchantKinds(): Flow<List<com.xemmy.mmbank.domain.model.MerchantKindMapping>>
}


/** Labels (tags) on transactions: create, rename, delete, merge and attach. */
interface LabelRepository {
    fun observeAll(): Flow<List<com.xemmy.mmbank.domain.model.Label>>
    fun observeLinks(): Flow<List<com.xemmy.mmbank.domain.label.LabelLink>>

    /** Creates a label (or returns the existing one with that name, ignoring case); null for a blank name. */
    suspend fun create(name: String): com.xemmy.mmbank.domain.model.Label?

    /** Renames; false when the name is blank or another label already has it. */
    suspend fun rename(id: Long, name: String): Boolean
    suspend fun delete(id: Long)

    /** Moves every use of [from] onto [to] and deletes [from]. */
    suspend fun merge(from: Long, to: Long)

    /** Replaces the labels on one transaction. */
    suspend fun setLabels(transactionId: Long, labelIds: Set<Long>)
}

/**
 * Pay Later plans -- see [com.xemmy.mmbank.domain.model.PayLaterPlan]. Paying an installment
 * records a real transaction; undoing it removes that transaction again.
 */
interface PayLaterRepository {

    enum class PayResult { PAID, ALREADY_PAID, NOT_FOUND, NO_ACCOUNT }

    /** The plans on screen: demo ones while Demo mode is on, like the ledger and the accounts. */
    fun observePlans(): Flow<List<com.xemmy.mmbank.domain.model.PayLaterPlan>>
    fun observeInstallments(): Flow<List<com.xemmy.mmbank.domain.model.PayLaterInstallment>>

    /** Real plans whatever the mode, for capture and everything else that works on the real ledger. */
    fun observePlansReal(): Flow<List<com.xemmy.mmbank.domain.model.PayLaterPlan>>
    fun observeInstallmentsReal(): Flow<List<com.xemmy.mmbank.domain.model.PayLaterInstallment>>

    suspend fun getPlan(planId: Long): com.xemmy.mmbank.domain.model.PayLaterPlan?
    suspend fun getInstallments(planId: Long): List<com.xemmy.mmbank.domain.model.PayLaterInstallment>

    /** Saves a new plan with its installments (their planId is filled in); returns the plan id. */
    suspend fun createPlan(
        plan: com.xemmy.mmbank.domain.model.PayLaterPlan,
        installments: List<com.xemmy.mmbank.domain.model.PayLaterInstallment>,
    ): Long

    /** Updates a plan's details (merchant, provider, accounts, note); its installments are untouched. */
    suspend fun updatePlan(plan: com.xemmy.mmbank.domain.model.PayLaterPlan)

    /**
     * Deletes the plan and its installments; transactions already recorded for paid ones stay. A
     * purchase hidden in favour of its payments counts as spending again when it has none in Activity.
     */
    suspend fun deletePlan(planId: Long)

    /** Moves due dates (installment id to the new one), all or nothing. One that is paid by now stays as it is. */
    suspend fun reschedule(dueDates: Map<Long, Long>)

    /** Records the payment of an installment from [fromAccountId] on [paidAtMillis] and stamps it paid. */
    suspend fun pay(installmentId: Long, fromAccountId: Long, paidAtMillis: Long): PayResult

    /** Removes the transaction(s) a payment recorded and marks the installment unpaid again. */
    suspend fun undoPayment(installmentId: Long)

    /**
     * Stamps an installment as paid by an already-captured transaction (an auto-matched SMS),
     * recording nothing new. Undo then only unmarks it; the captured transaction stays.
     */
    suspend fun matchInstallment(installmentId: Long, transactionId: Long, paidAtMillis: Long)

    /**
     * Marks an installment paid without recording a transaction, for a payment made outside the app's
     * accounts. If the provider's message still arrives, [com.xemmy.mmbank.domain.paylater.PayLaterAutoMatch] attaches it.
     */
    suspend fun markInstallmentPaid(installmentId: Long, paidAtMillis: Long)

    /**
     * The bank's message for a payment already recorded with [pay] arrived: the recorded row(s) go
     * and the captured transaction becomes the payment, in one step, so it is counted once.
     */
    suspend fun replaceRecordedPayment(installmentId: Long, transactionId: Long, paidAtMillis: Long)

    /**
     * Saves a reviewed Tabby split ([com.xemmy.mmbank.domain.paylater.TabbySplitPlan.Result]) and
     * applies its row changes, all or nothing; returns the plan id.
     */
    suspend fun createFromSplitReview(result: com.xemmy.mmbank.domain.paylater.TabbySplitPlan.Result): Long

    /**
     * The user just changed the category ([categoryChanged]) and/or person ([personChanged]) of
     * [transactionId]. When that row is the purchase or a payment of a Pay Later split, the whole
     * split follows ([com.xemmy.mmbank.domain.paylater.PayLaterAttribution.refileFromEdit]) and this
     * returns true, so the caller learns no merchant rule from it. False when the row is in no split.
     */
    suspend fun refileSplitOf(transactionId: Long, categoryChanged: Boolean, personChanged: Boolean): Boolean

    /**
     * Files every plan's payments under its purchase's category and person (the one-time fix for
     * splits made before payments followed their purchase). Rows the user filed by hand are kept.
     * Returns how many row fields changed.
     */
    suspend fun refileAll(): Int
}

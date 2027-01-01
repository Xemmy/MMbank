package com.xemmy.mmbank.data.repository

import androidx.room.invalidationTrackerFlow
import com.xemmy.mmbank.domain.account.BalanceNeutralFiling
import com.xemmy.mmbank.domain.intelligence.MerchantAliases
import androidx.room.withTransaction
import com.xemmy.mmbank.data.local.AppDatabase
import com.xemmy.mmbank.data.local.dao.TransactionDao
import com.xemmy.mmbank.data.local.entity.TransactionEntity
import com.xemmy.mmbank.data.local.entity.toDomain
import com.xemmy.mmbank.data.local.entity.toEntity
import com.xemmy.mmbank.domain.account.AccountBalanceCalculator
import com.xemmy.mmbank.domain.account.AccountNumberMatcher
import com.xemmy.mmbank.data.local.entity.MerchantKindMappingEntity
import com.xemmy.mmbank.domain.intelligence.BillDetector
import com.xemmy.mmbank.domain.ledger.CaptureCopies
import com.xemmy.mmbank.domain.ledger.CaptureDedupPolicy
import com.xemmy.mmbank.domain.ledger.CaptureDuplicateFinder
import com.xemmy.mmbank.domain.ledger.MerchantKindMatcher
import com.xemmy.mmbank.domain.ledger.OwnMove
import com.xemmy.mmbank.domain.ledger.PersonLearner
import com.xemmy.mmbank.domain.ledger.RefundMatcher
import com.xemmy.mmbank.domain.ledger.TransactionKindDetector
import com.xemmy.mmbank.domain.ledger.TransferLegs
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.parser.MerchantAccountLearner
import com.xemmy.mmbank.domain.repository.LedgerRepository
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.AssignmentSource
import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.CategoryMigrationMapping
import com.xemmy.mmbank.domain.model.IngestResult
import com.xemmy.mmbank.domain.model.ParsedTransaction
import com.xemmy.mmbank.domain.model.SpendingCategory
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.paylater.PayLaterCapture
import com.xemmy.mmbank.domain.paylater.PayLaterProviders
import com.xemmy.mmbank.domain.paylater.TabbyMoney
import com.xemmy.mmbank.domain.parser.AiConfidenceScorer
import com.xemmy.mmbank.domain.parser.CaptureAccountResolver
import com.xemmy.mmbank.domain.parser.CaptureCategoryResolver
import com.xemmy.mmbank.domain.categorize.DirectoryConfidence
import com.xemmy.mmbank.domain.categorize.MerchantDirectoryMatcher
import com.xemmy.mmbank.domain.parser.MerchantCategorizer
import com.xemmy.mmbank.domain.repository.CategoryRepository
import com.xemmy.mmbank.domain.repository.MerchantAccountRepository
import com.xemmy.mmbank.domain.repository.TransactionRepository
import com.xemmy.mmbank.domain.usecase.TransferMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import com.xemmy.mmbank.domain.account.LedgerFx
import com.xemmy.mmbank.domain.people.RowPerson
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class TransactionRepositoryImpl(
    private val database: AppDatabase,
    private val dao: TransactionDao,
    /**
     * Whether "Demo mode" is on. The ledger observers switch between the real
     * partition (false) and the disposable demo partition (true) reactively, so
     * flipping this hides/reveals the real data live without touching a row.
     */
    private val demoMode: StateFlow<Boolean>,
    /** Person newly captured transactions default to (Settings > Default person). */
    private val defaultPersonProvider: () -> String? = { null },
    /** People marked inactive in Settings; a learned pattern never assigns a new capture to one. */
    private val inactivePersonsProvider: () -> List<String> = { emptyList() },
    /** Dynamic category lookup for newly captured transactions (see [CategoryMatcher]). */
    private val categoryRepository: CategoryRepository? = null,
    /** The user's shop-type rules (type -> category id), read at capture time. */
    private val typeRuleProvider: () -> Map<com.xemmy.mmbank.domain.categorize.MerchantType, Long> = { emptyMap() },
    /**
     * Learned merchant -> account lookup, consulted only after the account
     * number in the message fails to identify one (see [CaptureAccountResolver]).
     * Nullable and defaulted like [categoryRepository] so every existing
     * construction site -- including the hand-written test fakes -- still
     * compiles and behaves exactly as before.
     */
    private val merchantAccountRepository: MerchantAccountRepository? = null,
    /**
     * Fire-and-forget hook run after a real, dedup-passing transaction is
     * inserted -- used by [com.xemmy.mmbank.di.AppContainer] to run the daily
     * budget pacing check. Never awaited and never allowed to affect the
     * ingest pipeline's own result.
     */
    private val onTransactionRecorded: (Transaction) -> Unit = {},
    /** A merged provider receipt just named the line of an already recorded payment (see BillAutoMatch.reassign). */
    private val onBillRefLearned: (Transaction) -> Unit = {},
    /**
     * Live foreign-currency converter for balances ([LedgerFx]). Null keeps
     * entries at face value, so hand-written test fakes behave as before.
     */
    private val ledgerFx: Flow<LedgerFx>? = null,
    /** Told when filing old rows left a corrected balance where it was; see [AccountChangeRecorder]. */
    onBalanceKept: (List<BalanceNeutralFiling.Kept>, Map<Long, String>) -> Unit = { _, _ -> },
) : TransactionRepository, LedgerRepository {

    /** Writes the account change log for edits that can move a balance; see [AccountChangeRecorder]. */
    private val changeLog = AccountChangeRecorder(database, onBalanceKept = onBalanceKept)

    // Every whole-ledger read below converts its rows on a background thread: with years of history
    // that alone is long enough to make a screen stutter.

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeTransactions(): Flow<List<Transaction>> =
        demoMode.flatMapLatest { demo -> dao.observeAll(demo) }
            .map { list -> list.map(TransactionEntity::toDomain) }
            .flowOn(Dispatchers.Default)

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeTransaction(id: Long): Flow<Transaction?> =
        demoMode.flatMapLatest { demo -> dao.observeById(id, demo) }
            .map { it?.toDomain() }
            .distinctUntilChanged()

    override fun observeChanges(): Flow<Unit> =
        combine(demoMode, database.invalidationTrackerFlow("transactions")) { _, _ -> }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observePeople(): Flow<List<RowPerson>> =
        demoMode.flatMapLatest { demo -> dao.observePeople(demo) }
            .map { rows -> rows.map { RowPerson(it.id, it.person, it.kind) } }
            .flowOn(Dispatchers.Default)

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeRecent(limit: Int): Flow<List<Transaction>> =
        demoMode.flatMapLatest { demo -> dao.observeRecent(demo, limit) }
            .map { list -> list.map(TransactionEntity::toDomain) }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeLedgerEntries(): Flow<List<AccountBalanceCalculator.LedgerEntry>> =
        demoMode.flatMapLatest { demo -> dao.observeLedgerEntries(demo) }
            .map { rows ->
                rows.map {
                    AccountBalanceCalculator.LedgerEntry(
                        accountId = it.accountId,
                        amount = it.amount,
                        currencyCode = it.currencyCode,
                        direction = it.direction,
                        historyOnly = it.historyOnly,
                    )
                }
            }
            .let { entries ->
                val fxFlow = ledgerFx ?: return@let entries
                combine(entries, fxFlow) { list, fx -> fx.apply(list) }
            }
            .flowOn(Dispatchers.Default)

    /**
     * Sliding-Window Deduplication Engine.
     *
     * The same purchase often arrives twice — once as an SMS and once as a bank
     * app push notification, seconds apart. Before inserting, we look for an
     * existing row with identical amount, currency and direction whose event
     * timestamp falls within ±[DEDUP_WINDOW_MILLIS]. The check and the insert
     * run inside one Room transaction so two channels racing each other can't
     * both pass the check.
     *
     * [dedupWindow] = false skips that check entirely — see the interface: the
     * window only means something when the timestamp is a real arrival time.
     */
    override suspend fun recordParsed(
        parsed: ParsedTransaction,
        message: CapturedMessage,
        dedupWindow: Boolean,
    ): IngestResult {
        // The post-capture hooks read the database on other connections, which only see
        // committed rows: they run once the transaction below has committed, never inside it.
        var recorded: Transaction? = null
        var refLearned: Transaction? = null
        val result = recordParsedInTransaction(parsed, message, dedupWindow, { recorded = it }, { refLearned = it })
        refLearned?.let(onBillRefLearned)
        recorded?.let(onTransactionRecorded)
        return result
    }

    private suspend fun recordParsedInTransaction(
        parsed: ParsedTransaction,
        message: CapturedMessage,
        dedupWindow: Boolean,
        onRecorded: (Transaction) -> Unit,
        onRefLearned: (Transaction) -> Unit,
    ): IngestResult = database.withTransaction {
        // The user's "also rename future messages" rules apply first, so category,
        // account and person learning all see the name the user chose.
        val parsed = parsed.merchant?.let { name ->
            val renamed = MerchantAliases.apply(name, database.merchantAliasDao().getAll().map { it.toDomain() })
            if (renamed == name) parsed else parsed.copy(merchant = renamed)
        } ?: parsed
        // Tabby's own purchase and payment messages name no card and are filed their own way
        // ([PayLaterCapture], 0.203.7).
        val tabby = PayLaterCapture.of(message.body, message.sender, message.title)
            .takeIf { parsed.direction == TransactionDirection.DEBIT }
        // A telecom / utility payment: the provider's receipt can trail the bank SMS by hours.
        val isBillPayment = BillDetector.isBiller(parsed.merchant)
        val incomingBillRef = if (isBillPayment) BillDetector.accountRef(message.body) else null
        val incoming = CaptureDedupPolicy.Side(
            message.source, message.body, parsed.accountNumberSuffix, parsed.merchant, sender = message.sender,
            reportedBalance = parsed.reportedBalance, reportedBalanceKind = parsed.reportedBalanceKind,
            direction = parsed.direction,
        )
        // A pasted message that was already captured, whenever that was: the paste importer has
        // collapsed its line breaks, so the exact-text lookup can miss it. The row is left as it is.
        if (message.source == TransactionSource.PASTED) {
            dao.findCapturedByAmount(parsed.amount, parsed.currencyCode, parsed.direction)
                .firstOrNull { CaptureDedupPolicy.holdsText(it.toDedupSide(), message.body) }
                ?.let { return@withTransaction IngestResult.Duplicate(it.id) }
        }
        val existing = if (dedupWindow) {
            dao.findDuplicateCandidatesInWindow(
                amount = parsed.amount,
                currencyCode = parsed.currencyCode,
                direction = parsed.direction,
                timestamp = message.timestampMillis,
                // The widest window any rule may use; the policy decides which one applies
                // (a late copy must prove itself by the bank's printed time or balance).
                windowMillis = CaptureDedupPolicy.DELAYED_WINDOW_MILLIS,
            ).firstOrNull { row ->
                // An added side holds no message: one that names an account the app knows takes its
                // place below (or is other money); any other copy of it joins it.
                (row.matchedRuleName != OwnMove.LABEL || parsed.accountNumberSuffix.isNullOrBlank() ||
                    detectAccountByNumber(parsed.accountNumberSuffix, parsed.currencyCode) == null) &&
                    CaptureDedupPolicy.isDuplicate(row.toDedupSide(), row.timestamp, incoming, message.timestampMillis)
            }
        } else {
            null
        }
        if (existing != null) {
            // Keep the line number the provider's receipt named, whichever message arrived first.
            if (incomingBillRef != null && existing.billRef == null) {
                dao.setBillRef(existing.id, incomingBillRef)
                onRefLearned(existing.copy(billRef = incomingBillRef).toDomain())
            }
            // The kept row came without an account (a Tabby receipt that beat the bank's SMS, or a
            // notification that beat the SMS a custom rule pins to an account): take the one this
            // copy knows, so that account's balance moves.
            if (existing.accountId == null) {
                val incomingSuffix = parsed.accountNumberSuffix?.takeIf { it.isNotBlank() }
                // The bank's charge of a payment Tabby reported: it came from a card after all.
                val bankCharge = PayLaterProviders.isReceipt(existing.rawMessage, existing.sender) &&
                    PayLaterCapture.isBankCharge(parsed.merchant, message.body, message.sender, message.title)
                // A row set aside as history only is in no account on purpose.
                val incomingAccountId = if (existing.historyOnly && !bankCharge) null else CaptureAccountResolver.resolve(
                    rulePinnedAccountId = parsed.assignAccountId,
                    detectedAccountId = incomingSuffix?.let { detectAccountByNumber(it, parsed.currencyCode) },
                    learnedAccountId = if (bankCharge) {
                        parsed.merchant?.let { merchantAccountRepository?.findAccountForMerchant(it) }
                    } else {
                        null
                    },
                )
                if (incomingAccountId != null || incomingSuffix != null) {
                    dao.adoptAccount(existing.id, incomingAccountId, incomingSuffix)
                }
                // Charged to a card the bank's message doesn't name: the user picks it, once.
                if (bankCharge && incomingAccountId == null) dao.setHistoryOnly(listOf(existing.id), false)
            }
            // Likewise the kind this copy's rule pins.
            TransactionKindDetector.mergedKind(parsed.kindOverride, existing.toDomain())?.let { pinned ->
                // Re-read: the row may have just taken an account or a bill line above.
                dao.getById(existing.id)?.copy(kind = pinned)?.let { row ->
                    dao.update(row)
                    if (pinned.isInternalMove) tryLinkTransfer(row)
                }
            }
            // The other half of a transfer may know the name and the balance (0.203.4).
            takeFromOtherHalf(existing, incoming, message.timestampMillis)
            // Remember which channel and text this copy came from, so the row never takes a second,
            // different message from that channel (a second payment) -- see CaptureCopies.
            val copies = CaptureCopies.append(existing.captureCopies, incoming.ownCopy())
            if (copies != existing.captureCopies) dao.setCaptureCopies(existing.id, copies)
            IngestResult.Duplicate(existing.id)
        } else {
            // Rule pin > account number printed in the message > learned
            // merchant rule. The ordering itself lives in CaptureAccountResolver
            // so it can be tested on its own rather than inferred from this
            // block.
            val rulePinnedAccountId = parsed.assignAccountId
            val numberAccountId = parsed.accountNumberSuffix
                ?.let { detectAccountByNumber(it, parsed.currencyCode) }
            // Only pay for the learned-rule read when the two stronger signals
            // both came up empty -- which includes a message that DID carry a
            // card number that matches no account, the case that otherwise
            // leaves a transaction unassigned forever. Never for Tabby's own
            // messages: they name no card, and the one once chosen for "Tabby"
            // would take money from a card that may not have paid.
            // A top-up of the Tabby balance, or a payment of the Tabby Card (0.206.0).
            val tabbyTopUp = TabbyMoney.isTopUp(parsed.direction, message.body, message.sender)
            val tabbyCardPayment = TabbyMoney.isCardPayment(parsed.direction, message.body, message.sender)
            val tabbyMove = tabbyTopUp || tabbyCardPayment
            val tabbyBalanceId = if (tabbyMove) {
                TabbyMoney.balanceAccount(activeAccounts(), parsed.currencyCode)?.id
            } else {
                null
            }
            val learnedAccountId = if (tabby == null && !tabbyMove && rulePinnedAccountId == null && numberAccountId == null) {
                parsed.merchant?.let { merchantAccountRepository?.findAccountForMerchant(it) }
            } else {
                null
            }
            // The price of a purchase paid later is never on a card.
            val detectedAccountId = if (tabby == PayLaterCapture.Message.PURCHASE) null else CaptureAccountResolver.resolve(
                rulePinnedAccountId = rulePinnedAccountId,
                detectedAccountId = numberAccountId,
                learnedAccountId = learnedAccountId,
            ) ?: tabbyBalanceId

            // Dynamic category: a confirmed merchant mapping wins outright; failing
            // that, an unconfirmed AI guess for the same merchant rides along as a
            // pending suggestion rather than being silently applied (see
            // AppContainer.onAiCategorySuggested). Only when neither applies does
            // MerchantCategorizer's keyword guess get bridged onto a same-named
            // dynamic category (see CategoryMigrationMapping) as a last resort --
            // CaptureCategoryResolver picks between the three.
            val confirmedCategoryId = parsed.merchant?.let { categoryRepository?.findCategoryForMerchant(it) }
            val pendingSuggestion = if (confirmedCategoryId == null) {
                parsed.merchant?.let { categoryRepository?.findPendingSuggestion(it) }
            } else null
            val keywordCategory = parsed.spendingCategoryOverride
                ?: MerchantCategorizer.categorize(parsed.merchant, message.body)
            // The bundled shop list runs ahead of the keyword guess, but never over a rule's own
            // category, a loan payment, a learned merchant or a pending AI suggestion.
            val directoryHit = if (confirmedCategoryId == null && pendingSuggestion == null &&
                parsed.spendingCategoryOverride == null && keywordCategory != SpendingCategory.LOANS
            ) {
                MerchantDirectoryMatcher.match(parsed.merchant, message.body)
                    ?.takeIf { it.confidence != DirectoryConfidence.LOW }
            } else null
            val directoryCategory = directoryHit?.category
            // The user's own "always file this kind of shop here" rule, when its category still exists.
            val typeRuleCategoryId = directoryHit?.type
                ?.let { typeRuleProvider()[it] }
                ?.takeIf { categoryRepository?.getById(it) != null }
            val spendingCategory = directoryCategory ?: keywordCategory
            suspend fun bridge(category: SpendingCategory?): Long? = category
                ?.takeIf { confirmedCategoryId == null && pendingSuggestion == null && it != SpendingCategory.UNCATEGORIZED }
                ?.let { CategoryMigrationMapping.ENUM_TO_CATEGORY_NAME[it] }
                ?.let { categoryRepository?.findCategoryIdByName(it) }
            val resolution = CaptureCategoryResolver.decide(
                confirmedCategoryId = confirmedCategoryId,
                hasPendingSuggestion = pendingSuggestion != null,
                bridgedCategoryId = bridge(keywordCategory),
                directoryCategoryId = bridge(directoryCategory),
                typeRuleCategoryId = typeRuleCategoryId,
            )
            val categoryId = resolution.categoryId

            // What the message is -- spend, refund, ATM, card payment... --
            // decided once the account is known, since a credit landing on a
            // credit card is a payment or a refund, never income.
            val accountType = detectedAccountId?.let { database.accountDao().getById(it)?.type }
            // What was once chosen for "Tabby" says nothing about money moving through it.
            val learnedKind = if (tabbyMove) null else parsed.merchant?.let { findKindForMerchant(it) }
            val kindInput = TransactionKindDetector.Input(
                direction = parsed.direction,
                matchedRuleName = parsed.matchedRuleName,
                rawMessage = message.body,
                merchant = parsed.merchant,
                accountType = accountType,
                category = parsed.category,
                ruleKind = parsed.kindOverride,
                learnedKind = learnedKind,
            )
            val detectedKind = TransactionKindDetector.detect(kindInput)
            // A shop's refund to a credit card, when the wording never says so, looks like a payment.
            val bareCardCredit = TransactionKindDetector.isBareCardCredit(kindInput)
            // A credit the bank didn't label as a refund can still be one: same
            // merchant, earlier purchase, no larger. Never second-guesses a kind
            // a rule or the user's own teaching already decided.
            // A refund -- whether the wording said so or the matcher recognised it -- remembers
            // which purchase it gave money back for, so the link can be shown and broken.
            var refundOfId: Long? = null
            val canBeRefund = !tabbyMove && !parsed.merchant.isNullOrBlank() && parsed.direction == TransactionDirection.CREDIT &&
                (detectedKind == TransactionKind.REFUND || bareCardCredit ||
                    (detectedKind == TransactionKind.INCOME && parsed.kindOverride == null && learnedKind == null))
            val kind = if (canBeRefund) {
                val credit = Transaction(
                    amount = parsed.amount,
                    currencyCode = parsed.currencyCode,
                    direction = parsed.direction,
                    merchant = parsed.merchant,
                    source = message.source,
                    timestampMillis = message.timestampMillis,
                )
                val original = RefundMatcher.findOriginal(
                    credit,
                    spendHistoryForMerchant(parsed.merchant!!),
                    // On a card, only a purchase made on that card: anything else is the card being paid.
                    onAccountId = detectedAccountId.takeIf { bareCardCredit },
                )
                refundOfId = original?.id
                if (original != null) TransactionKind.REFUND else detectedKind
            } else {
                detectedKind
            }

            // Who this belongs to: the default person, unless the user has moved
            // this merchant's last two rows to someone else (see PersonLearner).
            val defaultPerson = defaultPersonProvider()
            val person = PersonLearner.pick(
                parsed.merchant?.takeIf { it.isNotBlank() }?.let { dao.lastUserPersonsForMerchant(it) }.orEmpty(),
                defaultPerson,
                inactivePersonsProvider(),
            )
            // Learned only when the pattern chose someone other than the default.
            val personSource = if (person != null && !person.equals(defaultPerson?.trim(), ignoreCase = true)) {
                AssignmentSource.LEARNED
            } else {
                AssignmentSource.DEFAULT
            }

            val entity = TransactionEntity(
                amount = parsed.amount,
                currencyCode = parsed.currencyCode,
                direction = parsed.direction,
                merchant = parsed.merchant,
                source = message.source,
                sender = message.sender,
                rawMessage = message.body,
                matchedRuleName = parsed.matchedRuleName,
                timestamp = message.timestampMillis,
                createdAt = System.currentTimeMillis(),
                accountNumberSuffix = parsed.accountNumberSuffix,
                accountId = detectedAccountId,
                // In no account on purpose: a purchase paid later, or money from the Tabby balance.
                historyOnly = (tabby != null || tabbyMove) && detectedAccountId == null,
                category = parsed.category,
                person = person,
                personSource = personSource,
                refundOfId = refundOfId,
                categorySource = resolution.source,
                spendingCategory = spendingCategory,
                // A purchase paid later counts through its payments.
                excludeFromStats = parsed.excludeFromStats || tabby == PayLaterCapture.Message.PURCHASE &&
                    !PayLaterCapture.purchaseCounts(message.source, message.timestampMillis, System.currentTimeMillis()),
                categoryId = categoryId,
                needsCategoryApproval = pendingSuggestion != null,
                suggestedCategoryName = pendingSuggestion?.suggestedName,
                suggestedCategoryIcon = pendingSuggestion?.suggestedIcon,
                suggestedCategoryColorHex = pendingSuggestion?.suggestedColorHex,
                extractedMerchant = parsed.merchant,
                aiConfidence = AiConfidenceScorer.score(
                    // Deliberately the confirmed-only signal, not the final
                    // (possibly bridge-assigned) categoryId -- a bridge match
                    // is a KEYWORD_MATCH-strength guess, not a CONFIRMED_MAPPING
                    // one; spendingCategory already carries that signal below.
                    hasConfirmedCategory = confirmedCategoryId != null,
                    hasPendingSuggestion = pendingSuggestion != null,
                    spendingCategory = spendingCategory,
                ),
                kind = kind,
                reportedBalance = parsed.reportedBalance,
                reportedBalanceKind = parsed.reportedBalanceKind,
                billRef = incomingBillRef,
            )
            val id = dao.insert(entity)
            // A message for a side already added to a move takes its place; nothing is counted twice.
            val inserted = entity.copy(id = id)
            if (!absorbAddedSide(inserted)) tryLinkTransfer(inserted)
            if (tabbyCardPayment) addTabbyCardSide(id)
            // The row as it stands AFTER linking: a debit that just turned out
            // to be one leg of a card payment must not trip a budget alert or
            // feed subscription detection as if it were a purchase.
            onRecorded((dao.getById(id) ?: entity.copy(id = id)).toDomain())
            IngestResult.Inserted(id)
        }
    }

    private fun TransactionEntity.toDedupSide() = CaptureDedupPolicy.Side(
        source, rawMessage, accountNumberSuffix, merchant, billRef, sender,
        copies = CaptureCopies.parse(captureCopies),
        reportedBalance = reportedBalance, reportedBalanceKind = reportedBalanceKind,
        direction = direction,
    )

    /** What [existing] learns from [incoming], the other half of its transfer, written as one update. */
    private suspend fun takeFromOtherHalf(existing: TransactionEntity, incoming: CaptureDedupPolicy.Side, incomingAt: Long) {
        val taken = CaptureDedupPolicy.fromOtherHalf(existing.toDedupSide(), existing.timestamp, incoming, incomingAt) ?: return
        // Read again: the row may have just taken an account, a bill line or a kind above.
        val row = dao.getById(existing.id) ?: return
        var next = row.copy(
            merchant = taken.merchant ?: row.merchant,
            reportedBalance = taken.balance ?: row.reportedBalance,
            reportedBalanceKind = if (taken.balance != null) taken.balanceKind else row.reportedBalanceKind,
            timestamp = taken.at ?: row.timestamp,
        )
        if (taken.merchant != null) next = withWhatWasTaught(next)
        dao.update(next)
        if (next.kind != row.kind && next.kind.isInternalMove) tryLinkTransfer(next)
    }

    /**
     * [row], which has just been given a name, with what the user taught the app about that name:
     * the category and the type, never over a choice of their own.
     */
    private suspend fun withWhatWasTaught(row: TransactionEntity): TransactionEntity {
        val name = row.merchant ?: return row
        var next = row
        if (next.categorySource != AssignmentSource.USER && next.categorySource != AssignmentSource.PLAN) {
            categoryRepository?.findCategoryForMerchant(name)?.let {
                next = next.copy(categoryId = it, categorySource = AssignmentSource.LEARNED)
            }
        }
        TransactionKindDetector.mergedKind(findKindForMerchant(name), next.toDomain())?.let { next = next.copy(kind = it) }
        return next
    }

    override suspend fun mergeCaptureDuplicate(keepId: Long, removeId: Long): Boolean = database.withTransaction {
        if (keepId == removeId) return@withTransaction false
        val keep = dao.getById(keepId) ?: return@withTransaction false
        val remove = dao.getById(removeId) ?: return@withTransaction false
        dao.moveLabels(removeId, keepId)
        dao.moveSubscriptionLink(removeId, keepId)
        dao.dropSubscriptionLink(removeId)
        dao.movePlanSource(removeId, keepId)
        dao.moveInstallmentPayment(removeId, keepId)
        dao.moveRefundLinks(removeId, keepId)
        // What the user decided on the copy is not lost; what the capture decided never overrides the kept row.
        val takeCategory = keep.categorySource != AssignmentSource.USER && remove.categorySource == AssignmentSource.USER
        val takePerson = keep.personSource != AssignmentSource.USER && remove.personSource == AssignmentSource.USER
        val takeKind = !keep.kindUserSet && remove.kindUserSet && keep.linkedTransactionId == null
        // What both rows have heard, and what one half of a transfer adds to the other.
        val both = CaptureDuplicateFinder.absorbed(keep.toDomain(), remove.toDomain())
        var merged = keep.copy(
            accountId = keep.accountId ?: remove.accountId,
            accountNumberSuffix = keep.accountNumberSuffix ?: remove.accountNumberSuffix,
            merchant = keep.merchant?.takeIf { it.isNotBlank() } ?: remove.merchant,
            billRef = keep.billRef ?: remove.billRef,
            note = keep.note?.takeIf { it.isNotBlank() } ?: remove.note,
            categoryId = if (takeCategory) remove.categoryId else keep.categoryId,
            spendingCategory = if (takeCategory) remove.spendingCategory else keep.spendingCategory,
            categorySource = if (takeCategory) remove.categorySource else keep.categorySource,
            person = if (takePerson) remove.person else keep.person,
            personSource = if (takePerson) remove.personSource else keep.personSource,
            kind = if (takeKind) remove.kind else keep.kind,
            kindUserSet = keep.kindUserSet || takeKind,
            // The kept row now also heard from the copy's channel (and whatever the copy had absorbed).
            captureCopies = both.captureCopies,
            reportedBalance = both.reportedBalance,
            reportedBalanceKind = both.reportedBalanceKind,
            timestamp = both.timestampMillis,
        )
        val named = both.merchant != keep.merchant
        if (named) merged = withWhatWasTaught(merged)
        if (merged != keep) dao.update(merged)
        // Removing the copy also writes the account change log, so the balance moves back by its amount.
        deleteAndRelease(listOf(removeId))
        if (named && merged.kind != keep.kind && merged.kind.isInternalMove) tryLinkTransfer(merged)
        true
    }

    override suspend fun findIdByRawMessage(rawMessage: String): Long? =
        dao.findByRawMessage(rawMessage)?.id

    override suspend fun spendHistoryForMerchant(merchant: String): List<Transaction> =
        dao.findRealDebitsByMerchant(merchant).map { it.toDomain() }

    /**
     * Reconciles the two legs of a transfer or card payment (see
     * [TransferMatcher]) right after inserting [inserted], inside the same
     * Room transaction as the insert itself — matching [recordParsed]'s own
     * atomicity guarantee, so a second, unrelated pair racing in can never
     * grab an already-linked row.
     */
    private suspend fun tryLinkTransfer(inserted: TransactionEntity) {
        val candidates = dao.findUnlinkedOppositeDirectionCandidates(
            amount = inserted.amount,
            currencyCode = inserted.currencyCode,
            direction = inserted.direction,
            timestamp = inserted.timestamp,
            windowMillis = TransferMatcher.MAX_WINDOW_MILLIS,
            demo = inserted.isDemo,
        )
        if (candidates.isEmpty()) return
        val accountTypes = accountTypes()
        val self = inserted.toDomain()
        val match = TransferMatcher.bestMatch(self, candidates.map(TransactionEntity::toDomain), accountTypes) ?: return
        val kind = TransferMatcher.pairKind(self, match, accountTypes)
        dao.linkAsTransfer(inserted.id, match.id, kind, SpendingCategory.TRANSFERS)
        dao.linkAsTransfer(match.id, inserted.id, kind, SpendingCategory.TRANSFERS)
    }

    /** Re-detects [row]'s kind as if it stood alone (a kind the user set is kept). */
    private suspend fun standaloneKind(row: TransactionEntity, accountTypes: Map<Long, AccountType>): TransactionKind =
        if (row.kindUserSet) {
            row.kind
        } else {
            TransactionKindDetector.detect(
                TransactionKindDetector.Input(
                    direction = row.direction,
                    matchedRuleName = row.matchedRuleName,
                    rawMessage = row.rawMessage,
                    merchant = row.merchant,
                    accountType = row.accountId?.let { accountTypes[it] },
                    category = row.category,
                    learnedKind = row.merchant?.let { findKindForMerchant(it) },
                ),
            )
        }

    private suspend fun accountTypes(): Map<Long, AccountType> =
        database.accountDao().getActive().associate { it.id to it.type }

    /**
     * Deletes [ids] and releases whatever they were linked to. Without this
     * the surviving leg kept pointing at a row that no longer exists and kept
     * its transfer kind -- silently hidden from Spent/Received forever. The
     * partner gets the kind it would have had on its own (a kind the user set
     * by hand is kept).
     */
    private suspend fun deleteAndRelease(ids: List<Long>): Int = database.withTransaction {
        val linked = dao.getLinkedPartners(ids)
        removeAddedSides(linked.filter { it.matchedRuleName == OwnMove.LABEL })
        val partners = linked.filter { it.matchedRuleName != OwnMove.LABEL }
        // Read first: once the rows are gone there is nothing left to say what the balance lost.
        val doomed = ids.chunked(SQL_ID_CHUNK).flatMap { dao.getByIds(it) }.map(TransactionEntity::toDomain)
        // An added side left old corrected balances as they were; removing it does too.
        changeLog.keepSteady(doomed.filter { it.matchedRuleName == OwnMove.LABEL }.map { it to it.copy(accountId = null) })
        val deleted = dao.deleteMany(ids)
        changeLog.recordDeletes(doomed)
        if (partners.isNotEmpty()) {
            val accountTypes = accountTypes()
            partners.forEach { partner ->
                dao.update(partner.copy(linkedTransactionId = null, kind = standaloneKind(partner, accountTypes)))
            }
        }
        deleted
    }

    /** Whatever the user typed in is their choice: a category or person on a manual row is `USER`. */
    override suspend fun recordManual(transaction: Transaction): Long = insertManual(transaction, reason = null, note = null)

    override suspend fun recordAdjustment(transaction: Transaction, reason: String?, note: String?): Long =
        insertManual(transaction, reason, note)

    /**
     * What is typed while Demo mode is on belongs to the sample data, like everything else on the screen
     * then. Who chose the category and the person is the caller's to say; a category without a word
     * about it is the user's own.
     */
    private suspend fun insertManual(transaction: Transaction, reason: String?, note: String?): Long =
        database.withTransaction {
            val typed = typedRow(transaction, demo = demoMode.value)
            val id = dao.insert(typed.toEntity())
            // An ordinary new row is the ledger itself and needs no log entry; a balance adjustment
            // is the one manual row whose whole purpose is to move a balance, so it gets one.
            if (transaction.kind == TransactionKind.ADJUSTMENT) {
                changeLog.recordAdjustment(typed.copy(id = id), reason, note?.trim()?.takeIf { it.isNotEmpty() })
            }
            id
        }

    // --- LedgerRepository ---

    override suspend fun recordTransfer(draft: TransferLegs.Draft): Int = database.withTransaction {
        val (out, inn) = TransferLegs.build(draft, label = MANUAL_TRANSFER_LABEL)
        val demo = demoMode.value
        val outId = out?.let { dao.insert(it.copy(isDemo = demo).toEntity()) }
        val inId = inn?.let { dao.insert(it.copy(isDemo = demo).toEntity()) }
        if (outId != null && inId != null) {
            val kind = TransferLegs.kindFor(draft)
            dao.linkAsTransfer(outId, inId, kind, SpendingCategory.TRANSFERS)
            dao.linkAsTransfer(inId, outId, kind, SpendingCategory.TRANSFERS)
        }
        listOfNotNull(outId, inId).size
    }

    override suspend fun setKind(transactionId: Long, kind: TransactionKind, rememberForMerchant: Boolean): Int =
        database.withTransaction {
            val row = dao.getById(transactionId) ?: return@withTransaction 0
            val accountTypes = accountTypes()
            val newKind = TransactionKindDetector.coerce(kind, row.direction)
            var updated = row.copy(kind = newKind, kindUserSet = true)

            val partner = row.linkedTransactionId?.let { dao.getById(it) }
            if (partner != null) {
                if (newKind.isInternalMove) {
                    // Transfer <-> card payment: keep the pair consistent.
                    if (!partner.kindUserSet) dao.update(partner.copy(kind = newKind))
                } else {
                    // No longer one side of a move: release the other side, or remove it if it was
                    // only added for this move.
                    if (partner.matchedRuleName == OwnMove.LABEL) {
                        removeAddedSides(listOf(partner))
                    } else {
                        dao.update(partner.copy(linkedTransactionId = null, kind = standaloneKind(partner, accountTypes)))
                    }
                    updated = updated.copy(linkedTransactionId = null)
                }
            } else if (row.linkedTransactionId != null) {
                // The other side no longer exists (deleted, or never restored): a link to nothing helps no one.
                updated = updated.copy(linkedTransactionId = null)
            }
            dao.update(updated)
            if (newKind.isInternalMove && updated.linkedTransactionId == null) tryLinkTransfer(updated)

            if (rememberForMerchant) learnKind(row, newKind) else 0
        }

    override suspend fun rememberKind(transactionId: Long, kind: TransactionKind): Int = database.withTransaction {
        val row = dao.getById(transactionId) ?: return@withTransaction 0
        learnKind(row, TransactionKindDetector.coerce(kind, row.direction))
    }

    /** The merchant of [row] -> [kind], applied to its other automatically-classified rows; how many changed. */
    private suspend fun learnKind(row: TransactionEntity, kind: TransactionKind): Int {
        val merchant = row.merchant?.trim()?.takeIf { it.isNotEmpty() }
        // A sample row teaches nothing: the rule would sort the user's own payments.
        if (merchant == null || row.isDemo) return 0
        database.merchantKindDao().upsert(MerchantKindMappingEntity(merchantPattern = merchant, kind = kind))
        val candidates = dao.getAutoClassifiedWithMerchant().filter { it.id != row.id }
        val ids = MerchantAccountLearner.idsToBackfill(
            candidates.map { MerchantAccountLearner.Candidate(it.id, it.merchant.orEmpty()) },
            merchant,
        ).toSet()
        var changed = 0
        candidates.filter { it.id in ids }.forEach { other ->
            val coerced = TransactionKindDetector.coerce(kind, other.direction)
            if (coerced != other.kind) {
                dao.update(other.copy(kind = coerced))
                if (coerced.isInternalMove) tryLinkTransfer(other.copy(kind = coerced))
                changed++
            }
        }
        return changed
    }

    override suspend fun answerMove(ids: List<Long>, answer: OwnMove.Answer, newAccountId: Long?): OwnMove.Done =
        database.withTransaction {
            val rows = ids.chunked(SQL_ID_CHUNK).flatMap { dao.getByIds(it) }.map(TransactionEntity::toDomain)
            val other = (answer as? OwnMove.Answer.Existing)?.let { dao.getById(it.otherId)?.toDomain() }
            val wanted = rows.mapNotNull { it.accountId } + listOfNotNull(other?.accountId, (answer as? OwnMove.Answer.ToAccount)?.accountId)
            val accounts = wanted.distinct().mapNotNull { database.accountDao().getById(it)?.toDomain() }.associateBy { it.id }
            val plan = OwnMove.plan(rows, answer, accounts, other)
            if (plan.isEmpty) return@withTransaction OwnMove.Done()
            val before = (rows + listOfNotNull(other)).filter { row -> plan.changed.any { it.id == row.id } }
            val changed = plan.changed.associateBy { it.id }
            val addedIds = mutableListOf<Long>()
            val added = mutableListOf<Transaction>()
            plan.added.forEach { (rowId, leg) ->
                val row = changed.getValue(rowId)
                val legId = dao.insert(leg.copy(linkedTransactionId = rowId).toEntity())
                dao.update(row.copy(linkedTransactionId = legId).toEntity())
                addedIds += legId
                added += leg.copy(id = legId, linkedTransactionId = rowId)
            }
            plan.changed.filter { row -> plan.added.none { it.first == row.id } }.forEach { dao.update(it.toEntity()) }
            // A side for a payment older than the account's last correction is already in its balance.
            val openingBefore = added.mapNotNull { it.accountId }.distinct()
                .associateWith { database.accountDao().getById(it)?.openingBalance ?: java.math.BigDecimal.ZERO }
            changeLog.keepSteady(added.filter { it.accountId != newAccountId }.map { it.copy(accountId = null) to it })
            val shifts = openingBefore.mapNotNull { (accountId, opening) ->
                val now = database.accountDao().getById(accountId)?.openingBalance ?: return@mapNotNull null
                (accountId to now - opening).takeIf { it.second.signum() != 0 }
            }.toMap()
            OwnMove.Done(before = before, addedIds = addedIds, shifts = shifts)
        }

    override suspend fun undoMove(done: OwnMove.Done) = database.withTransaction {
        if (done.addedIds.isNotEmpty()) dao.deleteMany(done.addedIds)
        done.before.forEach { was ->
            val live = dao.getById(was.id)?.toDomain() ?: return@forEach
            dao.update(
                live.copy(
                    kind = was.kind,
                    kindUserSet = was.kindUserSet,
                    spendingCategory = was.spendingCategory,
                    linkedTransactionId = was.linkedTransactionId,
                    historyOnly = was.historyOnly,
                    note = was.note,
                    refundOfId = was.refundOfId,
                ).toEntity(),
            )
        }
        done.shifts.forEach { (accountId, shift) ->
            database.accountDao().getById(accountId)?.let { database.accountDao().setOpeningBalance(accountId, it.openingBalance - shift) }
        }
    }

    private suspend fun activeAccounts(): List<Account> =
        database.accountDao().getActive().map { it.toDomain() }

    /** What was paid comes off the Tabby Card's debt, when there is one such account and no side yet. */
    private suspend fun addTabbyCardSide(id: Long) {
        val row = dao.getById(id) ?: return
        if (row.linkedTransactionId != null) return
        val card = TabbyMoney.cardAccount(activeAccounts(), row.currencyCode) ?: return
        answerMove(listOf(id), OwnMove.Answer.ToAccount(card.id), newAccountId = null)
    }

    override suspend fun fileTabbyMoves() = database.withTransaction {
        val rows = allOf(demo = false)
            .filter { TabbyMoney.isTopUp(it) || TabbyMoney.isCardPayment(it) }
            .sortedBy { it.timestampMillis }
        rows.forEach { old ->
            val row = dao.getById(old.id) ?: return@forEach
            if (row.linkedTransactionId != null || row.kindUserSet) return@forEach
            val card = TabbyMoney.isCardPayment(old)
            val fixed = row.copy(
                kind = if (card) TransactionKind.CARD_PAYMENT else TransactionKind.defaultFor(row.direction),
                matchedRuleName = if (card) TabbyMoney.CARD_PAYMENT_RULE else row.matchedRuleName,
                // Money of the Tabby balance: an old row moves no account and asks for none.
                historyOnly = row.historyOnly || row.accountId == null,
                refundOfId = null,
            )
            dao.update(fixed)
            tryLinkTransfer(fixed)
            if (card) addTabbyCardSide(fixed.id)
        }
    }

    /**
     * [inserted], a message just captured, takes the place of a side added earlier to a move on its
     * account ([OwnMove.replacedBy]): the move then runs between the payment and this message.
     */
    private suspend fun absorbAddedSide(inserted: TransactionEntity): Boolean {
        val accountId = inserted.accountId ?: return false
        val sides = dao.findAddedSides(
            accountId = accountId,
            direction = inserted.direction,
            from = inserted.timestamp - OwnMove.LATE_MILLIS,
            to = inserted.timestamp + OwnMove.LINK_WINDOW_MILLIS,
            demo = inserted.isDemo,
        )
        if (sides.isEmpty()) return false
        val row = inserted.toDomain()
        val side = OwnMove.replacedBy(row, sides.map(TransactionEntity::toDomain)) ?: return false
        val partner = side.linkedTransactionId?.let { dao.getById(it) } ?: return false
        // The message counts as any capture does, so an old side first gives back what it had moved.
        changeLog.keepSteady(listOf(side to side.copy(accountId = null), row.copy(accountId = null) to row))
        dao.deleteMany(listOf(side.id))
        dao.update(partner.copy(linkedTransactionId = inserted.id))
        dao.update(inserted.copy(linkedTransactionId = partner.id, kind = partner.kind, spendingCategory = SpendingCategory.TRANSFERS))
        return true
    }

    /** Sides added to a move go with the payment they were added for. */
    private suspend fun removeAddedSides(sides: List<TransactionEntity>) {
        if (sides.isEmpty()) return
        val rows = sides.map(TransactionEntity::toDomain)
        changeLog.keepSteady(rows.map { it to it.copy(accountId = null) })
        changeLog.recordDeletes(rows)
        dao.deleteMany(rows.map { it.id })
    }

    override suspend fun findKindForMerchant(merchant: String): TransactionKind? =
        MerchantKindMatcher.match(merchant, database.merchantKindDao().getAll().map { it.toDomain() })

    override suspend fun forgetMerchantKind(merchant: String): Int =
        database.merchantKindDao().deleteByMerchant(merchant.trim())

    override fun observeMerchantKinds(): Flow<List<com.xemmy.mmbank.domain.model.MerchantKindMapping>> =
        database.merchantKindDao().observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun update(transaction: Transaction) = database.withTransaction {
        val old = dao.getById(transaction.id)?.toDomain()
        // "History only" means something only without an account: filing the row clears it.
        val saved = if (transaction.accountId != null && transaction.historyOnly) transaction.copy(historyOnly = false) else transaction
        dao.update(saved.toEntity())
        if (old != null) changeLog.recordEdits(listOf(old to saved))
        // A side added to a move follows its payment's amount and time.
        val side = saved.linkedTransactionId?.let { dao.getById(it) }
        if (side != null && side.matchedRuleName == OwnMove.LABEL && side.currencyCode == saved.currencyCode &&
            old != null && (old.amount.compareTo(saved.amount) != 0 || old.timestampMillis != saved.timestampMillis)
        ) {
            val followed = side.copy(amount = saved.amount, timestamp = saved.timestampMillis)
            dao.update(followed)
            changeLog.recordEdits(listOf(side.toDomain() to followed.toDomain()))
        }
    }

    override suspend fun setHistoryOnly(ids: List<Long>, historyOnly: Boolean): Int =
        ids.chunked(SQL_ID_CHUNK).sumOf { dao.setHistoryOnly(it, historyOnly) }

    override suspend fun assignAccount(transactionId: Long, accountId: Long?) = database.withTransaction {
        val old = dao.getById(transactionId)?.toDomain()
        dao.assignAccount(transactionId, accountId)
        // A Tabby message with no card is Tabby balance money, not something to ask about.
        if (accountId == null && old != null && PayLaterCapture.of(old.rawMessage, old.sender) != null) {
            dao.setHistoryOnly(listOf(transactionId), true)
        }
        if (old != null) changeLog.recordEdits(listOf(old to old.copy(accountId = accountId)))
    }

    override suspend fun assignAccountForRule(ruleName: String, accountId: Long): Int = database.withTransaction {
        val demo = demoMode.value
        val moving = dao.getUnassignedByRuleName(ruleName, demo).map(TransactionEntity::toDomain)
        val moved = dao.assignAccountByRuleName(ruleName, accountId, demo)
        changeLog.recordEdits(moving.map { it to it.copy(accountId = accountId) })
        moved
    }

    override suspend fun setPerson(transactionId: Long, person: String?) =
        dao.setPerson(transactionId, person?.trim()?.takeIf { it.isNotBlank() })

    override suspend fun setSpendingCategory(
        transactionId: Long,
        category: com.xemmy.mmbank.domain.model.SpendingCategory,
    ) = dao.setSpendingCategory(transactionId, category)

    override suspend fun renamePerson(from: String, to: String?) =
        dao.renamePerson(from, to?.trim()?.takeIf { it.isNotBlank() }, demoMode.value)

    override suspend fun setBillRef(transactionId: Long, ref: String) = dao.setBillRef(transactionId, ref)

    override suspend fun clearBillRef(transactionId: Long, ref: String) = dao.clearBillRef(transactionId, ref)

    override suspend fun setLoanAccount(transactionId: Long, loanAccountId: Long?) = dao.setLoanAccount(transactionId, loanAccountId)

    override suspend fun delete(transactionId: Long) {
        deleteAndRelease(listOf(transactionId))
    }

    override suspend fun bulkSetCategory(
        ids: List<Long>,
        category: com.xemmy.mmbank.domain.model.SpendingCategory,
    ): Int = dao.bulkSetCategory(ids, category)

    override suspend fun bulkSetExcludeFromStats(ids: List<Long>, excluded: Boolean): Int =
        dao.bulkSetExcludeFromStats(ids, excluded)

    override suspend fun deleteMany(ids: List<Long>): Int = deleteAndRelease(ids)

    override suspend fun bulkAssignAccount(ids: List<Long>, accountId: Long?): Int = bulkAssign(ids, accountId, keepBalance = true)

    override suspend fun bulkAssignAccountCounted(ids: List<Long>, accountId: Long): Int =
        bulkAssign(ids, accountId, keepBalance = false)

    private suspend fun bulkAssign(ids: List<Long>, accountId: Long?, keepBalance: Boolean): Int = database.withTransaction {
        val moving = ids.chunked(SQL_ID_CHUNK).flatMap { dao.getByIds(it) }.map(TransactionEntity::toDomain)
        val moved = ids.chunked(SQL_ID_CHUNK).sumOf { dao.bulkAssignAccount(it, accountId) }
        if (accountId == null) {
            val tabby = moving.filter { PayLaterCapture.of(it.rawMessage, it.sender) != null }.map { it.id }
            tabby.chunked(SQL_ID_CHUNK).forEach { dao.setHistoryOnly(it, true) }
        }
        changeLog.recordEdits(moving.map { it to it.copy(accountId = accountId) }, keepBalance = keepBalance)
        moved
    }

    override suspend fun bulkSetPerson(ids: List<Long>, person: String?): Int =
        dao.bulkSetPerson(ids, person?.trim()?.takeIf { it.isNotBlank() })

    override suspend fun getAllReal(): List<Transaction> = allOf(demo = false)

    override suspend fun getAllShown(): List<Transaction> = allOf(demoMode.value)

    private suspend fun allOf(demo: Boolean): List<Transaction> {
        val rows = dao.getAllOf(demo)
        return withContext(Dispatchers.Default) { rows.map(TransactionEntity::toDomain) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeUncategorized(): Flow<List<Transaction>> =
        demoMode.flatMapLatest { demo -> dao.observeUncategorized(demo) }
            .map { list -> list.map(TransactionEntity::toDomain) }
            .flowOn(Dispatchers.Default)

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeUncategorizedCount(): Flow<Int> =
        demoMode.flatMapLatest { demo -> dao.observeUncategorizedCount(demo) }.distinctUntilChanged()

    override suspend fun setCategory(transactionId: Long, categoryId: Long?) =
        dao.setCategory(transactionId, categoryId)

    override suspend fun bulkSetCategoryId(ids: List<Long>, categoryId: Long?): Int =
        dao.bulkSetCategoryId(ids, categoryId)

    override suspend fun dismissCategorySuggestion(transactionId: Long) =
        dao.dismissCategorySuggestion(transactionId)

    override suspend fun reassignCategory(oldCategoryId: Long, newCategoryId: Long?): Int =
        dao.reassignCategory(oldCategoryId, newCategoryId, demoMode.value)

    /**
     * Matches the account/card number pulled from a bank message (e.g. "*208",
     * "XXX520001") against each account's number and extra card numbers; see
     * [AccountNumberMatcher] for the rules.
     */
    private suspend fun detectAccountByNumber(detected: String, currencyCode: String): Long? =
        AccountNumberMatcher.match(
            detected = detected,
            currencyCode = currencyCode,
            candidates = database.accountDao().getActive().map {
                AccountNumberMatcher.Candidate(it.id, it.accountNumber, it.cardEndings, it.currencyCode)
            },
        )

    companion object {
        /** ±2 minutes, per the dedup strategy. */
        const val DEDUP_WINDOW_MILLIS: Long = CaptureDedupPolicy.NEAR_WINDOW_MILLIS

        /** How far apart a bank deduction SMS and the provider's receipt for one bill payment may arrive. */
        const val BILL_DEDUP_WINDOW_MILLIS: Long = CaptureDedupPolicy.BILL_WINDOW_MILLIS

        /** matchedRuleName on both legs of a transfer the user entered by hand. */
        const val MANUAL_TRANSFER_LABEL = "Manual transfer"

        /** Well under SQLite's bound-variable limit, for `id IN (...)` reads of a big selection. */
        private const val SQL_ID_CHUNK = 500
    }
}

/** The row a typed payment is stored as; the account history is written from this one, never from what was typed. */
internal fun typedRow(transaction: Transaction, demo: Boolean): Transaction = transaction.copy(
    isDemo = transaction.isDemo || demo,
    categorySource = if (transaction.categoryId != null && transaction.categorySource == AssignmentSource.DEFAULT) {
        AssignmentSource.USER
    } else {
        transaction.categorySource
    },
)

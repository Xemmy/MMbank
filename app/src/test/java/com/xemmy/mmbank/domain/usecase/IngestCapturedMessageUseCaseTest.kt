package com.xemmy.mmbank.domain.usecase

import com.xemmy.mmbank.domain.ledger.TransactionKindDetector
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.account.AccountBalanceCalculator
import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.IgnoredMessagePattern
import com.xemmy.mmbank.domain.model.IngestResult
import com.xemmy.mmbank.domain.model.ParsedTransaction
import com.xemmy.mmbank.domain.model.ParsingRule
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.parser.CompiledRuleCache
import com.xemmy.mmbank.domain.parser.IgnoredMessageCache
import com.xemmy.mmbank.domain.parser.MessageSimilarity
import com.xemmy.mmbank.domain.repository.IgnoredMessageRepository
import com.xemmy.mmbank.domain.repository.ParsingRuleRepository
import com.xemmy.mmbank.domain.repository.TransactionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IngestCapturedMessageUseCaseTest {

    private class FakeRuleRepository(
        val rules: MutableStateFlow<List<ParsingRule>>,
    ) : ParsingRuleRepository {
        override fun observeAll(): Flow<List<ParsingRule>> = rules
        override fun observeAllReal(): Flow<List<ParsingRule>> = rules
        override suspend fun getEnabled(): List<ParsingRule> = rules.value.filter { it.enabled }
        override suspend fun getById(id: Long): ParsingRule? = rules.value.firstOrNull { it.id == id }
        override suspend fun save(rule: ParsingRule): Long = rule.id
        override suspend fun delete(id: Long) = Unit
    }

    private class RecordingTransactionRepository : TransactionRepository {
        var lastParsed: ParsedTransaction? = null
        var lastDedupWindow: Boolean? = null
        override suspend fun recordParsed(
            parsed: ParsedTransaction,
            message: CapturedMessage,
            dedupWindow: Boolean,
        ): IngestResult {
            lastParsed = parsed
            lastDedupWindow = dedupWindow
            return IngestResult.Inserted(1L)
        }

        override suspend fun findIdByRawMessage(rawMessage: String): Long? = null

        override fun observeTransactions(): Flow<List<Transaction>> = flowOf(emptyList())
        override fun observeRecent(limit: Int): Flow<List<Transaction>> = flowOf(emptyList())
        override fun observeLedgerEntries(): Flow<List<AccountBalanceCalculator.LedgerEntry>> = flowOf(emptyList())
        override suspend fun recordManual(transaction: Transaction): Long = 1L
        override suspend fun update(transaction: Transaction) = Unit
        override suspend fun assignAccount(transactionId: Long, accountId: Long?) = Unit
        override suspend fun assignAccountForRule(ruleName: String, accountId: Long): Int = 0
        override suspend fun setPerson(transactionId: Long, person: String?) = Unit
        override suspend fun setSpendingCategory(
            transactionId: Long,
            category: com.xemmy.mmbank.domain.model.SpendingCategory,
        ) = Unit
        override suspend fun renamePerson(from: String, to: String?) = Unit
        override suspend fun delete(transactionId: Long) = Unit
        override suspend fun bulkSetCategory(
            ids: List<Long>,
            category: com.xemmy.mmbank.domain.model.SpendingCategory,
        ): Int = 0
        override suspend fun bulkSetExcludeFromStats(ids: List<Long>, excluded: Boolean): Int = 0
        override suspend fun deleteMany(ids: List<Long>): Int = 0
        override suspend fun bulkAssignAccount(ids: List<Long>, accountId: Long?): Int = 0
        override suspend fun bulkSetPerson(ids: List<Long>, person: String?): Int = 0
        override suspend fun getAllReal(): List<Transaction> = emptyList()
        override fun observeUncategorized(): Flow<List<Transaction>> = flowOf(emptyList())
        override suspend fun setCategory(transactionId: Long, categoryId: Long?) = Unit
        override suspend fun bulkSetCategoryId(ids: List<Long>, categoryId: Long?): Int = 0
        override suspend fun dismissCategorySuggestion(transactionId: Long) = Unit
        override suspend fun reassignCategory(oldCategoryId: Long, newCategoryId: Long?): Int = 0
    }

    private class FakeIgnoredMessageRepository(
        private val patterns: List<IgnoredMessagePattern>,
    ) : IgnoredMessageRepository {
        override fun observeAll(): Flow<List<IgnoredMessagePattern>> = flowOf(patterns)
        override suspend fun add(sample: String, now: Long): Boolean = true
        override suspend fun delete(id: Long) = Unit
    }

    private val recorder = RecordingTransactionRepository()
    private val ruleFlow = MutableStateFlow<List<ParsingRule>>(emptyList())

    private fun useCase(
        onGate1Miss: (CapturedMessage) -> Unit = {},
        ignoredSamples: List<String> = emptyList(),
        ignoredKeywords: List<String> = emptyList(),
    ): IngestCapturedMessageUseCase {
        // Unconfined scope: the cache's stateIn collects the fake flow synchronously.
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val cache = CompiledRuleCache(FakeRuleRepository(ruleFlow), scope)
        val ignored = ignoredSamples
            .mapIndexed { index, sample ->
                IgnoredMessagePattern(
                    id = index + 1L,
                    fingerprint = MessageSimilarity.fingerprint(sample),
                    sample = sample,
                    createdAt = 0L,
                )
            }
        return IngestCapturedMessageUseCase(
            customRules = cache,
            transactionRepository = recorder,
            onGate1Miss = onGate1Miss,
            fallbackCurrencyProvider = { "USD" },
            ignoredMessages = IgnoredMessageCache(
                FakeIgnoredMessageRepository(ignored),
                scope,
                object : com.xemmy.mmbank.domain.repository.IgnoredKeywordRepository {
                    override fun observeAll(): Flow<List<com.xemmy.mmbank.domain.model.IgnoredKeyword>> =
                        flowOf(ignoredKeywords.mapIndexed { i, w -> com.xemmy.mmbank.domain.model.IgnoredKeyword(i + 1L, w, 0L) })
                    override suspend fun add(keyword: String, now: Long) = true
                    override suspend fun delete(id: Long) = Unit
                },
            ),
        )
    }

    private fun push(sender: String, body: String, title: String? = null) = CapturedMessage(
        source = TransactionSource.PUSH_NOTIFICATION,
        sender = sender,
        title = title,
        body = body,
        timestampMillis = 0L,
    )

    private val bankStyleBody = "Payment of AED 250.00 at CARREFOUR was made from your account *617"

    @Test
    fun `bank app notification still parses via built-ins`() = runBlocking {
        val result = useCase().invoke(push("com.adcb.bank", bankStyleBody))
        assertTrue(result is IngestResult.Inserted)
        assertEquals("AED", recorder.lastParsed?.currencyCode)
    }

    @Test
    fun `telegram notification with transaction-looking numbers is ignored`() = runBlocking {
        val result = useCase().invoke(push("org.telegram.messenger", bankStyleBody))
        assertEquals(IngestResult.NoMatch, result)
        assertNull(recorder.lastParsed)
    }

    @Test
    fun `whatsapp notification is ignored too`() = runBlocking {
        val result = useCase().invoke(push("com.whatsapp", "You received 3,000 USD, paid to your wallet"))
        assertEquals(IngestResult.NoMatch, result)
    }

    @Test
    fun `custom rule explicitly targeting telegram still captures`() = runBlocking {
        ruleFlow.value = listOf(
            ParsingRule(
                id = 1,
                name = "Telegram wallet bot",
                pattern = "Wallet: (?<amount>\\d+(?:\\.\\d+)?) (?<currency>[A-Z]{3})",
                senderPattern = "org\\.telegram",
                direction = TransactionDirection.CREDIT,
            )
        )
        val result = useCase().invoke(push("org.telegram.messenger", "Wallet: 42.50 USD received"))
        assertTrue(result is IngestResult.Inserted)
        assertEquals("Telegram wallet bot", recorder.lastParsed?.matchedRuleName)
    }

    @Test
    fun `digit-free message short-circuits to NoMatch`() = runBlocking {
        val result = useCase().invoke(push("com.adcb.bank", "Your statement is ready"))
        assertEquals(IngestResult.NoMatch, result)
    }

    @Test
    fun `sms sender is not affected by the social guard`() = runBlocking {
        val message = CapturedMessage(
            source = TransactionSource.SMS,
            sender = "ADCB",
            title = null,
            body = bankStyleBody,
            timestampMillis = 0L,
        )
        assertTrue(useCase().invoke(message) is IngestResult.Inserted)
    }

    @Test
    fun `tabby decreased adjustment is a credit classified as a refund`() = runBlocking {
        val result = useCase().invoke(
            push(
                sender = "com.tabby.customer",
                body = "Your CAREEM RIDE purchase was decreased by AED 5.58",
                title = "Transaction adjusted",
            )
        )
        assertTrue(result is IngestResult.Inserted)
        val parsed = recorder.lastParsed!!
        assertEquals("builtin.en.adjust.decrease", parsed.matchedRuleName)
        assertEquals(TransactionDirection.CREDIT, parsed.direction)
        // A partial refund now lowers spending instead of vanishing from it.
        assertEquals(TransactionKind.REFUND, kindOf(parsed))
    }

    @Test
    fun `tabby increased adjustment is a debit classified as spend`() = runBlocking {
        val result = useCase().invoke(
            push(
                sender = "com.tabby.customer",
                body = "Your NOON order was increased by AED 12.00",
                title = "Transaction adjusted",
            )
        )
        assertTrue(result is IngestResult.Inserted)
        val parsed = recorder.lastParsed!!
        assertEquals("builtin.en.adjust.increase", parsed.matchedRuleName)
        assertEquals(TransactionDirection.DEBIT, parsed.direction)
        assertEquals(TransactionKind.SPEND, kindOf(parsed))
    }

    @Test
    fun `ordinary purchase is not excluded from stats`() = runBlocking {
        val result = useCase().invoke(push("com.adcb.bank", bankStyleBody))
        assertTrue(result is IngestResult.Inserted)
        assertFalse(recorder.lastParsed!!.excludeFromStats)
    }

    @Test
    fun `card payment credited message is a card payment tagged as a transfer`() = runBlocking {
        val result = useCase().invoke(
            push(
                "com.adcb.bank",
                "Dear Customer, your payment of AED3600.00 on 7/20/2026 for card ending with *876 has been credited. Thank you",
            )
        )
        assertTrue(result is IngestResult.Inserted)
        val parsed = recorder.lastParsed!!
        assertEquals("builtin.en.transfer.card-payment-credit", parsed.matchedRuleName)
        assertEquals(TransactionDirection.CREDIT, parsed.direction)
        assertEquals(TransactionKind.CARD_PAYMENT, kindOf(parsed))
        assertEquals(
            com.xemmy.mmbank.domain.model.SpendingCategory.TRANSFERS,
            parsed.spendingCategoryOverride,
        )
    }

    @Test
    fun `the funding debit side of a card payment is not itself tagged as a transfer`() = runBlocking {
        // Only TransferMatcher (in TransactionRepositoryImpl, once it finds
        // the matching credit) retags this side -- the parser/ingest layer
        // alone can't distinguish it from any other ordinary debit.
        val result = useCase().invoke(
            push(
                "com.adcb.bank",
                "Dear Customer, AED 3600.00 was debited from your account *963. Your available account balance is AED 5529.95",
            )
        )
        assertTrue(result is IngestResult.Inserted)
        val parsed = recorder.lastParsed!!
        assertFalse(parsed.excludeFromStats)
        assertNull(parsed.spendingCategoryOverride)
    }

    @Test
    fun `rule edits take effect without rebuilding the use case`() = runBlocking {
        val uc = useCase()
        val body = "TXN:99.90/EUR"
        assertEquals(IngestResult.NoMatch, uc.invoke(push("com.adcb.bank", body)))

        ruleFlow.value = listOf(
            ParsingRule(
                id = 2,
                name = "Quirky bank",
                pattern = "TXN:(?<amount>\\d+(?:\\.\\d+)?)/(?<currency>[A-Z]{3})",
                direction = TransactionDirection.DEBIT,
            )
        )
        assertTrue(uc.invoke(push("com.adcb.bank", body)) is IngestResult.Inserted)
        assertEquals("EUR", recorder.lastParsed?.currencyCode)
    }

    @Test
    fun `gate1 miss hook fires when rules were tried but none matched and an amount is plausible`() = runBlocking {
        var missed: CapturedMessage? = null
        val result = useCase(onGate1Miss = { missed = it }).invoke(
            push("com.adcb.bank", "AED 42.00 in an unusual new message format we don't recognize")
        )
        assertEquals(IngestResult.NoMatch, result)
        assertEquals("com.adcb.bank", missed?.sender)
    }

    @Test
    fun `a miss with a never-share-your-OTP footer still reaches gate 2`() = runBlocking {
        // The bank's safety footer names an OTP, but no code is in the message: the AI may read it.
        var missed: CapturedMessage? = null
        val result = useCase(onGate1Miss = { missed = it }).invoke(
            push(
                "com.adcb.bank",
                "AED 42.00 in an unusual new message format we don't recognize. Avl bal AED 900.00. " +
                    "Never share your OTP with anyone.",
            )
        )
        assertEquals(IngestResult.NoMatch, result)
        assertEquals("com.adcb.bank", missed?.sender)
    }

    @Test
    fun `a one-time code with a safety footer never reaches gate 2`() = runBlocking {
        var fired = false
        val result = useCase(onGate1Miss = { fired = true }).invoke(
            push("com.adcb.bank", "482913 is your code for AED 250.00 at NOON. Never share your OTP with anyone."),
        )
        assertEquals(IngestResult.NoMatch, result)
        assertFalse(fired)
    }

    @Test
    fun `order confirmation with a long order-id number is not recorded and never reaches gate 2`() = runBlocking {
        // Regression: this used to mis-parse as a credit of the 16-digit
        // order id (see BuiltInRules.AMT). Confirms end-to-end that it's
        // NoMatch, nothing was recorded, and -- since there's no
        // currency-adjacent amount anywhere in the text -- it doesn't even
        // reach Gate 2's AI engine.
        var fired = false
        val result = useCase(onGate1Miss = { fired = true }).invoke(
            push(
                "ASWAT",
                "Great News 🎉 We received your order 7840200018688161! It's being prepared with care " +
                    "and we'll let you know as soon as it's on the way. Thanks for shopping with us!",
            )
        )
        assertEquals(IngestResult.NoMatch, result)
        assertNull(recorder.lastParsed)
        assertFalse(fired)
    }

    @Test
    fun `gate1 miss hook does not fire when no currency-adjacent amount is present`() = runBlocking {
        // A bare digit with no financial shape (AiForwardGate) must never reach
        // Gate 2 -- this is the "Download complete - 26.96 MB" case: it clears
        // the digit gate and has no matching rule, but isn't plausibly a
        // transaction, so it must not be forwarded to the AI engine (online or
        // local).
        var fired = false
        useCase(onGate1Miss = { fired = true }).invoke(
            push("com.adcb.bank", "Something with a number 42 but no known shape")
        )
        assertFalse(fired)
    }

    @Test
    fun `gate1 miss hook does not fire on the digit-free short-circuit`() = runBlocking {
        var fired = false
        useCase(onGate1Miss = { fired = true }).invoke(push("com.adcb.bank", "Your statement is ready"))
        assertFalse(fired)
    }

    @Test
    fun `gate1 miss hook does not fire on the social-app short-circuit`() = runBlocking {
        var fired = false
        useCase(onGate1Miss = { fired = true }).invoke(push("org.telegram.messenger", bankStyleBody))
        assertFalse(fired)
    }

    @Test
    fun `gate1 miss hook does not fire when gate1 matches`() = runBlocking {
        var fired = false
        useCase(onGate1Miss = { fired = true }).invoke(push("com.adcb.bank", bankStyleBody))
        assertFalse(fired)
    }

    // --- the ignore list ---

    @Test
    fun `a message matching an ignored template never reaches the ledger`() = runBlocking {
        val uc = useCase(ignoredSamples = listOf("Your OTP is 483920. Valid for 5 minutes."))
        val result = uc.invoke(push("com.adcb.bank", "Your OTP is 112233. Valid for 9 minutes."))
        assertEquals(IngestResult.Ignored, result)
        assertNull(recorder.lastParsed)
    }

    @Test
    fun `a message containing an ignored keyword never reaches the ledger`() = runBlocking {
        val uc = useCase(ignoredKeywords = listOf("carrefour"))
        assertEquals(IngestResult.Ignored, uc.invoke(push("com.adcb.bank", bankStyleBody)))
        assertNull(recorder.lastParsed)
    }

    @Test
    fun `an ignored keyword in the title alone also mutes the message`() = runBlocking {
        val uc = useCase(ignoredKeywords = listOf("promo"))
        val result = uc.invoke(push("com.adcb.bank", bankStyleBody, title = "Promo"))
        assertEquals(IngestResult.Ignored, result)
    }

    @Test
    fun `an unrelated ignore pattern leaves real transactions alone`() = runBlocking {
        val uc = useCase(ignoredSamples = listOf("Your OTP is 483920. Valid for 5 minutes."))
        assertTrue(uc.invoke(push("com.adcb.bank", bankStyleBody)) is IngestResult.Inserted)
    }

    @Test
    fun `an ignored template does not fire the gate1 AI hook`() = runBlocking {
        // Muting a message means "stop spending anything on this", including
        // the Gate-2 round trip it would otherwise earn.
        var fired = false
        val uc = useCase(
            onGate1Miss = { fired = true },
            ignoredSamples = listOf("Spend AED 500 and get 20% cashback this month, T&C apply"),
        )
        uc.invoke(push("com.adcb.bank", "Spend AED 900 and get 30% cashback this month, T&C apply"))
        assertFalse(fired)
    }

    @Test
    fun `the digit-free short-circuit still wins over the ignore check`() = runBlocking {
        // Ordering matters for battery: a digit-free message is already leaving
        // as NoMatch, so it must never pay for a fingerprint pass.
        val uc = useCase(ignoredSamples = listOf("Your statement is ready"))
        assertEquals(IngestResult.NoMatch, uc.invoke(push("com.adcb.bank", "Your statement is ready")))
    }

    @Test
    fun `forwardOnMiss false suppresses the gate1 AI hand-off`() = runBlocking {
        // What the paste importer passes: a deliberate batch must not drain
        // the day's AI budget behind the user's back.
        var fired = false
        val uc = useCase(onGate1Miss = { fired = true })
        val result = uc.invoke(
            push("com.adcb.bank", "Some AED 42.00 shaped text no rule matches"),
            forwardOnMiss = false,
        )
        assertEquals(IngestResult.NoMatch, result)
        assertFalse(fired)
    }

    @Test
    fun `forwardOnMiss defaults to true so live capture still reaches gate2`() = runBlocking {
        var fired = false
        val uc = useCase(onGate1Miss = { fired = true })
        uc.invoke(push("com.adcb.bank", "Some AED 42.00 shaped text no rule matches"))
        assertTrue(fired)
    }

    @Test
    fun `an empty ignore list changes nothing`() = runBlocking {
        assertTrue(useCase(ignoredSamples = emptyList()).invoke(push("com.adcb.bank", bankStyleBody)) is IngestResult.Inserted)
    }

    /** The kind the repository will give [parsed] (see TransactionRepositoryImpl.recordParsed). */
    private fun kindOf(parsed: com.xemmy.mmbank.domain.model.ParsedTransaction): TransactionKind =
        TransactionKindDetector.detect(
            TransactionKindDetector.Input(
                direction = parsed.direction,
                matchedRuleName = parsed.matchedRuleName,
                merchant = parsed.merchant,
                category = parsed.category,
                ruleKind = parsed.kindOverride,
            ),
        )

    @Test
    fun `one-time codes and declined payments never reach gate 2`() = runBlocking {
        var fired = false
        val uc = useCase(onGate1Miss = { fired = true })
        listOf(
            "Your OTP for purchase of AED 250.00 at NOON.COM is 482913. Do not share.",
            "رمز التحقق لعملية شراء بقيمة 250 درهم هو 482913",
            "Your purchase of AED 50.00 at SHOP was declined",
        ).forEach { assertEquals(it, IngestResult.NoMatch, uc.invoke(push("com.adcb.bank", it))) }
        assertNull(recorder.lastParsed)
        assertFalse(fired)
    }

    @Test
    fun `a one-time code named only in the title is not handed to gate 2`() = runBlocking {
        var fired = false
        val uc = useCase(onGate1Miss = { fired = true })
        uc.invoke(push("com.adcb.bank", "482913 for AED 250.00 at NOON", title = "Your OTP"))
        assertFalse(fired)
    }
}

package com.xemmy.mmbank.ui.screens.transactions

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import com.xemmy.mmbank.ui.util.offMain
import com.xemmy.mmbank.ui.util.UndoEvent
import com.xemmy.mmbank.domain.model.Currencies
import com.xemmy.mmbank.domain.account.NetWorthScope
import com.xemmy.mmbank.domain.ledger.OwnMove
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import com.xemmy.mmbank.ui.screens.review.shopTypeLabel
import com.xemmy.mmbank.ui.util.awaitReady
import com.xemmy.mmbank.ui.util.kept
import java.time.LocalDate
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xemmy.mmbank.domain.people.PersonLists
import com.xemmy.mmbank.domain.categorize.DirectoryConfidence
import com.xemmy.mmbank.domain.categorize.MerchantDirectoryMatcher
import com.xemmy.mmbank.domain.categorize.MerchantTypeRules
import com.xemmy.mmbank.domain.advice.SpendKindResolver
import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.domain.paylater.PayLaterMatchLine
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.filter.AccountFilter
import com.xemmy.mmbank.domain.filter.ActivityDrillDown
import com.xemmy.mmbank.domain.filter.ActivityFilters
import com.xemmy.mmbank.domain.filter.AnalyticsStatusFilter
import com.xemmy.mmbank.domain.filter.DateRangeFilter
import com.xemmy.mmbank.domain.filter.DateWindow
import com.xemmy.mmbank.domain.filter.PersonFilter
import com.xemmy.mmbank.domain.filter.TransactionFilterEngine
import com.xemmy.mmbank.domain.intelligence.SpendAnomalyDetector
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.BankNames
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.CategoryMigrationMapping
import com.xemmy.mmbank.domain.model.ExchangeRate
import com.xemmy.mmbank.domain.model.SpendingCategory
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.ledger.TransferLegs
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.ai.AiResponseParser
import com.xemmy.mmbank.domain.ai.AiTransactionPrompt
import com.xemmy.mmbank.domain.parser.GenericExtractors
import com.xemmy.mmbank.domain.paylater.PayLaterAttribution
import com.xemmy.mmbank.domain.usecase.BulkTransactionPatch
import com.xemmy.mmbank.domain.usecase.FieldUpdate
import com.xemmy.mmbank.ui.util.CurrencyMath
import com.xemmy.mmbank.ui.util.recoverAndRetry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.getAndUpdate
import com.xemmy.mmbank.domain.usecase.QuickEdit
import com.xemmy.mmbank.domain.usecase.QuickEdits
import com.xemmy.mmbank.domain.usecase.QuickField
import com.xemmy.mmbank.domain.usecase.QuickLesson
import com.xemmy.mmbank.domain.usecase.QuickValue
import com.xemmy.mmbank.ui.util.eachDay
import com.xemmy.mmbank.ui.util.toLocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext


/** Shown as the "rule" on hand-entered rows so they read clearly in the list. */
const val MANUAL_ENTRY_LABEL = "Manual entry"

data class TransactionsUiState(
    val transactions: List<Transaction> = emptyList(),
    /** The same rows by calendar day, newest day first, for the feed's sections. */
    val days: Map<LocalDate, List<Transaction>> = emptyMap(),
    /** The other side of each linked move that [days] shows as one line, by the shown row's id. */
    val arrivals: Map<Long, Transaction> = emptyMap(),
    val accounts: List<Account> = emptyList(),
    val senderLabels: Map<String, String> = emptyMap(),
    /** The filters these rows answer; [TransactionsViewModel.filters] can already be a letter ahead. */
    val filters: ActivityFilters = ActivityFilters(),
    /** Every person seen so far, for the quick-assign menu. */
    val knownPersons: List<String> = emptyList(),
    /** People offered when *assigning* a person: [knownPersons] minus those marked inactive (see [PersonLists]). */
    val assignablePersons: List<String> = emptyList(),
    /** True when the filter (not an empty ledger) hid everything. */
    val hasAnyTransactions: Boolean = false,
    /** The user's default currency; no default value, so a placeholder state can't pass off a wrong one. */
    val defaultCurrency: String,
    /** True once a long-press has entered multi-select bulk-edit mode. */
    val isInBulkMode: Boolean = false,
    /** Ids currently checked while in bulk mode. */
    val selectedTransactionIds: Set<Long> = emptySet(),
    /** Dynamic categories, for the row/bulk-bar category chip and picker. */
    val categories: List<Category> = emptyList(),
    /** False until the first read of the ledger, so the screen doesn't say "no payments" while it loads. */
    val loaded: Boolean = false,
)

/** Bulk-mode selection is UI-only state, layered onto the Room-backed pipeline below. */
private data class BulkModeState(
    val isInBulkMode: Boolean = false,
    val selectedIds: Set<Long> = emptySet(),
) : java.io.Serializable

/** Adds or removes [id] from [current] — the pure toggle behind bulk-mode row taps. */
internal fun toggleSelection(current: Set<Long>, id: Long): Set<Long> =
    if (id in current) current - id else current + id

/** Editor field values extracted by the local AI from a pasted message. */
data class AiEditorFill(
    val amount: java.math.BigDecimal,
    val currency: String,
    val merchant: String?,
    val direction: TransactionDirection,
)

/**
 * [TransactionsViewModel.spendSummaryState]: the currently filtered feed's
 * total spend, total received and net (Time/Type/Account chips plus any
 * secondary filter — see [TransactionsUiState.transactions]), and how much
 * of the monthly budget
 * ([com.xemmy.mmbank.data.prefs.PersonalPreferences.monthlySpendBudget]) this
 * calendar month's spending has used. See [HeroSpendSummaryCard].
 */
internal data class SpendSummaryState(
    val totalSpent: Double = 0.0,
    val totalReceived: Double = 0.0,
    /** [totalReceived] minus [totalSpent] for the currently filtered feed; can be negative. */
    val netAmount: Double = 0.0,
    val currencyCode: String = "USD",
    /** Monthly budget threshold from Settings; <= 0 means none is set. */
    val budgetAmount: Double = 0.0,
    val hasBudget: Boolean = false,
    /** Net spend of this calendar month, whatever the feed is filtered to: what the budget is compared with. */
    val monthSpent: Double = 0.0,
    /** 0 when [hasBudget] is false. Can exceed 100 when over budget. */
    val budgetConsumedPercent: Double = 0.0,
    /**
     * Net spend under the same filters over [comparedWith]'s days; null when the date filter is
     * unbounded ("All").
     */
    val previousSpent: Double? = null,
    /** The earlier days [previousSpent] adds up. */
    val comparedWith: ComparisonPeriod? = null,
)

/**
 * Sums the DEBIT and CREDIT amounts of every already-filtered [transactions]
 * row into [baseCurrency] using the latest Forex [rates] — the same FX
 * handling as [com.xemmy.mmbank.ui.screens.dashboard.computeDashboardStats].
 * A row whose currency has no rate to [baseCurrency] is skipped, same as the
 * Dashboard. Pure and top-level so it's JVM-testable off the main thread.
 */
internal fun computeSpendSummary(
    transactions: List<Transaction>,
    rates: List<ExchangeRate>,
    baseCurrency: String,
    monthlyBudget: Double,
    /** The same filters applied to [comparedWith]'s days; null when unbounded. */
    previousTransactions: List<Transaction>? = null,
    comparedWith: ComparisonPeriod? = null,
    /**
     * This calendar month's rows, unfiltered. The budget is a monthly figure: comparing it with
     * the feed's own total read "756% of budget" on the default all-time view.
     */
    monthTransactions: List<Transaction> = transactions,
): SpendSummaryState {
    val ratesFromBase = rates
        .filter { it.baseCode.equals(baseCurrency, ignoreCase = true) }
        .associate { it.quoteCode.uppercase() to it.rate.toDouble() }
    // The same definition every other total uses (see LedgerMath): this card
    // used to sum raw debits/credits, so card payments, transfers and balance
    // corrections inflated Spent/Received here and nowhere else.
    fun inBase(tx: Transaction) = CurrencyMath.toBase(tx.amount.toDouble(), tx.currencyCode, baseCurrency, ratesFromBase)
    val totalSpent = LedgerMath.netSpend(transactions, value = ::inBase)
    val totalReceived = LedgerMath.income(transactions, value = ::inBase)
    val monthSpent = LedgerMath.netSpend(monthTransactions, value = ::inBase)
    val hasBudget = monthlyBudget > 0.0
    return SpendSummaryState(
        totalSpent = totalSpent,
        totalReceived = totalReceived,
        netAmount = totalReceived - totalSpent,
        currencyCode = baseCurrency,
        budgetAmount = monthlyBudget,
        hasBudget = hasBudget,
        monthSpent = monthSpent,
        budgetConsumedPercent = if (hasBudget) (monthSpent / monthlyBudget * 100.0).coerceAtLeast(0.0) else 0.0,
        previousSpent = previousTransactions?.let { LedgerMath.netSpend(it, value = ::inBase) },
        comparedWith = comparedWith,
    )
}

/** The rows of the calendar month [today] falls in, up to its last day. */
internal fun rowsOfMonth(
    transactions: List<Transaction>,
    today: LocalDate,
    zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
): List<Transaction> {
    val month = java.time.YearMonth.from(today)
    val millis = DateWindow(month.atDay(1), month.atEndOfMonth()).millis(zone)
    return transactions.filter { it.timestampMillis in millis }
}

/** The lists the payment detail sheet's pickers offer ([TransactionsViewModel.detailContext]). */
data class DetailSheetContext(
    val categories: List<Category> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val senderLabels: Map<String, String> = emptyMap(),
    val people: List<String> = emptyList(),
    val defaultCurrency: String,
)

class TransactionsViewModel(savedState: SavedStateHandle, private val container: AppContainer) : ViewModel() {

    private val _filters = savedState.kept("filters", ActivityFilters())

    /**
     * What the user has set, at once. The search box and the chips read this: the rows are found in
     * the background, and a text field fed from them would lose letters.
     */
    val filters: StateFlow<ActivityFilters> = _filters
    private val bulkMode = savedState.kept("ticked", BulkModeState())

    /** The feed under the filters, before multi-select: ticking a row must not go over the ledger again. */
    private val feed: StateFlow<TransactionsUiState> = combine(
        container.transactionRepository.observeTransactions().eachDay(container.today),
        container.accountRepository.observeActive(),
        container.senderLabelRepository.observeLabels(),
        _filters,
        // Categories and label links ride together so this stays within combine's five typed slots.
        combine(container.categoryRepository.observeAll(), container.labelRepository.observeLinks()) { c, l -> c to l },
    ) { transactions, accounts, senderLabels, f, categoriesAndLinks ->
        val (categories, labelLinks) = categoriesAndLinks
        val labelsByTx = com.xemmy.mmbank.domain.label.LabelRules.byTransaction(labelLinks)
        // All predicate logic lives in the pure-Kotlin engine so it's JVM-testable.
        val visible = TransactionFilterEngine.filter(
            transactions = transactions,
            filters = f,
            accounts = accounts,
            bankNameOf = { sender -> bankNameFor(sender, senderLabels) },
            labelsOf = { id -> labelsByTx[id].orEmpty() },
        )
        // The menu is fed ONLY by the saved list (Settings > Preferences >
        // People) so removing a person there really removes it here. Names
        // dedupe case-insensitively to avoid "Ahmed" vs "ahmed" doubles.
        val persons = PersonLists.filterable(container.shownPreferences.persons, container.shownPreferences.defaultPerson)
        // Assignment menus leave out people marked inactive in Settings; the filter above keeps everyone.
        val assignable = PersonLists.assignable(
            container.shownPreferences.persons,
            container.shownPreferences.inactivePersons,
            container.shownPreferences.defaultPerson,
        )
        val moves = foldMoves(visible)
        TransactionsUiState(
            transactions = visible,
            days = moves.rows.groupBy { it.timestampMillis.toLocalDate() },
            arrivals = moves.arrivals,
            accounts = accounts,
            senderLabels = senderLabels,
            filters = f,
            knownPersons = persons,
            assignablePersons = assignable,
            hasAnyTransactions = transactions.isNotEmpty(),
            defaultCurrency = container.preferences.defaultCurrency,
            categories = categories,
            loaded = true,
        )
    }.flowOn(Dispatchers.Default).recoverAndRetry("TransactionsViewModel", container) {
        TransactionsUiState(defaultCurrency = container.preferences.defaultCurrency)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        TransactionsUiState(defaultCurrency = container.preferences.defaultCurrency),
    )

    val uiState: StateFlow<TransactionsUiState> = feed.combine(bulkMode) { base, bulk ->
        base.copy(isInBulkMode = bulk.isInBulkMode, selectedTransactionIds = bulk.selectedIds)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        TransactionsUiState(defaultCurrency = container.preferences.defaultCurrency),
    )

    /**
     * Premium hero card's total spend + budget consumption for the currently
     * filtered feed (see [computeSpendSummary]). Riding [feed] means it
     * reflects every active filter, not just Time/Type/Account.
     */
    internal val spendSummaryState: StateFlow<SpendSummaryState> = combine(
        feed,
        container.ratesRepository.observeRates(),
        container.transactionRepository.observeTransactions().eachDay(container.today),
        container.labelRepository.observeLinks(),
        container.monthlySpendBudget,
    ) { state, rates, all, labelLinks, monthlyBudget ->
        // A bounded date filter is compared with earlier days under the same filters.
        val today = java.time.LocalDate.now()
        val window = TransactionFilterEngine.resolveDateWindow(
            state.filters.dateRange,
            TransactionFilterEngine.activeAccount(state.filters.account, state.accounts),
            today,
        )
        val comparedWith = comparisonPeriod(state.filters.dateRange, window, today)
        val labelsByTx = com.xemmy.mmbank.domain.label.LabelRules.byTransaction(labelLinks)
        val previousRows = comparedWith?.window?.let { p ->
            TransactionFilterEngine.filter(
                transactions = all,
                filters = state.filters.copy(dateRange = DateRangeFilter.Custom(p.start, p.end)),
                accounts = state.accounts,
                bankNameOf = { sender -> bankNameFor(sender, state.senderLabels) },
                // The same label filter as the feed: without it every earlier row failed the
                // label test and the "vs the days before" comparison vanished.
                labelsOf = { id -> labelsByTx[id].orEmpty() },
            )
        }
        computeSpendSummary(
            transactions = state.transactions,
            rates = rates,
            baseCurrency = container.preferences.defaultCurrency,
            monthlyBudget = monthlyBudget,
            previousTransactions = previousRows,
            comparedWith = comparedWith,
            monthTransactions = rowsOfMonth(all, today),
        )
    }.flowOn(Dispatchers.Default)
        .recoverAndRetry("TransactionsViewModel.spendSummary", container) {
        SpendSummaryState()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpendSummaryState())

    /**
     * What the payment detail sheet needs (0.181.0): the lists its pickers offer, without the
     * Activity feed's filtering, so Home and Search can host the sheet cheaply.
     */
    val detailContext: StateFlow<DetailSheetContext> = combine(
        container.categoryRepository.observeAll(),
        container.accountRepository.observeActive(),
        container.senderLabelRepository.observeLabels(),
    ) { categories, accounts, senderLabels ->
        DetailSheetContext(
            categories = categories,
            accounts = accounts,
            senderLabels = senderLabels,
            people = PersonLists.assignable(
                container.shownPreferences.persons,
                container.shownPreferences.inactivePersons,
                container.shownPreferences.defaultPerson,
            ),
            defaultCurrency = container.preferences.defaultCurrency,
        )
    }.recoverAndRetry("TransactionsViewModel.detailContext", container) {
        DetailSheetContext(defaultCurrency = container.preferences.defaultCurrency)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        DetailSheetContext(defaultCurrency = container.preferences.defaultCurrency),
    )

    val hideBalances: StateFlow<Boolean> = container.hideBalances

    /** Currency a new manual entry starts with; read directly, as the form opens before [uiState] has loaded. */
    val defaultCurrency: String get() = container.preferences.defaultCurrency

    /** Per-day totals of exactly the rows the filtered feed shows, in the base currency (Activity's day headers). */
    val dayTotals: StateFlow<Map<java.time.LocalDate, com.xemmy.mmbank.domain.report.DayTotal>> = combine(
        feed,
        container.ratesRepository.observeRates(),
    ) { state, rates ->
        val base = container.preferences.defaultCurrency
        val ratesFromBase = rates
            .filter { it.baseCode.equals(base, ignoreCase = true) }
            .associate { it.quoteCode.uppercase() to it.rate.toDouble() }
        com.xemmy.mmbank.domain.report.DayTotals.byDay(state.transactions, java.time.ZoneId.systemDefault()) { tx ->
            CurrencyMath.toBase(tx.amount.toDouble(), tx.currencyCode, base, ratesFromBase)
        }
    }.flowOn(Dispatchers.Default)
        .recoverAndRetry("TransactionsViewModel.dayTotals", container) { emptyMap() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** How many real transactions still need a dynamic category -- drives the Uncategorized queue entry point. */
    val uncategorizedCount: StateFlow<Int> = container.transactionRepository.observeUncategorizedCount()
        .recoverAndRetry("TransactionsViewModel.uncategorizedCount", container) { 0 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Every label, and which transactions carry them (the editor's chips and the Activity label filter). */
    val labels: StateFlow<List<com.xemmy.mmbank.domain.model.Label>> = container.labelRepository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val labelLinks: StateFlow<List<com.xemmy.mmbank.domain.label.LabelLink>> = container.labelRepository.observeLinks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _exportStatus = MutableStateFlow<String?>(null)

    /** One-shot result line ("Exported 42 transactions") for the screen to show, then [clearExportStatus]. */
    val exportStatus: StateFlow<String?> = _exportStatus

    fun clearExportStatus() {
        _exportStatus.value = null
    }

    /** The format last chosen in the export dialog. */
    val lastExportFormat: com.xemmy.mmbank.domain.export.ExportFormat
        get() = com.xemmy.mmbank.domain.export.ExportFormat.fromStored(container.preferences.activityExportFormat)

    /** Suggested file name for the save dialog. */
    fun exportFileName(format: com.xemmy.mmbank.domain.export.ExportFormat): String =
        format.fileName(
            java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")),
        )

    /**
     * Writes what Activity shows (every active filter applied, same order) -- or, with
     * [selectedOnly], just the rows ticked in bulk mode -- in [format]. [writeText] runs on IO and
     * streams the text to the file the user picked.
     */
    fun exportTransactions(
        format: com.xemmy.mmbank.domain.export.ExportFormat,
        selectedOnly: Boolean,
        writeText: suspend (String) -> Unit,
    ) {
        val started = container.pageWork.start("TransactionsViewModel.exportTransactions", viewModelScope, { _exportStatus.value = it }, failed = container::exportFailed) {
            // The page may have come back only now: Android can close the app while a file is chosen.
            val state = uiState.awaitReady { it.loaded && it.filters == filters.value } ?: uiState.value
            val source = if (selectedOnly) {
                state.transactions.filter { it.id in state.selectedTransactionIds }
            } else {
                state.transactions
            }
            if (source.isEmpty()) return@start container.say("vm_nothing_to_export", "Nothing to export")
            container.preferences.activityExportFormat = format.name
            val accounts = container.accountRepository.observeActive().first() +
                container.accountRepository.observeArchived().first()
            val accountNames = accounts.associate { it.id to it.name }
            val categories = container.categoryRepository.observeAll().first()
            val labelList = container.labelRepository.observeAll().first()
            val links = container.labelRepository.observeLinks().first()
            val rates = container.ratesRepository.observeRates().first()
            val base = container.preferences.defaultCurrency
            val ratesFromBase = rates
                .filter { it.baseCode.equals(base, ignoreCase = true) }
                .associate { it.quoteCode.uppercase() to it.rate.toDouble() }
            val labelNames = labelList.associate { it.id to it.name }
            val tagsByTx = com.xemmy.mmbank.domain.label.LabelRules.byTransaction(links)
                .mapValues { (_, ids) -> ids.mapNotNull(labelNames::get).sorted() }
            val summary = if (selectedOnly) {
                "Selected ${source.size} transaction${if (source.size == 1) "" else "s"}"
            } else {
                com.xemmy.mmbank.domain.export.ActivityFilterSummary.describe(
                    filters = state.filters,
                    accountNames = accountNames,
                    categoryNames = categories.associate { it.id to it.name },
                    labelNames = labelNames,
                )
            }
            val text = withContext(Dispatchers.Default) {
                val rows = com.xemmy.mmbank.domain.export.ExportRows.build(
                    transactions = source,
                    accountNames = accountNames,
                    categories = categories,
                    tagNamesByTransaction = tagsByTx,
                    toBase = { amount, currency ->
                        CurrencyMath.toBase(amount.toDouble(), currency, base, ratesFromBase)
                            ?.takeIf { it.isFinite() }
                            ?.let {
                                java.math.BigDecimal.valueOf(it)
                                    .setScale(com.xemmy.mmbank.ui.util.fractionDigitsFor(base), java.math.RoundingMode.HALF_UP)
                            }
                    },
                )
                when (format) {
                    com.xemmy.mmbank.domain.export.ExportFormat.CSV ->
                        com.xemmy.mmbank.domain.export.TransactionCsvFormatter.format(rows)
                    com.xemmy.mmbank.domain.export.ExportFormat.JSON ->
                        com.xemmy.mmbank.domain.export.TransactionJsonFormatter.format(
                            rows = rows,
                            baseCurrency = base,
                            filterSummary = summary,
                            exportedAtMillis = System.currentTimeMillis(),
                        )
                }
            }
            withContext(Dispatchers.IO) { writeText(text) }
            container.counted("exported_as", source.size, "Exported %1\$d transaction as %2\$s", "Exported %1\$d transactions as %2\$s", source.size, format.label)
        }
        if (!started) _exportStatus.value = container.stillBusy()
    }

    /** One saved bill by id, for "Log payment" prefill; null when it is gone. */
    suspend fun loadBill(id: Long): com.xemmy.mmbank.domain.model.Bill? =
        container.billRepository.observeAll().first().firstOrNull { it.id == id }

    /** Saves the reminder a repeating transaction creates (see RepeatPlanner). */
    suspend fun createRepeatBill(bill: com.xemmy.mmbank.domain.model.Bill) {
        container.userAction("TransactionsViewModel.createRepeatBill") { container.billRepository.save(bill) }.await()
    }

    /** Advances (or removes) a bill whose payment was just logged from the transaction page. */
    suspend fun markBillPaid(id: Long, paidAtMillis: Long) {
        container.userAction("TransactionsViewModel.markBillPaid") { container.billRepository.markPaid(id, paidAtMillis) }.await()
    }

    /** The label ids one saved transaction carries, read once for the editor. */
    suspend fun labelIdsOf(transactionId: Long): Set<Long> =
        container.labelRepository.observeLinks().first().filter { it.transactionId == transactionId }.map { it.labelId }.toSet()

    /** Creates (or finds) a label by name for the editor's "+ New label". */
    suspend fun createLabel(name: String): com.xemmy.mmbank.domain.model.Label? =
        container.userAction("TransactionsViewModel.createLabel") { container.labelRepository.create(name) }.await().getOrNull()

    /** One saved row by id, for the full-screen editor; null when it no longer exists. */
    suspend fun loadTransaction(id: Long): Transaction? = container.transactionRepository.observeTransaction(id).first()

    /** The saved row as it changes (null once deleted): the detail sheet shows edits made from it. */
    fun observeTransaction(id: Long): kotlinx.coroutines.flow.Flow<Transaction?> =
        container.transactionRepository.observeTransaction(id)

    /** The account a new manual entry starts on ([com.xemmy.mmbank.domain.account.DefaultAccount]). */
    suspend fun defaultAccountId(): Long? = runCatching {
        com.xemmy.mmbank.domain.account.DefaultAccount.pick(
            container.shownPreferences.lastManualAccountId,
            container.accountRepository.observeActive().first(),
        )
    }.getOrNull()

    /** Manual "Parse with AI" is offered only when the feature is on + a valid loopback endpoint is set. */
    val aiParsingConfigured: Boolean get() = container.localAiManager.isConfigured()

    /**
     * Runs the local (loopback-only) AI over a pasted message and maps the
     * result to editor fields. Returns null when the feature is off/unreachable
     * or the text isn't a transaction — the caller then leaves the form as-is.
     * Direction (absent from the AI's JSON keyset) is inferred with the same
     * shared parser vocabulary the self-healing path uses.
     */
    suspend fun parseWithAi(raw: String): AiEditorFill? {
        if (raw.isBlank()) return null
        val engine = container.localAiManager.engine()
        if (!engine.isReady) return null
        val generated = engine.generate(AiTransactionPrompt.build(raw)).getOrNull() ?: return null
        val parsed = AiResponseParser.parse(generated, container.preferences.defaultCurrency) ?: return null
        if (!parsed.transactionIntent) return null
        val amount = parsed.amount ?: return null
        val currency = parsed.currency ?: return null
        val direction = GenericExtractors.detectDirectionOverride(raw) ?: TransactionDirection.DEBIT
        return AiEditorFill(amount, currency, parsed.merchant, direction)
    }

    fun setDateRange(range: DateRangeFilter) { _filters.value = filters.value.copy(dateRange = range) }
    fun setQuery(query: String) { _filters.value = filters.value.copy(query = query) }
    fun setDirectionFilter(direction: TransactionDirection?) {
        _filters.value = filters.value.copy(direction = direction)
    }
    fun setAccountFilter(account: AccountFilter) { _filters.value = filters.value.copy(account = account) }
    fun setPersonFilter(person: PersonFilter) { _filters.value = filters.value.copy(person = person) }
    fun setTriageOnly(enabled: Boolean) { _filters.value = filters.value.copy(triageOnly = enabled) }
    fun setAmountRange(min: java.math.BigDecimal?, max: java.math.BigDecimal?) {
        _filters.value = filters.value.copy(minAmount = min, maxAmount = max)
    }
    fun setSourceFilter(source: TransactionSource?) { _filters.value = filters.value.copy(source = source) }
    fun setKindFilter(kind: TransactionKind?) {
        _filters.value = filters.value.copy(kind = kind)
    }

    /** Toggles one label in the Activity label filter; clearing the last one removes the filter. */
    fun toggleLabelFilter(labelId: Long) {
        val current = filters.value.labelIds.orEmpty()
        val next = if (labelId in current) current - labelId else current + labelId
        _filters.value = filters.value.copy(labelIds = next.ifEmpty { null })
    }

    fun setAnalyticsStatus(status: AnalyticsStatusFilter?) {
        _filters.value = filters.value.copy(analyticsStatus = status)
    }

    /**
     * Whether [tx] is far above its merchant's usual (null when not, or when
     * there's too little history). One indexed merchant query.
     */
    suspend fun anomalyFor(tx: Transaction): SpendAnomalyDetector.Anomaly? {
        val merchant = tx.merchant?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching {
            SpendAnomalyDetector.evaluate(tx, container.transactionRepository.spendHistoryForMerchant(merchant))
        }.getOrNull()
    }

    /**
     * The detail sheet's "Always file cafe shops under Coffee" button for [tx]: only for a spending
     * row in a real category whose shop the shop list knows (not a low-confidence guess), and not
     * when that rule already exists. Null otherwise.
     */
    fun typeRuleOfferFor(tx: Transaction, categories: List<Category>): MerchantTypeRules.DetailOffer? {
        if (!LedgerMath.isSpend(tx)) return null
        val category = categories.firstOrNull { it.id == tx.categoryId } ?: return null
        if (SpendKindResolver.isUncategorizedBucket(category)) return null
        val type = MerchantDirectoryMatcher.match(tx.merchant, tx.rawMessage)
            ?.takeIf { it.confidence != DirectoryConfidence.LOW }?.type
        return MerchantTypeRules.detailOffer(type, category.id, category.name, container.shownPreferences.merchantTypeRules, container.say) {
            shopTypeLabel(it, container.say)
        }
    }

    /** The detail sheet's "Matched to …" line: the Pay Later payment this row settled, or the plan it was split into. */
    suspend fun payLaterLineFor(tx: Transaction): String? = runCatching {
        PayLaterMatchLine.forTransaction(
            tx.id,
            container.payLaterRepository.observePlans().first(),
            container.payLaterRepository.observeInstallments().first(),
            container.say,
        )
    }.getOrNull()

    /** Saves the rule from [typeRuleOfferFor]; payments captured from now on follow it. Nothing is refiled. */
    fun fileTypeAlways(offer: MerchantTypeRules.DetailOffer) {
        val prefs = container.shownPreferences
        prefs.merchantTypeRules = MerchantTypeRules.withRule(prefs.merchantTypeRules, offer.type, offer.categoryId)
        prefs.merchantTypeCorrections = MerchantTypeRules.clearCorrections(prefs.merchantTypeCorrections, offer.type)
    }

    /** Category drill-down filter; null clears it. There's no picker -- it arrives via [applyDrillDown]. */
    fun setCategoryFilter(categoryIds: Set<Long>?) {
        _filters.value = filters.value.copy(categoryIds = categoryIds)
    }

    /**
     * Replaces every filter with exactly [drill] (e.g. a Copilot answer's
     * "See transactions"), so filters left over from earlier don't silently
     * narrow what the answer was about.
     */
    fun applyDrillDown(drill: ActivityDrillDown) {
        _filters.value = drill.applyTo(ActivityFilters())
    }
    fun clearFilters() { _filters.value = ActivityFilters() }

    fun enterBulkMode(initialId: Long) {
        bulkMode.value = BulkModeState(isInBulkMode = true, selectedIds = setOf(initialId))
    }

    fun exitBulkMode() { bulkMode.value = BulkModeState() }

    fun toggleSelected(transactionId: Long) {
        bulkMode.value = bulkMode.value.let { it.copy(selectedIds = toggleSelection(it.selectedIds, transactionId)) }
    }

    fun selectAll(ids: List<Long>) {
        bulkMode.value = bulkMode.value.copy(selectedIds = ids.toSet())
    }

    fun bulkSetCategoryId(categoryId: Long?) = safeWrite("bulkSetCategoryId") {
        container.bulkUpdateTransactions(
            bulkMode.value.selectedIds.toList(),
            BulkTransactionPatch(categoryId = FieldUpdate.Set(categoryId)),
        )
        bulkMode.value = BulkModeState()
    }

    fun bulkCreateAndAssignCategory(
        name: String,
        colorHex: String,
        icon: String,
        monthlyCap: java.math.BigDecimal?,
        parentCategoryId: Long?,
    ) = safeWrite("bulkCreateAndAssignCategory") {
        val categoryId = container.categoryRepository.save(
            Category(
                name = name,
                icon = icon,
                colorHex = colorHex,
                isCustom = true,
                monthlyCap = monthlyCap,
                parentCategoryId = parentCategoryId,
            )
        )
        container.bulkUpdateTransactions(
            bulkMode.value.selectedIds.toList(),
            BulkTransactionPatch(categoryId = FieldUpdate.Set(categoryId)),
        )
        bulkMode.value = BulkModeState()
    }

    fun bulkSetExcludeFromStats(excluded: Boolean) = safeWrite("bulkSetExcludeFromStats") {
        container.bulkUpdateTransactions(bulkMode.value.selectedIds.toList(), BulkTransactionPatch(excludeFromStats = excluded))
        bulkMode.value = BulkModeState()
    }

    fun bulkAssignAccount(accountId: Long?) = safeWrite("bulkAssignAccount") {
        container.bulkUpdateTransactions(bulkMode.value.selectedIds.toList(), BulkTransactionPatch(accountId = FieldUpdate.Set(accountId)))
        bulkMode.value = BulkModeState()
    }

    /** "Before I started tracking": the selected rows that are in no account stop being reported as unassigned. */
    fun bulkSetHistoryOnly() = safeWrite("bulkSetHistoryOnly") {
        container.transactionRepository.setHistoryOnly(bulkMode.value.selectedIds.toList(), true)
        bulkMode.value = BulkModeState()
    }

    fun setHistoryOnly(transaction: Transaction, historyOnly: Boolean) = safeWrite("setHistoryOnly") {
        container.transactionRepository.setHistoryOnly(listOf(transaction.id), historyOnly)
    }

    fun bulkSetPerson(person: String?) = safeWrite("bulkSetPerson") {
        container.bulkUpdateTransactions(bulkMode.value.selectedIds.toList(), BulkTransactionPatch(person = FieldUpdate.Set(person)))
        bulkMode.value = BulkModeState()
    }

    fun bulkDelete() = safeWrite("bulkDelete") {
        container.bulkUpdateTransactions.delete(bulkMode.value.selectedIds.toList())
        bulkMode.value = BulkModeState()
    }

    /** The full-screen editor awaits the outcome: it closes only once the write worked. */
    private fun safeWrite(what: String, block: suspend () -> Unit) = container.userAction("TransactionsViewModel.$what", block)

    /**
     * Files one transaction under an account, and remembers that this merchant
     * belongs there.
     *
     * Before this, assigning an account taught the app nothing: a merchant
     * whose messages carry no card number the app can match stayed unassigned
     * forever, however many times you fixed it -- and an unassigned transaction
     * sits in no balance at all.
     *
     * Clearing the account ([accountId] null) deliberately teaches nothing:
     * "not this one" is not a rule. Bulk assignment does not learn either -- a
     * multi-select spanning several merchants is the worst possible thing to
     * infer one rule from.
     *
     * The rule is reversible from the merchant's own screen ("Forget"), which
     * matters more here than for categories: a wrong account silently moves
     * money between balances.
     */
    fun assignAccount(transaction: Transaction, accountId: Long?) =
        safeWrite("assignAccount") {
            container.transactionRepository.assignAccount(transaction.id, accountId)
            if (accountId != null) {
                transaction.merchant?.takeIf { it.isNotBlank() }?.let {
                    container.merchantAccountRepository.learnMapping(it, accountId)
                }
            }
        }

    fun setPerson(transactionId: Long, person: String?) =
        safeWrite("setPerson") {
            // A newly typed name joins the saved list so it's reusable and exported.
            person?.let(container.shownPreferences::addPerson)
            container.transactionRepository.setPerson(transactionId, person)
            // A Pay Later split is one purchase: its other rows follow.
            container.payLaterRepository.refileSplitOf(transactionId, categoryChanged = false, personChanged = true)
        }

    /** Swipe-to-flag: quick toggle of the analytics-exclusion flag without opening the edit dialog. */
    fun toggleExcludeFromStats(transaction: Transaction) =
        safeWrite("toggleExcludeFromStats") {
            container.transactionRepository.update(transaction.copy(excludeFromStats = !transaction.excludeFromStats))
        }

    /**
     * Picks a category for one transaction from the Activity feed, and -- this
     * is the part that used to be missing -- remembers it.
     *
     * The Review queue (`ReviewViewModel.learnCategory`), the Uncategorized
     * queue and the Merchant screen all already taught the app from a
     * correction. This path, the one people actually use day to day, only set
     * the row and forgot, so the same merchant arrived uncategorized forever.
     *
     * [CategoryRepository.learnMapping] backfills only rows whose category is
     * still unset, so a category picked deliberately somewhere else is never
     * overwritten by this.
     *
     * Bulk mode deliberately does NOT call this: a multi-select spanning
     * several merchants is the worst possible thing to learn one rule from.
     */
    fun setCategoryId(transaction: Transaction, categoryId: Long?) =
        safeWrite("setCategoryId") {
            container.transactionRepository.setCategory(transaction.id, categoryId)
            learnCategory(transaction, categoryId, refileSplit(transaction))
        }

    fun createAndAssignCategory(
        transaction: Transaction,
        name: String,
        colorHex: String,
        icon: String,
        monthlyCap: java.math.BigDecimal?,
        parentCategoryId: Long?,
    ) = safeWrite("createAndAssignCategory") {
        val categoryId = container.categoryRepository.save(
            Category(
                name = name,
                icon = icon,
                colorHex = colorHex,
                isCustom = true,
                monthlyCap = monthlyCap,
                parentCategoryId = parentCategoryId,
            )
        )
        container.transactionRepository.setCategory(transaction.id, categoryId)
        learnCategory(transaction, categoryId, refileSplit(transaction))
    }

    /**
     * A category picked on a row of a Pay Later split re-files the whole split (the purchase and
     * every payment follow); true when [transaction] is in one.
     */
    private suspend fun refileSplit(transaction: Transaction): Boolean =
        container.payLaterRepository.refileSplitOf(transaction.id, categoryChanged = true, personChanged = false)

    /**
     * Teaches merchant -> category from a manual correction. Clearing a
     * category ([categoryId] null) teaches nothing: "not this" is not a rule.
     * Nor does a row of a split ([inSplit]) or a payment to Tabby: "Tabby"
     * names who collected the money, not what was bought, and a rule would
     * file every other purchase's payments the same way
     * ([PayLaterAttribution.learnsMerchantRule]).
     */
    private suspend fun learnCategory(transaction: Transaction, categoryId: Long?, inSplit: Boolean) {
        if (categoryId == null) return
        if (!PayLaterAttribution.learnsMerchantRule(transaction, inSplit)) return
        val merchant = transaction.merchant?.takeIf { it.isNotBlank() } ?: return
        container.recordCategoryCorrection(transaction, categoryId)
        container.categoryRepository.learnMapping(merchant, categoryId)
    }

    // ---- Edit in place on the detail sheet (0.181.0) ----

    private val _quickEdits = MutableStateFlow(QuickEdits())

    /** The changes made on the open detail sheet, each with an Undo until the sheet closes. */
    val quickEdits: StateFlow<QuickEdits> = _quickEdits

    /**
     * Picks a category from the detail sheet. The row (and its Pay Later split) is written now;
     * the merchant rule waits for [commitQuickEdits], so an Undo leaves nothing behind.
     */
    fun quickSetCategory(transaction: Transaction, categoryId: Long?) = safeWrite("quickSetCategory") {
        container.transactionRepository.setCategory(transaction.id, categoryId)
        val inSplit = refileSplit(transaction)
        _quickEdits.update {
            it.record(QuickEdit(transaction, QuickField.CATEGORY, QuickValue.Id(categoryId), inSplit))
        }
    }

    /** The category picker's "New category" on the detail sheet: saves it, then picks it. */
    fun quickCreateCategory(
        transaction: Transaction,
        name: String,
        colorHex: String,
        icon: String,
        monthlyCap: java.math.BigDecimal?,
        parentCategoryId: Long?,
    ) = safeWrite("quickCreateCategory") {
        val category = createCategory(name, colorHex, icon, monthlyCap, parentCategoryId)
        container.transactionRepository.setCategory(transaction.id, category.id)
        val inSplit = refileSplit(transaction)
        _quickEdits.update {
            it.record(QuickEdit(transaction, QuickField.CATEGORY, QuickValue.Id(category.id), inSplit))
        }
    }

    /** Files the row on an account from the detail sheet; the merchant's account rule waits for the close. */
    fun quickAssignAccount(transaction: Transaction, accountId: Long?) = safeWrite("quickAssignAccount") {
        container.transactionRepository.assignAccount(transaction.id, accountId)
        _quickEdits.update { it.record(QuickEdit(transaction, QuickField.ACCOUNT, QuickValue.Id(accountId))) }
    }

    /** Sets who the payment was for from the detail sheet (a new name joins the saved list). */
    fun quickSetPerson(transaction: Transaction, person: String?) = safeWrite("quickSetPerson") {
        val name = person?.trim()?.takeIf { it.isNotEmpty() }
        name?.let(container.shownPreferences::addPerson)
        container.transactionRepository.setPerson(transaction.id, name)
        container.payLaterRepository.refileSplitOf(transaction.id, categoryChanged = false, personChanged = true)
        _quickEdits.update { it.record(QuickEdit(transaction, QuickField.PERSON, QuickValue.person(name))) }
    }

    /** Saves the note edited on the detail sheet; null removes it. */
    fun setNote(transactionId: Long, note: String?) = safeWrite("setNote") {
        val live = loadTransaction(transactionId) ?: return@safeWrite
        if (live.note != note) container.transactionRepository.update(live.copy(note = note))
    }

    /** Replaces the labels of one payment, from the detail sheet. */
    fun setLabels(transactionId: Long, labelIds: Set<Long>) = safeWrite("setLabels") {
        container.labelRepository.setLabels(transactionId, labelIds)
    }

    /**
     * Puts [field] of [transactionId] back exactly as it was before the sheet changed it. A
     * category comes back with its source and any AI suggestion, which picking one had cleared.
     */
    fun undoQuickEdit(transactionId: Long, field: QuickField) = safeWrite("undoQuickEdit") {
        val edit = _quickEdits.value.find(transactionId, field) ?: return@safeWrite
        val o = edit.original
        val live = loadTransaction(transactionId) ?: return@safeWrite
        val restored = when (field) {
            QuickField.CATEGORY -> live.copy(
                categoryId = o.categoryId,
                categorySource = o.categorySource,
                needsCategoryApproval = o.needsCategoryApproval,
                suggestedCategoryName = o.suggestedCategoryName,
                suggestedCategoryIcon = o.suggestedCategoryIcon,
                suggestedCategoryColorHex = o.suggestedCategoryColorHex,
            )
            // Filing a row on an account clears "history only"; putting it back restores both.
            QuickField.ACCOUNT -> live.copy(accountId = o.accountId, historyOnly = o.historyOnly)
            QuickField.PERSON -> live.copy(person = o.person, personSource = o.personSource)
        }
        container.transactionRepository.update(restored)
        if (field != QuickField.ACCOUNT) {
            container.payLaterRepository.refileSplitOf(
                transactionId,
                categoryChanged = field == QuickField.CATEGORY,
                personChanged = field == QuickField.PERSON,
            )
        }
        _quickEdits.update { it.without(transactionId, field) }
    }

    /**
     * The sheet has closed: learn what its changes teach (the merchant's category or account,
     * which back-fills that merchant's unset rows) and forget the Undo list. It runs in the app's
     * scope, so leaving the screen mid-way still finishes it.
     */
    fun commitQuickEdits() {
        val edits = _quickEdits.getAndUpdate { QuickEdits() }
        if (edits.isEmpty) return
        val lessons = edits.lessons()
        if (lessons.isEmpty()) return
        container.launchInApp("TransactionsViewModel.commitQuickEdits") {
            lessons.forEach { lesson ->
                when (lesson) {
                    is QuickLesson.Category -> {
                        container.recordCategoryCorrection(lesson.original, lesson.categoryId)
                        container.categoryRepository.learnMapping(lesson.merchant, lesson.categoryId)
                    }
                    is QuickLesson.Account ->
                        container.merchantAccountRepository.learnMapping(lesson.merchant, lesson.accountId)
                }
            }
        }
    }

    override fun onCleared() {
        commitQuickEdits()
        super.onCleared()
    }

    fun delete(transactionId: Long) =
        safeWrite("delete") { container.transactionRepository.delete(transactionId) }

    /** Deletes [tx] and mutes messages shaped like its original text. */
    fun deleteAndIgnoreSimilar(tx: Transaction) = safeWrite("deleteAndIgnoreSimilar") {
        tx.rawMessage?.let { container.ignoredMessageRepository.add(it, System.currentTimeMillis()) }
        container.transactionRepository.delete(tx.id)
    }

    /** Deletes [tx] and mutes every future message containing [keyword]. */
    fun deleteAndIgnoreKeyword(tx: Transaction, keyword: String) = safeWrite("deleteAndIgnoreKeyword") {
        container.ignoredKeywordRepository.add(keyword, System.currentTimeMillis())
        container.transactionRepository.delete(tx.id)
    }

    /** Bulk variant of [deleteAndIgnoreSimilar]: mutes the template of every selected message. */
    fun bulkDeleteAndIgnoreSimilar() = safeWrite("bulkDeleteAndIgnoreSimilar") {
        val ids = bulkMode.value.selectedIds
        val now = System.currentTimeMillis()
        container.transactionRepository.observeTransactions().first()
            .filter { it.id in ids }
            .forEach { tx -> tx.rawMessage?.let { container.ignoredMessageRepository.add(it, now) } }
        container.bulkUpdateTransactions.delete(ids.toList())
        bulkMode.value = BulkModeState()
    }

    /** The editor's "+ New category": the saved category, or null when it could not be saved (already said). */
    suspend fun createCategoryFor(
        name: String,
        colorHex: String,
        icon: String,
        monthlyCap: java.math.BigDecimal?,
        parentCategoryId: Long?,
    ): Category? = container.userAction("TransactionsViewModel.createCategory") {
        createCategory(name, colorHex, icon, monthlyCap, parentCategoryId)
    }.await().getOrNull()

    /** Persists a brand-new dynamic category and returns it (id included). */
    private suspend fun createCategory(
        name: String,
        colorHex: String,
        icon: String,
        monthlyCap: java.math.BigDecimal?,
        parentCategoryId: Long?,
    ): Category {
        val category = Category(
            name = name,
            icon = icon,
            colorHex = colorHex,
            isCustom = true,
            monthlyCap = monthlyCap,
            parentCategoryId = parentCategoryId,
        )
        val id = container.categoryRepository.save(category)
        return category.copy(id = id)
    }

    /**
     * Keeps the legacy [SpendingCategory] field consistent for a manually
     * entered/edited transaction: reverses [categoryId] onto its dynamic
     * category's name, then that name back onto an enum value via
     * [CategoryMigrationMapping.CATEGORY_NAME_TO_ENUM]. A custom category
     * (no seeded-name match) or no category at all falls back to
     * UNCATEGORIZED, same as an ordinary uncategorized capture.
     */
    private suspend fun resolveLegacySpendingCategory(categoryId: Long?): SpendingCategory {
        val name = categoryId?.let { container.categoryRepository.getById(it)?.name }
        return name?.let { CategoryMigrationMapping.CATEGORY_NAME_TO_ENUM[it] } ?: SpendingCategory.UNCATEGORIZED
    }

    /** The shops used before, offered while the add-payment form's shop is typed. */
    suspend fun shopsUsed(direction: TransactionDirection): List<com.xemmy.mmbank.domain.usecase.ShopSuggestions.Shop> =
        runCatching {
            com.xemmy.mmbank.ui.util.offMain {
                com.xemmy.mmbank.domain.usecase.ShopSuggestions.index(container.transactionRepository.getAllShown(), direction)
            }
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            .getOrDefault(emptyList())

    /** The category a typed shop name leads to, or null when nothing is known about it. */
    suspend fun categoryFor(merchant: String): com.xemmy.mmbank.domain.categorize.TypedCategory.Found? =
        runCatching { container.typedCategory.of(merchant) }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            .getOrNull()

    /** Who a new transaction belongs to unless another person is picked. */
    val defaultPerson: String? get() = container.shownPreferences.defaultPerson?.trim()?.takeIf { it.isNotEmpty() }

    /** Adds a transaction the user typed in by hand (a missed/uncaptured one). */
    fun addManual(
        amount: java.math.BigDecimal,
        currencyCode: String,
        direction: TransactionDirection,
        merchant: String?,
        accountId: Long?,
        person: String?,
        categoryId: Long?,
        timestampMillis: Long,
        excludeFromStats: Boolean,
        kind: TransactionKind = TransactionKind.defaultFor(direction),
        note: String? = null,
        labelIds: Set<Long> = emptySet(),
        /** How the category came about: the user's own choice, or the guess they left as it was. */
        categorySource: com.xemmy.mmbank.domain.model.AssignmentSource = com.xemmy.mmbank.domain.model.AssignmentSource.USER,
    ) = safeWrite("addManual") {
        person?.let(container.shownPreferences::addPerson)
        val newId = container.transactionRepository.recordManual(
            Transaction(
                amount = amount,
                currencyCode = currencyCode.trim().uppercase(),
                direction = direction,
                merchant = merchant?.trim()?.takeIf { it.isNotBlank() },
                source = com.xemmy.mmbank.domain.model.TransactionSource.MANUAL,
                timestampMillis = timestampMillis,
                accountId = accountId,
                person = person,
                // The default person was filled in, not chosen: nothing is learned from it.
                personSource = if (person.isNullOrBlank() || person.equals(defaultPerson, ignoreCase = true)) {
                    com.xemmy.mmbank.domain.model.AssignmentSource.DEFAULT
                } else {
                    com.xemmy.mmbank.domain.model.AssignmentSource.USER
                },
                categoryId = categoryId,
                categorySource = if (categoryId != null) categorySource else com.xemmy.mmbank.domain.model.AssignmentSource.DEFAULT,
                spendingCategory = resolveLegacySpendingCategory(categoryId),
                matchedRuleName = MANUAL_ENTRY_LABEL,
                excludeFromStats = excludeFromStats,
                // The user picked it, so automation never second-guesses it.
                kind = com.xemmy.mmbank.domain.ledger.TransactionKindDetector.coerce(kind, direction),
                kindUserSet = true,
                note = note?.trim()?.takeIf { it.isNotEmpty() },
            )
        )
        if (labelIds.isNotEmpty() && newId > 0) container.labelRepository.setLabels(newId, labelIds)
        // The next manual entry starts on the same account; choosing "Unassigned" once forgets nothing.
        if (accountId != null && newId > 0) container.shownPreferences.lastManualAccountId = accountId
    }

    /** Saves both sides of a transfer/card payment the user typed in, as one linked pair. */
    fun addTransfer(draft: TransferLegs.Draft) = safeWrite("addTransfer") {
        draft.person?.let(container.shownPreferences::addPerson)
        container.ledgerRepository.recordTransfer(draft)
    }

    /**
     * Re-classifies a transaction (spend / refund / transfer / card payment...).
     * With [remember], the merchant's other automatically-classified rows
     * follow, and future captures from it arrive with this kind.
     */
    fun setKind(transaction: Transaction, kind: TransactionKind, remember: Boolean) = safeWrite("setKind") {
        container.ledgerRepository.setKind(transaction.id, kind, remember)
    }

    // ---- "Where did it go?" (OwnMove) ----

    private val _moveEvents = MutableSharedFlow<UndoEvent>(extraBufferCapacity = 4)

    /** What an answer to "Where did it go?" did, with the way back. */
    val moveEvents: SharedFlow<UndoEvent> = _moveEvents

    /** What the question offers for the payments [ids]; null when none of them can be moved. */
    suspend fun moveChoices(ids: List<Long>): OwnMove.Choices? {
        val rows = container.transactionRepository.observeTransactions().first()
        val accounts = container.accountRepository.observeActive().first()
        val fx = container.ledgerFxFlow.first()
        val connected = container.portfolioRepository.observeBalances().first().isNotEmpty() ||
            container.portfolioRepository.observeWallets().first().isNotEmpty()
        return offMain {
            OwnMove.choices(ids, rows, accounts, NetWorthScope.EXCHANGE.takeIf { connected }) { amount, from, to ->
                fx.factor(from, to)?.let { Currencies.rounded(amount.multiply(it), to) }
            }
        }
    }

    /** Files the payments by an answer that names no account; [place] is where the money went, for the message. */
    fun answerMove(choices: OwnMove.Choices, answer: OwnMove.Answer, place: String? = null, rememberKind: Boolean = false) =
        safeWrite("answerMove") { applyMove(choices, answer, place, newAccount = null, rememberKind = rememberKind) }

    /**
     * Files the payments as moved to (or from) an account. [arrived] holds the amounts the user
     * confirmed; the rest in another currency are converted at today's rate. [newAccount] is an
     * account just made for them with no balance of its own.
     */
    fun moveToAccount(
        choices: OwnMove.Choices,
        accountId: Long,
        name: String,
        currency: String,
        arrived: Map<Long, java.math.BigDecimal> = emptyMap(),
        newAccount: Long? = null,
        rememberKind: Boolean = false,
    ) = safeWrite("moveToAccount") {
        val converted = choices.rows
            .filter { !it.currencyCode.equals(currency, ignoreCase = true) && it.id !in arrived }
            .mapNotNull { row -> converted(row.amount, row.currencyCode, currency)?.let { row.id to it } }
        applyMove(choices, OwnMove.Answer.ToAccount(accountId, converted.toMap() + arrived), name, newAccount, rememberKind)
    }

    /** [amount] of [from] in [to] at today's rate, or null without one. */
    suspend fun converted(amount: java.math.BigDecimal, from: String, to: String): java.math.BigDecimal? =
        container.ledgerFxFlow.first().factor(from, to)?.let { Currencies.rounded(amount.multiply(it), to) }

    private suspend fun applyMove(
        choices: OwnMove.Choices,
        answer: OwnMove.Answer,
        place: String?,
        newAccount: Long?,
        rememberKind: Boolean,
    ) {
        val done = container.ledgerRepository.answerMove(choices.rows.map { it.id }, answer, newAccount)
        // "Remember for …" was ticked on the sheet: the shop's payments are transfers from now on.
        if (rememberKind && answer != OwnMove.Answer.SomeoneElse && done.count > 0) {
            choices.rows.singleOrNull()?.takeIf { !it.merchant.isNullOrBlank() }
                ?.let { container.ledgerRepository.rememberKind(it.id, TransactionKind.TRANSFER) }
        }
        bulkMode.value = BulkModeState()
        val say = container.say
        if (done.count == 0) {
            _moveEvents.emit(UndoEvent(say("move_nothing", "Nothing was moved.")))
            return
        }
        val message = when (answer) {
            OwnMove.Answer.SomeoneElse ->
                if (choices.incoming) say("move_done_income", "Counted as money received") else say("move_done_spending", "Counted as spending")
            OwnMove.Answer.NotInApp -> say("move_done_own", "Marked as your own money")
            else -> if (choices.incoming) {
                say("move_done_from", "Moved from %1\$s", place.orEmpty())
            } else {
                say("move_done_to", "Moved to %1\$s", place.orEmpty())
            }
        }
        _moveEvents.emit(UndoEvent(message) { safeWrite("undoMove") { container.ledgerRepository.undoMove(done) } })
    }

    /** "New account…" in the question: saves it and returns its id, null when it couldn't be saved (already said). */
    suspend fun saveMoveAccount(account: Account): Long? =
        container.userAction("TransactionsViewModel.saveMoveAccount") { container.accountRepository.save(account) }.await().getOrNull()

    /** Saves edits to an existing transaction, preserving its untouched fields. */
    fun updateTransaction(
        original: Transaction,
        amount: java.math.BigDecimal,
        currencyCode: String,
        direction: TransactionDirection,
        merchant: String?,
        accountId: Long?,
        person: String?,
        categoryId: Long?,
        timestampMillis: Long,
        excludeFromStats: Boolean,
        kind: TransactionKind = original.kind,
        note: String? = original.note,
        labelIds: Set<Long>? = null,
    ) = safeWrite("updateTransaction") {
        person?.let(container.shownPreferences::addPerson)
        container.transactionRepository.update(
            original.copy(
                amount = amount,
                currencyCode = currencyCode.trim().uppercase(),
                direction = direction,
                merchant = merchant?.trim()?.takeIf { it.isNotBlank() },
                accountId = accountId,
                person = person,
                categoryId = categoryId,
                // Changing either in the form is the user's decision; leaving it alone decides nothing.
                categorySource = com.xemmy.mmbank.domain.model.AssignmentSource.afterEdit(
                    original.categorySource, original.categoryId, categoryId,
                ),
                // Changing it away from a refund breaks the link to the purchase it gave money back for.
                refundOfId = if (kind == TransactionKind.REFUND) original.refundOfId else null,
                personSource = com.xemmy.mmbank.domain.model.AssignmentSource.afterEdit(
                    original.personSource, original.person?.takeIf { it.isNotBlank() }, person?.takeIf { it.isNotBlank() },
                ),
                spendingCategory = resolveLegacySpendingCategory(categoryId),
                timestampMillis = timestampMillis,
                excludeFromStats = excludeFromStats,
                note = note?.trim()?.takeIf { it.isNotEmpty() },
                // Flipping Spent <-> Received must not leave a one-sided kind
                // on the wrong side (a "spend" credit would count as spending).
                kind = com.xemmy.mmbank.domain.ledger.TransactionKindDetector.coerce(original.kind, direction),
            )
        )
        // A new kind goes through the ledger so transfer links are made or
        // released consistently.
        if (kind != original.kind) container.ledgerRepository.setKind(original.id, kind, rememberForMerchant = false)
        // A Pay Later split is one purchase: a new category or person here reaches its other rows.
        val categoryChanged = original.categoryId != categoryId
        val personChanged = original.person?.trim().orEmpty() != person?.trim().orEmpty()
        if (categoryChanged || personChanged) {
            container.payLaterRepository.refileSplitOf(original.id, categoryChanged, personChanged)
        }
        labelIds?.let { container.labelRepository.setLabels(original.id, it) }
    }

    /**
     * "Not a refund": breaks the link and makes the credit plain income again,
     * as a choice the user made (so automation never turns it back).
     */
    fun unlinkRefund(transaction: Transaction) = safeWrite("unlinkRefund") {
        container.transactionRepository.update(
            transaction.copy(refundOfId = null, kind = TransactionKind.INCOME, kindUserSet = true),
        )
    }

    fun setSenderLabel(sender: String, label: String) =
        safeWrite("setSenderLabel") { container.senderLabelRepository.setLabel(sender, label) }

    fun clearSenderLabel(sender: String) =
        safeWrite("clearSenderLabel") { container.senderLabelRepository.clearLabel(sender) }

    /** Resolved display name: user override wins, then the built-in bank map, then the raw sender. */
    fun bankNameFor(sender: String?, labels: Map<String, String>): String? {
        if (sender.isNullOrBlank()) return null
        return labels[sender] ?: BankNames.displayName(sender)
    }
}

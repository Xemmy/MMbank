package com.xemmy.mmbank.di

import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.util.adviceWording
import android.content.Context
import androidx.room.withTransaction
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.xemmy.mmbank.domain.repository.LedgerRepository
import com.xemmy.mmbank.domain.ledger.TransactionKindDetector
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.data.advice.PaydayReminderWorker
import com.xemmy.mmbank.data.ai.AiParsingWorker
import com.xemmy.mmbank.data.ai.LocalAiConfig
import com.xemmy.mmbank.data.ai.LocalAiManager
import com.xemmy.mmbank.data.backup.BackupManager
import com.xemmy.mmbank.data.bills.BillReminderWorker
import com.xemmy.mmbank.data.local.AppDatabase
import com.xemmy.mmbank.data.local.DatabaseEncryptionMigrator
import com.xemmy.mmbank.data.local.SecureDatabaseFactory
import com.xemmy.mmbank.data.prefs.AppPreferences
import com.xemmy.mmbank.data.prefs.SecureCredentialStore
import com.xemmy.mmbank.data.remote.binance.BinanceApi
import com.xemmy.mmbank.data.remote.binance.BinanceSigningInterceptor
import com.xemmy.mmbank.data.remote.binance.BinanceWalletAssetsService
import com.xemmy.mmbank.data.remote.forex.ForexApi
import com.xemmy.mmbank.data.repository.MerchantAccountRepositoryImpl
import com.xemmy.mmbank.data.repository.AccountRepositoryImpl
import com.xemmy.mmbank.data.repository.BillRepositoryImpl
import com.xemmy.mmbank.data.repository.CategoryRepositoryImpl
import com.xemmy.mmbank.data.repository.FriendRepositoryImpl
import com.xemmy.mmbank.data.repository.IgnoredKeywordRepositoryImpl
import com.xemmy.mmbank.data.repository.IgnoredMessageRepositoryImpl
import com.xemmy.mmbank.data.repository.ParsingRuleRepositoryImpl
import com.xemmy.mmbank.data.repository.PortfolioRepositoryImpl
import com.xemmy.mmbank.data.repository.RatesRepositoryImpl
import com.xemmy.mmbank.data.repository.SavingsGoalRepositoryImpl
import com.xemmy.mmbank.data.repository.SenderLabelRepositoryImpl
import com.xemmy.mmbank.data.repository.SplitGroupRepositoryImpl
import com.xemmy.mmbank.data.repository.SubscriptionRepositoryImpl
import com.xemmy.mmbank.data.repository.TransactionRepositoryImpl
import com.xemmy.mmbank.diagnostics.Diagnostics
import com.xemmy.mmbank.data.local.entity.toDomain
import com.xemmy.mmbank.data.retention.RetentionPruner
import com.xemmy.mmbank.data.retention.TransactionRetentionWorker
import com.xemmy.mmbank.data.subscription.SubscriptionReminderWorker
import com.xemmy.mmbank.domain.budget.BudgetStatusBuilder
import com.xemmy.mmbank.domain.budget.CategoryBudgetCalculator
import com.xemmy.mmbank.domain.budget.CategoryHierarchy
import com.xemmy.mmbank.domain.budget.DailyBudgetPacing
import com.xemmy.mmbank.data.digest.WeeklyDigestWorker
import com.xemmy.mmbank.data.repository.RatesUpdater
import com.xemmy.mmbank.domain.intelligence.CaptureHealthEvaluator
import com.xemmy.mmbank.domain.intelligence.SpendAnomalyDetector
import com.xemmy.mmbank.domain.intelligence.WhatChangedDigest
import com.xemmy.mmbank.ui.util.CurrencyMath
import com.xemmy.mmbank.util.CaptureAccess
import com.xemmy.mmbank.domain.intelligence.SubscriptionRadarEngine
import com.xemmy.mmbank.domain.demo.DemoDataGenerator
import com.xemmy.mmbank.domain.auth.AppLockController
import com.xemmy.mmbank.domain.auth.AppPinGate
import com.xemmy.mmbank.domain.auth.PinAttemptLimiter
import com.xemmy.mmbank.domain.auth.PinCheck
import com.xemmy.mmbank.domain.auth.PinHasher
import com.xemmy.mmbank.ui.auth.BiometricAuthManagerImpl
import com.xemmy.mmbank.domain.auth.IdleSessionMonitor
import com.xemmy.mmbank.domain.repository.MerchantAccountRepository
import com.xemmy.mmbank.domain.repository.AccountRepository
import com.xemmy.mmbank.domain.repository.BillRepository
import com.xemmy.mmbank.domain.repository.CategoryRepository
import com.xemmy.mmbank.domain.repository.FriendRepository
import com.xemmy.mmbank.domain.repository.IgnoredKeywordRepository
import com.xemmy.mmbank.domain.repository.IgnoredMessageRepository
import com.xemmy.mmbank.domain.repository.ParsingRuleRepository
import com.xemmy.mmbank.domain.repository.PortfolioRepository
import com.xemmy.mmbank.domain.repository.RatesRepository
import com.xemmy.mmbank.domain.repository.SavingsGoalRepository
import com.xemmy.mmbank.domain.repository.SenderLabelRepository
import com.xemmy.mmbank.domain.repository.SplitGroupRepository
import com.xemmy.mmbank.domain.repository.SubscriptionRepository
import com.xemmy.mmbank.domain.repository.TransactionRepository
import com.xemmy.mmbank.domain.ai.AiDailyBudget
import com.xemmy.mmbank.domain.ai.AiParseResult
import com.xemmy.mmbank.domain.ai.AiSelfHealingRuleGenerator
import com.xemmy.mmbank.domain.model.BackgroundStyle
import com.xemmy.mmbank.domain.model.CategoryMigrationMapping
import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.ColorPalette
import com.xemmy.mmbank.domain.model.MotionLevel
import com.xemmy.mmbank.domain.model.ThemeMode
import com.xemmy.mmbank.domain.model.ParsingRule
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.parser.CompiledRuleCache
import com.xemmy.mmbank.domain.parser.IgnoredMessageCache
import com.xemmy.mmbank.domain.usecase.BulkUpdateTransactionsUseCase
import com.xemmy.mmbank.domain.usecase.ImportPastedMessagesUseCase
import com.xemmy.mmbank.domain.usecase.IngestCapturedMessageUseCase
import com.xemmy.mmbank.domain.usecase.LearnAiCategoryUseCase
import com.xemmy.mmbank.domain.usecase.MessageImports
import com.xemmy.mmbank.util.BudgetNotificationHelper
import com.xemmy.mmbank.util.CategoryBudgetNotificationHelper
import com.xemmy.mmbank.util.PageWork
import com.xemmy.mmbank.util.UnusualChargeNotificationHelper
import com.xemmy.mmbank.util.UserActions
import java.math.BigDecimal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Deferred
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/**
 * Manual dependency container. The app deliberately avoids a DI framework:
 * everything is a lazy singleton hanging off the Application, reachable from
 * the UI, the NotificationListenerService and the SMS BroadcastReceiver alike.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    /** App-lifetime scope for hot flows like the rule cache; never cancelled. */
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val preferences by lazy {
        AppPreferences(appContext).also { own ->
            if (own.demoModeEnabled && demoPreferences.takeOver(own, own.demoPersonsBackup, DemoDataGenerator.DEMO_PEOPLE)) {
                own.demoPersonsBackup = ""
            }
        }
    }

    /** The people, money profile, budget and choices of the sample data ([shownPreferences]). */
    private val demoPreferences by lazy {
        com.xemmy.mmbank.data.prefs.DemoPreferences(
            appContext.getSharedPreferences(com.xemmy.mmbank.data.prefs.DemoPreferences.FILE, Context.MODE_PRIVATE),
        )
    }

    /**
     * What the user told the app about their money, as the screens show it: a set of its own while Demo mode
     * is on. Screens and widgets read and write these; what runs by itself on the real ledger (capture,
     * reminders, the digest, backups) reads [preferences].
     */
    val shownPreferences: com.xemmy.mmbank.data.prefs.PersonalPreferences
        get() = if (demoModeEnabled.value) demoPreferences else preferences

    /** Words one sentence in the app language for a view model or an alert, like `rememberSay()` on a screen. */
    val say: Say = Say.of(appContext)

    /** A counted sentence in the app language: plural `counted_<key>`, English `one`/`other` when missing. */
    fun counted(key: String, count: Int, one: String, other: String, vararg args: Any): String =
        say.counted("counted_$key", count, one, other, *args)

    val credentialStore by lazy { SecureCredentialStore(appContext) }

    // Single reactive source of truth for the hide-balances toggle. The eye
    // toggle lives on one screen but every screen (Home, Dashboard/Insights,
    // Accounts) collects this flow, so flipping it propagates live everywhere
    // instead of each screen snapshotting the pref independently.
    private val _hideBalances by lazy { MutableStateFlow(preferences.hideBalances) }
    val hideBalances: StateFlow<Boolean> by lazy { _hideBalances.asStateFlow() }

    fun setHideBalances(hidden: Boolean) {
        preferences.hideBalances = hidden   // persist across restarts
        _hideBalances.value = hidden        // notify all collectors live
    }

    fun toggleHideBalances() = setHideBalances(!_hideBalances.value)

    /**
     * Today, for every page that works something out from the date. The app can stay in memory for
     * days, so a date read once when a page was made goes stale: MainActivity calls [refreshToday]
     * whenever the app comes to the front and at midnight while it is open.
     */
    private val _today = MutableStateFlow(LocalDate.now())
    val today: StateFlow<LocalDate> = _today.asStateFlow()

    fun refreshToday() {
        _today.value = LocalDate.now()
    }

    // Integrity hints the user muted: read by both the Accounts badge and the
    // Integrity screen, so it's a container-level flow (see hideBalances).
    private val _integrityMuted by lazy { MutableStateFlow(shownPreferences.integrityMutedKeys) }
    val integrityMuted: StateFlow<Set<String>> by lazy { _integrityMuted.asStateFlow() }

    fun setIntegrityMuted(keys: Set<String>) {
        shownPreferences.integrityMutedKeys = keys
        _integrityMuted.value = keys
    }

    // The money profile and the advice cards the user waved away: read by Home, Insights, the Advice
    // screen and the profile page, so they are container-level flows (see hideBalances).
    private val _adviceProfile by lazy {
        MutableStateFlow(com.xemmy.mmbank.domain.advice.AdviceProfile.decode(shownPreferences.adviceProfileRaw))
    }
    val adviceProfile: StateFlow<com.xemmy.mmbank.domain.advice.AdviceProfile> by lazy { _adviceProfile.asStateFlow() }

    fun setAdviceProfile(profile: com.xemmy.mmbank.domain.advice.AdviceProfile) {
        shownPreferences.adviceProfileRaw = profile.encode()
        _adviceProfile.value = profile
    }

    private val _adviceDismissals by lazy {
        MutableStateFlow(com.xemmy.mmbank.domain.advice.AdviceDismissals.decode(shownPreferences.adviceDismissalsRaw))
    }
    val adviceDismissals: StateFlow<Map<String, Long>> by lazy { _adviceDismissals.asStateFlow() }

    fun setAdviceDismissals(map: Map<String, Long>) {
        shownPreferences.adviceDismissalsRaw = com.xemmy.mmbank.domain.advice.AdviceDismissals.encode(map)
        _adviceDismissals.value = map
    }

    /** The manual payday (1-31, 0 = auto-detect); a flow because Home's safe-to-spend and the advice both read it. */
    private val _paydayOfMonth by lazy { MutableStateFlow(shownPreferences.paycheckDayOfMonth) }
    val paydayOfMonth: StateFlow<Int> by lazy { _paydayOfMonth.asStateFlow() }

    fun setPaydayOfMonth(day: Int) {
        shownPreferences.paycheckDayOfMonth = day
        _paydayOfMonth.value = shownPreferences.paycheckDayOfMonth
    }

    /** The whole-month budget (0 = none): set on Budgets and in Preferences, read by Budgets, Activity and Analytics. */
    private val _monthlySpendBudget by lazy { MutableStateFlow(shownPreferences.monthlySpendBudget) }
    val monthlySpendBudget: StateFlow<Double> by lazy { _monthlySpendBudget.asStateFlow() }

    fun setMonthlySpendBudget(amount: Double) {
        shownPreferences.monthlySpendBudget = amount.coerceAtLeast(0.0)
        _monthlySpendBudget.value = shownPreferences.monthlySpendBudget
    }

    /**
     * The currency every total is shown in; a flow because the exchange rates, and every figure worked
     * out from them, follow it ([RatesRepositoryImpl.observeRates]).
     */
    private val _defaultCurrency by lazy { MutableStateFlow(preferences.defaultCurrency) }
    val defaultCurrency: StateFlow<String> by lazy { _defaultCurrency.asStateFlow() }

    /** Rates for [code] are worked out from the stored ones first, so no total is left unconverted, offline too. */
    suspend fun changeDefaultCurrency(code: String) {
        val from = _defaultCurrency.value
        if (!code.equals(from, ignoreCase = true)) {
            try {
                ratesRepository.rebase(from, code)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                recordError("AppContainer.changeDefaultCurrency", e)
            }
        }
        preferences.defaultCurrency = code
        _defaultCurrency.value = preferences.defaultCurrency
    }

    /**
     * After a restore wrote the preferences directly, or Demo mode changed which ones are shown, bring the
     * live flows back in line with them.
     */
    fun reloadAdviceSettings() {
        val shown = shownPreferences
        _adviceProfile.value = com.xemmy.mmbank.domain.advice.AdviceProfile.decode(shown.adviceProfileRaw)
        _adviceDismissals.value = com.xemmy.mmbank.domain.advice.AdviceDismissals.decode(shown.adviceDismissalsRaw)
        _paydayOfMonth.value = shown.paycheckDayOfMonth
        _monthlySpendBudget.value = shown.monthlySpendBudget
        _closedMonths.value = shown.closedMonths
        _integrityMuted.value = shown.integrityMutedKeys
        _defaultCurrency.value = preferences.defaultCurrency
    }

    // Single reactive source of truth for the Dark/Light/System theme: every
    // screen renders through it, so it's a container-level flow.
    private val _themeMode by lazy { MutableStateFlow(preferences.themeMode) }
    val themeMode: StateFlow<ThemeMode> by lazy { _themeMode.asStateFlow() }

    fun setThemeMode(mode: ThemeMode) {
        preferences.themeMode = mode   // persist across restarts
        _themeMode.value = mode        // notify all collectors live
    }

    // Colour theme (Obsidian / Graphite): reactive for the same reason as themeMode.
    private val _colorPalette by lazy { MutableStateFlow(preferences.colorPalette) }
    val colorPalette: StateFlow<ColorPalette> by lazy { _colorPalette.asStateFlow() }

    fun setColorPalette(palette: ColorPalette) {
        preferences.colorPalette = palette
        _colorPalette.value = palette
    }

    // Motion level (Full / Subtle / Off): reactive for the same reason as
    // themeMode; MainActivity, QuickAdd and Settings all render through it.
    private val _motionLevel by lazy { MutableStateFlow(preferences.motionLevel) }
    val motionLevel: StateFlow<MotionLevel> by lazy { _motionLevel.asStateFlow() }

    fun setMotionLevel(level: MotionLevel) {
        preferences.motionLevel = level
        _motionLevel.value = level
    }

    // Single reactive source of truth for the app-wide ambient background
    // style. Read/written from the Appearance settings screen; kept at the
    // container level (not a per-screen pref snapshot) since the root app
    // scaffold and Settings both need it live, the same way hideBalances
    // does.
    private val _backgroundPreset by lazy { MutableStateFlow(preferences.backgroundPreset) }
    val backgroundPreset: StateFlow<BackgroundStyle> by lazy { _backgroundPreset.asStateFlow() }

    fun setBackgroundPreset(style: BackgroundStyle) {
        preferences.backgroundPreset = style   // persist across restarts
        _backgroundPreset.value = style        // notify all collectors live
    }

    // Single reactive source of truth for "Demo mode". The repositories collect
    // this to switch the ledger between the real partition (false) and the
    // disposable demo partition (true); flipping it hides/reveals real data live.
    private val _demoModeEnabled by lazy { MutableStateFlow(preferences.demoModeEnabled) }
    val demoModeEnabled: StateFlow<Boolean> by lazy { _demoModeEnabled.asStateFlow() }

    /**
     * Turns Demo mode ON: replaces any stale demo rows with a fresh random batch
     * (accounts, transactions, subscriptions, bills, goals, a split group, all
     * tagged isDemo=1), then flips the flag so the UI shows only that batch and
     * the demo's own [shownPreferences]. Real rows are never read or written.
     * Call only after the biometric prompt has succeeded (the Settings UI
     * enforces that).
     */
    suspend fun enableDemoMode() {
        database.withTransaction {
            // Fresh batch each time: clear any leftover demo rows first.
            deleteDemoRows()

            val batch = DemoDataGenerator.generate(currency = preferences.defaultCurrency)
            val idByKey = batch.accounts.associate { seed ->
                seed.key to database.accountDao().insert(seed.entity)
            }
            // Same enum-to-name bridge capture time uses, so demo transactions
            // land on real dynamic categories instead of showing up Uncategorized.
            val categoryIdByEnum = CategoryMigrationMapping.ENUM_TO_CATEGORY_NAME.mapNotNull { (enumValue, name) ->
                database.categoryDao().getByName(name)?.id?.let { enumValue to it }
            }.toMap()
            val rows = batch.transactions(idByKey, categoryIdByEnum)
            val ids = rows.map { database.transactionDao().insert(it) }
            batch.moves.forEach { (a, b) ->
                database.transactionDao().linkAsTransfer(ids[a], ids[b], rows[a].kind, rows[a].spendingCategory)
                database.transactionDao().linkAsTransfer(ids[b], ids[a], rows[b].kind, rows[b].spendingCategory)
            }
            database.parsingRuleDao().insertAll(batch.rules)
            batch.bills.forEach { database.billDao().insert(it) }
            batch.goals.forEach { database.savingsGoalDao().insert(it) }
            val planId = database.payLaterDao().insertPlan(
                batch.payLater.plan(idByKey.getValue(DemoDataGenerator.KEY_CARD), categoryIdByEnum[com.xemmy.mmbank.domain.model.SpendingCategory.SHOPPING]),
            )
            database.payLaterDao().insertInstallments(batch.payLater.installments(planId))
            insertDemoGroup(batch.group)
        }
        demoPreferences.reset(DemoDataGenerator.DEMO_PEOPLE)
        demoPreferences.monthlySpendBudget = DemoDataGenerator.DEMO_MONTHLY_BUDGET
        // The sample subscriptions are found in the sample payments, like the user's own in theirs.
        subscriptionRepository.rescan(database.transactionDao().getAllOf(demo = true).map { it.toDomain() }, demo = true)
        preferences.demoModeEnabled = true
        _demoModeEnabled.value = true
        reloadAdviceSettings()
    }

    private suspend fun insertDemoGroup(group: DemoDataGenerator.SeedGroup) {
        val friendIds = group.friends.map { database.friendDao().insert(it) }
        val groupId = database.splitGroupDao().insert(group.entity)
        database.splitGroupDao().insertMembers(friendIds.map { com.xemmy.mmbank.data.local.entity.SplitGroupMemberEntity(groupId, it) })
        group.expenses.forEach { expense ->
            val id = database.groupExpenseDao().insert(expense.toEntity(groupId, friendIds, preferences.defaultCurrency))
            database.groupExpenseDao().insertSplits(expense.shares(id, friendIds, preferences.defaultCurrency))
        }
    }

    /** Transactions before accounts, so the accounts' ON DELETE SET_NULL never touches a row about to go. */
    private suspend fun deleteDemoRows() {
        database.payLaterDao().deleteDemo()
        database.transactionDao().deleteDemo()
        database.accountChangeDao().deleteDemo()
        database.accountDao().deleteDemo()
        database.parsingRuleDao().deleteDemo()
        // Links to subscriptions have no foreign key, so they go first.
        database.subscriptionDao().deleteDemoLinks()
        database.subscriptionDao().deleteDemoRows()
        database.billDao().deleteDemo()
        database.savingsGoalDao().deleteDemo()
        // A group takes its members, expenses and shares with it.
        database.splitGroupDao().deleteDemo()
        database.friendDao().deleteDemo()
    }

    /**
     * Turns Demo mode OFF: reveals the real data and settings first (flip the flag),
     * then deletes the disposable demo rows and the demo's own settings.
     */
    suspend fun disableDemoMode() {
        forceDemoModeOff()
        database.withTransaction { deleteDemoRows() }
    }

    /**
     * Demo mode off without touching the DB — used after a backup import, which
     * clears every table (demo rows included) and restores the real data, so the
     * flag must not be left pointing at a now-gone demo state.
     */
    fun forceDemoModeOff() {
        preferences.demoModeEnabled = false
        _demoModeEnabled.value = false
        reloadAdviceSettings()
        demoPreferences.clear()
    }

    /**
     * Opt-in biometric app lock. The controller is pure Kotlin; only this
     * scheduler lambda touches the Android main-thread Handler, so the whole
     * lock state machine stays JVM-testable.
     */
    val appLock: AppLockController by lazy {
        AppLockController(
            sessionMonitor = IdleSessionMonitor(schedule = { delayMillis, block ->
                val handler = android.os.Handler(android.os.Looper.getMainLooper())
                val runnable = Runnable(block)
                handler.postDelayed(runnable, delayMillis)
                ({ handler.removeCallbacks(runnable) })
            }),
            // Fails open: with neither an app PIN nor a system authenticator
            // (e.g. the screen lock was removed after the lock was turned on)
            // the lock could never be opened, so it stays off.
            isEnabled = {
                preferences.appLockEnabled && AppPinGate.lockUsable(appPinSet(), systemAuthAvailable())
            },
            timeoutMillis = { preferences.appLockTimeoutMinutes * 60_000L },
            // Persisted so the idle grace window survives the process being
            // killed: a return within the timeout doesn't force a re-auth.
            lastActive = object : AppLockController.LastActiveStore {
                override var value: Long
                    get() = preferences.appLockLastActiveAt
                    set(v) { preferences.appLockLastActiveAt = v }
            },
        )
    }

    /**
     * Redraws the home-screen widgets a few seconds after the ledger, "hide balances", the look of
     * the app, the app lock or the exchange rates change (so a captured payment shows without
     * waiting for the 30-minute system refresh). Budgets, categories, accounts and settings only
     * change inside the app: [refreshWidgets] covers them as it is left. Called once from the Application.
     */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    fun startWidgetRefresh() {
        applicationScope.launch {
            kotlinx.coroutines.flow.combine(
                transactionRepository.observeChanges(),
                kotlinx.coroutines.flow.combine(hideBalances, colorPalette, themeMode) { hidden, palette, theme -> Triple(hidden, palette, theme) },
                appLock.locked,
                // The rates of the day, or another default currency: both change the figures.
                ratesRepository.observeRates(),
            ) { _, _, _, _ -> }
                .drop(1)
                .debounce(3_000)
                .collect { com.xemmy.mmbank.ui.widgets.WidgetRefresher.refreshAll(appContext) }
        }
    }

    /** Redraws the widgets now: called as the app goes to the background, so the home screen shows what was just changed. */
    fun refreshWidgets() {
        applicationScope.launch { com.xemmy.mmbank.ui.widgets.WidgetRefresher.refreshAll(appContext) }
    }

    /**
     * One widget redraw for when the app lock's grace window ends; called as the app goes to the
     * background. WorkManager rather than a Handler, which would not fire while the phone sleeps.
     */
    fun scheduleWidgetLock() {
        val delayMillis = appLock.millisUntilLock() ?: return
        runCatching {
            WorkManager.getInstance(appContext).enqueueUniqueWork(
                com.xemmy.mmbank.ui.widgets.WidgetLockWorker.WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<com.xemmy.mmbank.ui.widgets.WidgetLockWorker>()
                    .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
                    .build(),
            )
        }.onFailure { recordError("AppContainer.scheduleWidgetLock", it) }
    }

    fun setAppLockEnabled(enabled: Boolean) {
        preferences.appLockEnabled = enabled
        appLock.onSettingsChanged()
    }

    fun setAppLockTimeoutMinutes(minutes: Int) {
        preferences.appLockTimeoutMinutes = minutes
        appLock.onSettingsChanged()   // re-arm the idle timer with the new duration
    }

    // --- App PIN (see AppPinGate) and screenshot blocking ---

    val hasAppPin: Boolean get() = appPinSet()

    // Both feed appLock's isEnabled, which runs on every touch
    // (AppLockController.onUserInteraction), so they're cached: the PIN flag
    // decrypts a pref and the authenticator check is a binder call. Cleared on
    // every return to the foreground (a screen lock can only be removed
    // outside the app) and whenever the PIN changes.
    @Volatile private var cachedHasAppPin: Boolean? = null
    @Volatile private var cachedSystemAuth: Boolean? = null

    private fun appPinSet(): Boolean =
        cachedHasAppPin ?: credentialStore.hasAppPin.also { cachedHasAppPin = it }

    private fun systemAuthAvailable(): Boolean =
        cachedSystemAuth ?: BiometricAuthManagerImpl.canAuthenticate(appContext).also { cachedSystemAuth = it }

    /** Re-reads what can open the lock; called as the app comes to the foreground, before the lock decides. */
    fun refreshLockAvailability() {
        cachedHasAppPin = null
        cachedSystemAuth = null
    }

    /** Stores the hash of a new app PIN (never the PIN) and clears any lockout. */
    suspend fun setAppPin(pin: String) {
        val hash = withContext(Dispatchers.Default) { PinHasher.hash(pin) }
        credentialStore.appPinHash = hash
        cachedHasAppPin = true
        preferences.pinFailedAttempts = 0
        preferences.pinLockedUntil = 0L
        appLock.onSettingsChanged()
    }

    /**
     * Removes the app PIN. If nothing else could open the lock (no
     * biometrics, no screen lock), the lock is turned off too.
     */
    fun removeAppPin() {
        credentialStore.appPinHash = null
        cachedHasAppPin = false
        cachedSystemAuth = null
        if (preferences.appLockEnabled && !systemAuthAvailable()) {
            setAppLockEnabled(false)
        } else {
            appLock.onSettingsChanged()
        }
    }

    /** Checks a PIN typed on the lock screen, persisting the attempt limiter's state. */
    suspend fun checkAppPin(pin: String): PinCheck {
        val state = PinAttemptLimiter.State(preferences.pinFailedAttempts, preferences.pinLockedUntil)
        val outcome = withContext(Dispatchers.Default) {
            AppPinGate.check(pin, credentialStore.appPinHash, state, System.currentTimeMillis())
        }
        preferences.pinFailedAttempts = outcome.state.failedAttempts
        preferences.pinLockedUntil = outcome.state.lockedUntil
        return outcome.result
    }

    private val _secureScreen by lazy { MutableStateFlow(preferences.secureScreenEnabled) }

    /** "Block screenshots" (`FLAG_SECURE`), reactive because MainActivity applies it live. */
    val secureScreen: StateFlow<Boolean> by lazy { _secureScreen.asStateFlow() }

    fun setSecureScreen(enabled: Boolean) {
        preferences.secureScreenEnabled = enabled
        _secureScreen.value = enabled
    }

    /**
     * At-rest encryption: an existing plaintext ledger is migrated to
     * SQLCipher exactly once (verify-then-swap with a .bak safety net —
     * see DatabaseEncryptionMigrator); fresh installs are created encrypted.
     * If the migration fails the DB stays plaintext and is opened as such,
     * so the ledger keeps working and migration retries next process start.
     */
    private val database by lazy {
        val encrypted = runCatching {
            val passphrase = credentialStore.getOrCreateDatabasePassphrase()
            val migrated = DatabaseEncryptionMigrator.ensureEncrypted(
                appContext, AppDatabase.DB_NAME, passphrase, ::recordError,
            )
            if (migrated) SecureDatabaseFactory().encryptedFactory(appContext, passphrase) else null
        }.onFailure { recordError("AppContainer.databaseEncryption", it) }.getOrNull()
        // No key (Keystore hiccup) must never fall through to opening an
        // already-encrypted ledger as plain SQLite: SQLite reports "not a
        // database" and Room's default onCorruption deletes the file. Fail
        // loudly instead; the next launch retries with the data untouched.
        check(encrypted != null || !DatabaseEncryptionMigrator.isEncryptedOnDisk(appContext, AppDatabase.DB_NAME)) {
            "Encrypted ledger present but its key is unavailable; refusing to open it as plaintext"
        }
        AppDatabase.build(appContext, encrypted)
    }

    private val json = Json { ignoreUnknownKeys = true }

    private val binanceClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(BinanceSigningInterceptor(credentialStore))
            .build()
    }

    private val binanceApi: BinanceApi by lazy {
        Retrofit.Builder()
            .baseUrl(BinanceApi.BASE_URL)
            .client(binanceClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(BinanceApi::class.java)
    }

    private val forexApi: ForexApi by lazy {
        Retrofit.Builder()
            .baseUrl(ForexApi.BASE_URL)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(ForexApi::class.java)
    }

    /**
     * Foreign-currency converter for balances: converts each charge into its
     * account's currency at the stored forex rates ([LedgerFx]). Re-emits when
     * accounts or rates change.
     */
    val ledgerFxFlow: kotlinx.coroutines.flow.Flow<com.xemmy.mmbank.domain.account.LedgerFx> by lazy {
        kotlinx.coroutines.flow.combine(
            accountRepository.observeActive(),
            accountRepository.observeArchived(),
            ratesRepository.observeRates(),
        ) { active, archived, rates ->
            com.xemmy.mmbank.domain.account.LedgerFx.of(
                baseCurrency = preferences.defaultCurrency,
                rates = rates,
                accountCurrencies = (active + archived).associate { it.id to it.currencyCode },
            )
        }
    }

    /**
     * Everything about to be paid, in date order ([com.xemmy.mmbank.domain.intelligence.UpcomingPayments]):
     * the Upcoming screen's list and the line on the Plan tab's card, so the two never disagree.
     */
    val upcomingPayments: kotlinx.coroutines.flow.Flow<List<com.xemmy.mmbank.domain.intelligence.UpcomingPayments.Item>> by lazy {
        observeUpcoming(transactionRepository.observeTransactions(), transactionRepository.observeLedgerEntries())
    }

    /** [upcomingPayments] over a ledger the caller already reads (Home shares one between its cards). */
    fun observeUpcoming(
        transactions: kotlinx.coroutines.flow.Flow<List<Transaction>>,
        entries: kotlinx.coroutines.flow.Flow<List<com.xemmy.mmbank.domain.account.AccountBalanceCalculator.LedgerEntry>>,
    ): kotlinx.coroutines.flow.Flow<List<com.xemmy.mmbank.domain.intelligence.UpcomingPayments.Item>> {
        val ledger = kotlinx.coroutines.flow.combine(
            accountRepository.observeActive(),
            transactions,
            entries,
            ledgerFxFlow,
            today,
        ) { accounts, transactions, entries, fx, today ->
            Triple(
                today,
                com.xemmy.mmbank.domain.account.CardPaymentReminders.build(accounts, transactions, entries, today, fx),
                com.xemmy.mmbank.domain.advice.LoanSchedule.due(accounts, transactions, today),
            )
        }
        return kotlinx.coroutines.flow.combine(
            billRepository.observeAll(),
            subscriptionRepository.observeActive(),
            ledger,
            payLaterRepository.observePlans(),
            payLaterRepository.observeInstallments(),
        ) { bills, subscriptions, (today, cards, loans), plans, installments ->
            com.xemmy.mmbank.domain.intelligence.UpcomingPayments.build(
                bills = bills,
                subscriptions = subscriptions,
                cards = cards,
                today = today,
                payLater = com.xemmy.mmbank.domain.paylater.PayLaterSummary.unpaid(plans, installments, today, ZoneId.systemDefault()),
                loans = loans,
            )
        }
    }

    /**
     * Short one-off messages shown by MainActivity whichever screen is open, over sheets and dialogs too:
     * what the ledger did on the user's behalf ("Filed 12 older transactions. X's balance was kept."), an
     * import that ended after its page was left, and a [userAction] that failed.
     */
    val ledgerNotices = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 8)

    private fun noteBalanceKept(kept: List<com.xemmy.mmbank.domain.account.BalanceNeutralFiling.Kept>, names: Map<Long, String>) {
        com.xemmy.mmbank.domain.account.BalanceNeutralFiling.notice(kept, say) { names[it] }?.let { ledgerNotices.tryEmit(it) }
    }

    /** One instance behind both [transactionRepository] and [ledgerRepository]: they share transfer linking. */
    private val transactionRepositoryImpl: TransactionRepositoryImpl by lazy {
        TransactionRepositoryImpl(
            database = database,
            dao = database.transactionDao(),
            demoMode = demoModeEnabled,
            ledgerFx = ledgerFxFlow,
            defaultPersonProvider = { preferences.defaultPerson },
            inactivePersonsProvider = { preferences.inactivePersons },
            categoryRepository = categoryRepository,
            typeRuleProvider = { com.xemmy.mmbank.domain.categorize.MerchantTypeRules.parseRules(preferences.merchantTypeRules) },
            merchantAccountRepository = merchantAccountRepository,
            onBalanceKept = ::noteBalanceKept,
            onTransactionRecorded = { transaction ->
                checkDailyBudgetPacing(transaction)
                checkCategoryBudget(transaction)
                refreshSubscriptionForMerchant(transaction)
                matchPayLaterInstallment(transaction)
                matchBill(transaction)
                matchLoanPayment(transaction)
                checkUnusualCharge(transaction)
                checkSpendDay(transaction)
                checkPayday(transaction)
                askAiAboutUnplaced(transaction)
                checkNewPayment(transaction)
            },
            onBillRefLearned = { transaction -> reassignProviderBill(transaction) },
        )
    }
    val transactionRepository: TransactionRepository get() = transactionRepositoryImpl
    val ledgerRepository: LedgerRepository get() = transactionRepositoryImpl
    val accountRepository: AccountRepository by lazy {
        AccountRepositoryImpl(
            dao = database.accountDao(),
            parsingRuleDao = database.parsingRuleDao(),
            demoMode = demoModeEnabled,
            changes = database.accountChangeDao(),
            payLaterDao = database.payLaterDao(),
            transactionDao = database.transactionDao(),
            database = database,
        )
    }
    val labelRepository: com.xemmy.mmbank.domain.repository.LabelRepository by lazy {
        com.xemmy.mmbank.data.repository.LabelRepositoryImpl(database)
    }

    val categoryRepository: CategoryRepository by lazy {
        CategoryRepositoryImpl(database, isDemoMode = { demoModeEnabled.value })
    }

    /** The category of a payment typed in by hand. The made-up shops of Demo mode know nothing of what the user taught. */
    val typedCategory: com.xemmy.mmbank.domain.categorize.TypedCategory by lazy {
        com.xemmy.mmbank.domain.categorize.TypedCategory(
            taught = { if (demoModeEnabled.value) null else categoryRepository.findCategoryForMerchant(it) },
            typeRules = { com.xemmy.mmbank.domain.categorize.MerchantTypeRules.parseRules(preferences.merchantTypeRules) },
            idByName = { categoryRepository.findCategoryIdByName(it) },
            nameById = { categoryRepository.getById(it)?.name },
        )
    }

    /**
     * Learned merchant -> account rules, written when the user assigns a
     * transaction by hand and read back at capture time. Lazy over [database]
     * like [categoryRepository], so no initialization cycle with
     * [transactionRepository].
     */
    val merchantAccountRepository: MerchantAccountRepository by lazy {
        MerchantAccountRepositoryImpl(
            database,
            onBalanceKept = ::noteBalanceKept,
            isDemoMode = { demoModeEnabled.value },
        )
    }
    val parsingRuleRepository: ParsingRuleRepository by lazy {
        ParsingRuleRepositoryImpl(database.parsingRuleDao(), demoModeEnabled)
    }
    val senderLabelRepository: SenderLabelRepository by lazy {
        SenderLabelRepositoryImpl(database.senderLabelDao())
    }
    val ignoredKeywordRepository: IgnoredKeywordRepository by lazy {
        IgnoredKeywordRepositoryImpl(database.ignoredKeywordDao())
    }

    val ignoredMessageRepository: IgnoredMessageRepository by lazy {
        IgnoredMessageRepositoryImpl(database.ignoredMessagePatternDao())
    }
    val merchantAliasRepository: com.xemmy.mmbank.domain.repository.MerchantAliasRepository by lazy {
        com.xemmy.mmbank.data.repository.MerchantAliasRepositoryImpl(
            database = database,
            transactionDao = database.transactionDao(),
            dao = database.merchantAliasDao(),
            demoMode = demoModeEnabled,
            afterRename = { demo -> subscriptionRepository.rescan(ledgerSide(demo).transactions(), demo) },
        )
    }
    val subscriptionRepository: SubscriptionRepository by lazy {
        SubscriptionRepositoryImpl(
            database.subscriptionDao(),
            demoModeEnabled,
            neverKeys = { demo -> (if (demo) demoPreferences else preferences).neverSubscriptionKeys },
            fxTolerances = {
                database.accountDao().getWithFxTolerance().associate {
                    it.id to com.xemmy.mmbank.domain.intelligence.SubscriptionRadarEngine.fxToleranceFraction(it.fxTolerancePercent)
                }
            },
        )
    }
    val savingsGoalRepository: SavingsGoalRepository by lazy {
        SavingsGoalRepositoryImpl(database.savingsGoalDao(), demoModeEnabled)
    }
    val payLaterRepository: com.xemmy.mmbank.domain.repository.PayLaterRepository by lazy {
        com.xemmy.mmbank.data.repository.PayLaterRepositoryImpl(
            database = database,
            dao = database.payLaterDao(),
            demoMode = demoModeEnabled,
            transactionDao = database.transactionDao(),
            accountDao = database.accountDao(),
            transactions = transactionRepository,
            onBalanceKept = ::noteBalanceKept,
            defaultPersonProvider = { shownPreferences.defaultPerson },
        )
    }
    val billRepository: BillRepository by lazy {
        BillRepositoryImpl(database.billDao(), demoModeEnabled)
    }
    val friendRepository: FriendRepository by lazy {
        FriendRepositoryImpl(database.friendDao(), demoModeEnabled)
    }
    val splitGroupRepository: SplitGroupRepository by lazy {
        SplitGroupRepositoryImpl(database.splitGroupDao(), database.groupExpenseDao(), demoModeEnabled)
    }
    /** Logic-only Spot/Funding/Earn per-asset fetcher (zero balances filtered). */
    val binanceWalletAssets: BinanceWalletAssetsService by lazy {
        BinanceWalletAssetsService(binanceApi) { tag, t -> Diagnostics.recordError(appContext, tag, t) }
    }
    val portfolioRepository: PortfolioRepository by lazy {
        PortfolioRepositoryImpl(
            api = binanceApi,
            database = database,
            dao = database.assetBalanceDao(),
            walletDao = database.walletBalanceDao(),
            walletAssets = binanceWalletAssets,
            demoMode = demoModeEnabled,
            recordError = { tag, t -> Diagnostics.recordError(appContext, tag, t) },
        )
    }
    val ratesRepository: RatesRepository by lazy {
        RatesRepositoryImpl(forexApi, database.exchangeRateDao(), database.exchangeRateHistoryDao(), defaultCurrency)
    }

    /** Fetches the day's exchange rates while the app is open (started and stopped by the Application). */
    val ratesUpdater: RatesUpdater by lazy {
        RatesUpdater(ratesRepository, defaultCurrency, applicationScope, ::recordError)
    }

    val backupManager: BackupManager by lazy {
        BackupManager(database, preferences)
    }

    /** The opt-in weekly backup: who starts it, how it went, and what the pages show of it. */
    val autoBackup: com.xemmy.mmbank.data.backup.AutoBackup by lazy {
        com.xemmy.mmbank.data.backup.AutoBackup(
            memory = preferences,
            password = { credentialStore.autoBackupPassword },
            export = { backupManager.export(it) },
            folder = com.xemmy.mmbank.data.backup.BackupFolderFiles(appContext),
            log = ::recordError,
        )
    }

    /**
     * Executes a retention prune without moving a balance (see
     * [RetentionPruner]). Held here rather than behind `TransactionRepository`
     * for the same reason as [backupManager]: it is a whole-database operation,
     * not a ledger query.
     */
    val retentionPruner: RetentionPruner by lazy {
        RetentionPruner(database, fxProvider = ::realLedgerFx)
    }

    /**
     * [ledgerFxFlow] for the real accounts, whatever Demo mode shows: work that runs on the real ledger
     * while Demo is on must still convert real foreign-currency rows, or a prune shifts their accounts'
     * balances for good and a reminder names the wrong amount.
     */
    private suspend fun realLedgerFx(): com.xemmy.mmbank.domain.account.LedgerFx = com.xemmy.mmbank.domain.account.LedgerFx.of(
        baseCurrency = preferences.defaultCurrency,
        rates = ratesRepository.observeRates().first(),
        accountCurrencies = database.accountDao().getAll().filter { !it.isDemo }.associate { it.id to it.currencyCode },
    )

    /**
     * Everything one report reads, from one side only: the user's own rows and settings, or the samples Demo
     * mode shows. A page asks for the side that is [shown]; a reminder or the digest always for the real one.
     */
    private inner class LedgerSide(val demo: Boolean) {
        val personal get() = if (demo) demoPreferences else preferences
        suspend fun transactions() = if (demo) transactionRepository.getAllShown() else transactionRepository.getAllReal()
        suspend fun accounts() = (if (demo) accountRepository.observeActive() else accountRepository.observeActiveReal()).first()
        suspend fun bills() = (if (demo) billRepository.observeAll() else billRepository.observeAllReal()).first()
        suspend fun subscriptions() =
            (if (demo) subscriptionRepository.observeActive() else subscriptionRepository.observeActiveReal()).first()
        suspend fun goals() = (if (demo) savingsGoalRepository.observeActive() else savingsGoalRepository.observeActiveReal()).first()
        suspend fun plans() = (if (demo) payLaterRepository.observePlans() else payLaterRepository.observePlansReal()).first()
        suspend fun installments() =
            (if (demo) payLaterRepository.observeInstallments() else payLaterRepository.observeInstallmentsReal()).first()
        suspend fun fx() = if (demo) ledgerFxFlow.first() else realLedgerFx()
    }

    /** Finds the subscriptions in the ledger on screen again: the user's own, or the samples of Demo mode. */
    suspend fun rescanShownSubscriptions(): com.xemmy.mmbank.domain.repository.RescanCounts =
        with(shownSide()) { subscriptionRepository.rescan(transactions(), demo) }

    private fun ledgerSide(demo: Boolean) = LedgerSide(demo)
    private fun shownSide() = LedgerSide(demoModeEnabled.value)
    private fun realSide() = LedgerSide(demo = false)

    private val compiledRuleCache by lazy {
        CompiledRuleCache(parsingRuleRepository, applicationScope)
    }

    private val ignoredMessageCache by lazy {
        IgnoredMessageCache(ignoredMessageRepository, applicationScope, ignoredKeywordRepository)
    }

    /**
     * Client for the Gate-2 AI server -- local (on-device) or online (cloud),
     * per the user's selected mode. Timeouts are generous enough for a real
     * internet round-trip (online mode) while staying fine for an on-device
     * server (local mode). No Binance signing interceptor. Cleartext to
     * loopback is permitted by the network-security-config; LoopbackGuard
     * blocks any non-loopback host whenever local mode is selected.
     */
    private val localAiClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(40, TimeUnit.SECONDS)
            .build()
    }

    /** Gate 2's gateway to the configured AI server (local loopback, or an explicit online provider). */
    val localAiManager: LocalAiManager by lazy {
        LocalAiManager(
            context = appContext,
            readConfig = {
                LocalAiConfig(
                    enabled = preferences.aiParsingEnabled,
                    mode = preferences.aiProviderMode,
                    endpointUrl = preferences.aiEndpointUrl,
                    model = preferences.aiModelName,
                    apiKey = credentialStore.aiApiKey,
                )
            },
            httpClientFactory = { localAiClient },
        )
    }

    val ingestCapturedMessage: IngestCapturedMessageUseCase by lazy {
        IngestCapturedMessageUseCase(
            customRules = compiledRuleCache,
            transactionRepository = transactionRepository,
            onGate1Miss = ::enqueueAiParsingWorker,
            fallbackCurrencyProvider = { preferences.defaultCurrency },
            ignoredMessages = ignoredMessageCache,
            trustedEndingsProvider = ::trustedCardEndings,
        )
    }

    /** Digits of every active credit-card account's number and card endings: the endings the parser may route on. */
    private suspend fun trustedCardEndings(): Set<String> =
        database.accountDao().getActive()
            .filter { it.type == com.xemmy.mmbank.domain.model.AccountType.CREDIT_CARD }
            .flatMap { listOfNotNull(it.accountNumber) + it.cardEndings.orEmpty().split(',', ';', ' ') }
            .map { com.xemmy.mmbank.util.Digits.only(it) }
            .filter { it.length >= 4 }
            .map { it.takeLast(4) }
            .toSet()

    val bulkUpdateTransactions: BulkUpdateTransactionsUseCase by lazy {
        BulkUpdateTransactionsUseCase(transactionRepository)
    }

    /** Backs the Settings "Import & ignore messages" screen's paste box. */
    val importPastedMessages: ImportPastedMessagesUseCase by lazy {
        ImportPastedMessagesUseCase(ingestCapturedMessage, transactionRepository)
    }

    /** The one import that may be running, whether or not its page is still open. */
    val messageImports: MessageImports by lazy {
        MessageImports(applicationScope, ::recordError) { end ->
            val notice = when (end) {
                is MessageImports.State.Done -> {
                    val added = end.summary.imported
                    counted("import_finished", added, "Import finished: %1\$s payment added", "Import finished: %1\$s payments added", added.toString())
                }
                MessageImports.State.Failed -> say(
                    "vm_import_failed",
                    "The import stopped before the end. What was added is kept. Run it again to add the rest: nothing is added twice.",
                )
                else -> null
            }
            notice?.let { ledgerNotices.tryEmit(it) }
        }
    }

    /**
     * A fresh [SimpleDateFormat] per call -- it's not thread-safe, and this is
     * read from both the capture threads (notification listener / SMS
     * receiver, via [consumeAiBudget]) and the UI thread (via
     * [aiRequestsUsedToday]), so a single shared instance could corrupt under
     * concurrent access.
     */
    private fun todaysAiBudgetDayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    /**
     * Fire-and-forget: hands a Gate-1 miss to the expedited [AiParsingWorker],
     * unless today's automatic-parsing budget ([AppPreferences.aiDailyRequestLimit],
     * see [AiDailyBudget]) is already used up -- the message simply stays
     * unparsed, same as any other Gate-2 skip. Never awaited, never allowed to
     * affect the ingest pipeline's own result. Nothing is enqueued (and no
     * budget used) unless AI parsing is on and set up: WorkManager keeps the
     * message text in its own unencrypted database.
     */
    private fun enqueueAiParsingWorker(message: CapturedMessage) {
        // The plain flag first: isConfigured() also reads the encrypted credential store.
        if (!preferences.aiParsingEnabled || !localAiManager.isConfigured()) return
        // build() throws when the text is over WorkManager's 10 KB limit; that message just stays unparsed.
        val input = runCatching {
            Data.Builder().putString(AiParsingWorker.KEY_RAW_MESSAGE, message.body).build()
        }.getOrNull() ?: return
        if (!consumeAiBudget()) return
        val request = OneTimeWorkRequestBuilder<AiParsingWorker>()
            .setInputData(input)
            // Local mode talks to a loopback server that's reachable with or
            // without a WAN connection, but this constraint only delays the
            // one-shot run until *some* network is up -- cheap, and it saves
            // the online mode's HTTP call from firing while offline. The
            // worker still never retries (see its doc comment): re-sending a
            // user's raw message text to an online provider on every backoff
            // tick is a privacy cost this app doesn't take on for a
            // best-effort background parse.
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(appContext).enqueue(request)
    }

    /** True and consumed if today's automatic-parsing budget has room; false (and untouched) once it's spent. */
    fun consumeAiBudget(): Boolean {
        val today = todaysAiBudgetDayKey()
        val dayKey = preferences.aiBudgetDayKey
        val state = if (dayKey.isEmpty()) null else AiDailyBudget.State(dayKey, preferences.aiBudgetDayCount)
        if (AiDailyBudget.isExhausted(state, today, preferences.aiDailyRequestLimit)) return false
        val next = AiDailyBudget.next(state, today)
        preferences.aiBudgetDayKey = next.dayKey
        preferences.aiBudgetDayCount = next.count
        return true
    }

    /**
     * Queues the AI category step (see [AiCategoryWorker]). One unique job, kept while pending, so a
     * burst of captures or an import makes a single batch; the short delay lets the burst finish.
     * Nothing is queued unless AI is on and set up, same rule as [enqueueAiParsingWorker].
     */
    fun scheduleAiCategoryFallback(continuation: Boolean = false) {
        if (!preferences.aiParsingEnabled || !localAiManager.isConfigured()) return
        val request = OneTimeWorkRequestBuilder<com.xemmy.mmbank.data.ai.AiCategoryWorker>()
            .setInitialDelay(1, java.util.concurrent.TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            // A follow-up batch has its own name: the running job would otherwise block it.
            if (continuation) com.xemmy.mmbank.data.ai.AiCategoryWorker.MORE_WORK_NAME
            else com.xemmy.mmbank.data.ai.AiCategoryWorker.WORK_NAME,
            androidx.work.ExistingWorkPolicy.KEEP,
            request,
        )
    }

    /** Automatic Gate-2 requests consumed so far today (read-only; for Settings' "used X / limit" display). */
    fun aiRequestsUsedToday(): Int {
        val today = todaysAiBudgetDayKey()
        return if (preferences.aiBudgetDayKey == today) preferences.aiBudgetDayCount else 0
    }

    /**
     * The user moved a payment the app had guessed (shop list or keyword) to [newCategoryId]. When
     * the shop list knows the shop's type, the move is counted toward "always file this type
     * here"; see [com.xemmy.mmbank.domain.categorize.MerchantTypeRules]. Never changes a row.
     */
    fun recordCategoryCorrection(transaction: com.xemmy.mmbank.domain.model.Transaction, newCategoryId: Long?) {
        if (newCategoryId == null || newCategoryId == transaction.categoryId) return
        val wasGuess = transaction.categorySource == com.xemmy.mmbank.domain.model.AssignmentSource.DIRECTORY ||
            transaction.categorySource == com.xemmy.mmbank.domain.model.AssignmentSource.KEYWORD
        if (!wasGuess) return
        val type = com.xemmy.mmbank.domain.categorize.MerchantDirectoryMatcher
            .match(transaction.merchant, transaction.rawMessage)
            ?.takeIf { it.confidence != com.xemmy.mmbank.domain.categorize.DirectoryConfidence.LOW }
            ?.type ?: return
        val personal = if (transaction.isDemo) demoPreferences else preferences
        runCatching {
            personal.merchantTypeCorrections = com.xemmy.mmbank.domain.categorize.MerchantTypeRules
                .recordCorrection(personal.merchantTypeCorrections, type, newCategoryId)
        }
    }

    /** A real payment left with no category and no suggestion waiting: the AI step may be able to help. */
    private fun askAiAboutUnplaced(transaction: Transaction) {
        if (com.xemmy.mmbank.domain.categorize.BacklogSorter.isWaiting(transaction)) scheduleAiCategoryFallback()
    }

    /**
     * Gate 2 self-healing hook: stages a *disabled* [ParsingRule] candidate
     * generated from the AI's own extraction (see
     * [AiSelfHealingRuleGenerator]) for one-tap human approval in the Rules
     * screen. Nothing here ever writes a transaction or an enabled rule --
     * unreviewed AI output can only ever produce a pending suggestion.
     */
    fun onAiTransactionParsed(rawMessage: String, result: AiParseResult) {
        AiSelfHealingRuleGenerator.generate(rawMessage, result)?.let { candidate ->
            applicationScope.launch {
                runCatching {
                    val existing = parsingRuleRepository.observeAllReal().first()
                    if (existing.none { it.pattern == candidate.pattern }) {
                        parsingRuleRepository.save(candidate)
                    }
                }.onFailure { recordError("AppContainer.onAiTransactionParsed", it) }
            }
        }
        onAiCategorySuggested(result)
    }

    /**
     * Gate 2's category counterpart to the rule-candidate hook above: a
     * confident `category_name` match is learned as a confirmed merchant
     * mapping (backfilling any already-captured, still-uncategorized
     * transactions from that merchant); a brand-new `suggested_category` is
     * staged as a *pending* mapping instead -- surfaced for one-tap approval
     * in the Uncategorized queue, never auto-applied. No-op when the AI named
     * neither (or there's no merchant to key off of).
     */
    private fun onAiCategorySuggested(result: AiParseResult) {
        val merchant = result.merchant?.takeIf { it.isNotBlank() } ?: return
        // "Tabby" names who collected a split's payment, not what was bought: no rule for it.
        if (com.xemmy.mmbank.domain.paylater.PayLaterProviders.providerOf(merchant, null, null) != null) return
        applicationScope.launch {
            runCatching {
                LearnAiCategoryUseCase(categoryRepository)(merchant, result)
            }.onFailure { recordError("AppContainer.onAiCategorySuggested", it) }
        }
    }

    /**
     * Real-time daily budget pacing (see [DailyBudgetPacing.alertFor]): after a real debit is
     * recorded, posts a local notification if it took today past its share of the monthly budget,
     * or the month past the budget itself. A no-op while no monthly budget is configured.
     * Fire-and-forget, same as every other post-insert side effect here -- it must never affect
     * the ingest pipeline's own result.
     */
    private fun checkDailyBudgetPacing(transaction: Transaction) {
        if (!com.xemmy.mmbank.domain.ledger.CaptureAlertGate.pacesDailyBudget(transaction, System.currentTimeMillis())) return
        val monthlyBudget = preferences.monthlySpendBudget
        if (monthlyBudget <= 0.0) return

        applicationScope.launch {
            runCatching {
                val zone = ZoneId.systemDefault()
                val base = preferences.defaultCurrency
                val all = transactionRepository.getAllReal()
                val alert = DailyBudgetPacing.alertFor(
                    // As it is stored by now: capture's own matching may have hidden it from spending.
                    recorded = all.firstOrNull { it.id == transaction.id } ?: return@runCatching,
                    transactions = all,
                    monthlyBudget = BigDecimal.valueOf(monthlyBudget),
                    fixedExpenses = BigDecimal.valueOf(preferences.fixedMonthlyExpenses),
                    convert = CategoryBudgetCalculator.converter(base, ratesFromBaseExact(base)),
                    today = LocalDate.now(zone),
                    zone = zone,
                ) ?: return@runCatching
                BudgetNotificationHelper.postOverspendAlert(appContext, transaction.merchant, alert, base)
            }.onFailure { recordError("AppContainer.checkDailyBudgetPacing", it) }
        }
    }

    /**
     * Per-category cap check (see [CategoryBudgetCalculator]): after a real,
     * categorized debit is recorded, compares the month-to-date spend of that
     * category and of each parent above it (sub-categories included) against its
     * [com.xemmy.mmbank.domain.model.Category.monthlyCap] and notifies the first
     * time it reaches 80% and again the first time it passes 100%. A no-op for
     * uncategorized rows or when neither the category nor a parent has a cap.
     *
     * Independent of [checkDailyBudgetPacing]: that one paces total
     * discretionary spend per day, this one guards one category's monthly
     * envelope. Both hang off the same post-insert hook and both are
     * fire-and-forget -- neither may affect the ingest result.
     */
    /** Stored forex rates quoted per 1 [base], exact -- the shape [CategoryBudgetCalculator.converter] takes. */
    private suspend fun ratesFromBaseExact(base: String): Map<String, java.math.BigDecimal> =
        ratesRepository.observeRates().first()
            .filter { it.baseCode.equals(base, ignoreCase = true) }
            .associate { it.quoteCode.uppercase() to it.rate }

    private fun checkCategoryBudget(transaction: Transaction) {
        if (!com.xemmy.mmbank.domain.ledger.CaptureAlertGate.checksCategoryCap(transaction, System.currentTimeMillis())) return
        val categoryId = transaction.categoryId ?: return

        applicationScope.launch {
            runCatching {
                val categories = categoryRepository.observeAll().first()
                // A parent's cap covers its sub-categories, so this row counts toward each of them.
                val affected = CategoryHierarchy.selfAndAncestorIds(categories, categoryId)
                if (categories.none { it.id in affected && it.monthlyCap != null }) return@runCatching

                val zone = ZoneId.systemDefault()
                val day = Instant.ofEpochMilli(transaction.timestampMillis).atZone(zone).toLocalDate()
                val base = preferences.defaultCurrency
                // The same statuses the Budgets screen shows, for the month the row falls in.
                val statuses = BudgetStatusBuilder.build(
                    categories = categories,
                    transactions = transactionRepository.getAllReal(),
                    baseCurrency = base,
                    convert = CategoryBudgetCalculator.converter(base, ratesFromBaseExact(base)),
                    today = day,
                    zone = zone,
                    rollover = preferences.budgetRollover,
                ).statuses
                // Locale.US explicitly: the default locale would render these
                // digits Arabic-Indic on an Arabic device, so the same month
                // would key differently depending on system language.
                val monthKey = String.format(Locale.US, "%04d-%02d", day.year, day.monthValue)
                val alerted = preferences.categoryBudgetAlerts
                val pending = CategoryBudgetCalculator.pendingAlerts(statuses, affected, monthKey, alerted)
                if (pending.isEmpty()) return@runCatching

                // Keep only this month's keys, so the set can't grow without bound.
                preferences.categoryBudgetAlerts = alerted.filterTo(mutableSetOf()) { it.contains(":$monthKey:") } + pending.keys
                pending.values.forEach { CategoryBudgetNotificationHelper.postCapAlert(appContext, it, base) }
            }.onFailure { recordError("AppContainer.checkCategoryBudget", it) }
        }
    }

    /**
     * Opt-in "unusual charge" notification (see [SpendAnomalyDetector]):
     * after a live capture lands, judges it against that merchant's own
     * earlier purchases and notifies when it's far above the usual. Gated by
     * [SpendAnomalyDetector.shouldAlert] -- toggle on, SMS/push only (never a
     * pasted backlog or a manual entry), and fresh -- and scoped to one
     * merchant via an indexed query. Fire-and-forget like the other hooks.
     */
    private fun checkUnusualCharge(transaction: Transaction) {
        if (!SpendAnomalyDetector.shouldAlert(transaction, System.currentTimeMillis(), preferences.unusualChargeAlertsEnabled)) return
        val merchant = transaction.merchant?.trim()?.takeIf { it.isNotBlank() } ?: return
        applicationScope.launch {
            runCatching {
                val history = transactionRepositoryImpl.spendHistoryForMerchant(merchant)
                val anomaly = SpendAnomalyDetector.evaluate(transaction, history) ?: return@runCatching
                UnusualChargeNotificationHelper.post(appContext, anomaly)
            }.onFailure { recordError("AppContainer.checkUnusualCharge", it) }
        }
    }

    /**
     * The opt-in "big spending day" alert (H5): after a live purchase is captured, today's net spending
     * against the daily average of the last year ([com.xemmy.mmbank.domain.advice.SpendAlert]), real rows
     * only, at most once a day. The day is recorded only when the notification can actually be shown.
     */
    private fun checkSpendDay(transaction: Transaction) {
        val now = System.currentTimeMillis()
        if (transaction.isDemo) return
        if (!com.xemmy.mmbank.domain.advice.SpendAlert.checks(transaction, now, preferences.spendDayAlertsEnabled)) return
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        if (preferences.spendDayAlertLastDay == today.toEpochDay()) return
        applicationScope.launch {
            runCatching {
                val base = preferences.defaultCurrency
                val ratesFromBase = ratesRepository.observeRates().first()
                    .filter { it.baseCode.equals(base, ignoreCase = true) }
                    .associate { it.quoteCode.uppercase() to it.rate.toDouble() }
                val day = com.xemmy.mmbank.domain.advice.SpendAlert.measure(
                    transactions = transactionRepository.getAllReal(),
                    toBase = { tx -> CurrencyMath.toBase(tx.amount.toDouble(), tx.currencyCode, base, ratesFromBase) },
                    today = today,
                    zone = zone,
                )
                val sentToday = preferences.spendDayAlertLastDay == today.toEpochDay()
                if (!com.xemmy.mmbank.domain.advice.SpendAlert.shouldAlert(day, sentToday)) return@runCatching
                if (!com.xemmy.mmbank.util.NotificationPermission.granted(appContext)) return@runCatching
                preferences.spendDayAlertLastDay = today.toEpochDay()
                com.xemmy.mmbank.util.NudgeNotificationHelper.postSpendDay(appContext, day, base)
            }.onFailure { recordError("AppContainer.checkSpendDay", it) }
        }
    }

    /**
     * The payday reminder on the very day the salary lands, not the morning after: any fresh, live, real
     * money in is checked ([sendPaydayReminder] knows a salary from a refund). At night it waits for the morning.
     */
    private fun checkPayday(transaction: Transaction) {
        val now = System.currentTimeMillis()
        if (!com.xemmy.mmbank.domain.advice.PaydayReminder.checks(transaction, now, preferences.paydayRemindersEnabled)) return
        if (com.xemmy.mmbank.domain.notify.ReminderHours.isQuiet(java.time.LocalTime.now())) return
        applicationScope.launch {
            runCatching { sendPaydayReminder() }.onFailure { recordError("AppContainer.checkPayday", it) }
        }
    }

    /**
     * The opt-in new-payment alert (L7, 0.182.0): a live purchase captured with no category gets a
     * notification with up to two category buttons ([com.xemmy.mmbank.domain.notify.NewPaymentAlert]).
     * Waits a moment first, then re-reads the row: capture's own matching (a Pay Later payment taking
     * its purchase's category) may have filed it already. Real rows only.
     */
    private fun checkNewPayment(transaction: Transaction) {
        val alert = com.xemmy.mmbank.domain.notify.NewPaymentAlert
        if (!alert.shouldSend(transaction, System.currentTimeMillis(), preferences.newPaymentAlertsEnabled)) return
        applicationScope.launch {
            runCatching {
                kotlinx.coroutines.delay(alert.SETTLE_MILLIS)
                val history = transactionRepository.getAllReal()
                val fresh = history.firstOrNull { it.id == transaction.id } ?: return@runCatching
                val now = System.currentTimeMillis()
                if (!alert.shouldSend(fresh, now, preferences.newPaymentAlertsEnabled)) return@runCatching
                if (!com.xemmy.mmbank.util.NotificationPermission.granted(appContext)) return@runCatching
                val choices = alert.choices(fresh, categoryRepository.observeAll().first(), history, now)
                com.xemmy.mmbank.util.NewPaymentNotificationHelper.post(appContext, fresh, choices, preferences.hideBalances)
            }.onFailure { recordError("AppContainer.checkNewPayment", it) }
        }
    }

    /**
     * Files a real payment under [categoryId] from a pick outside the app (the new-payment alert's
     * buttons), the same way a pick in the app does: the row, its whole Pay Later split, and, unless
     * it is a row of a split or a payment to a provider like Tabby, the shop's category rule (which
     * back-fills that shop's other unsorted payments). False when the row or category is gone.
     */
    suspend fun fileCategoryChoice(transactionId: Long, categoryId: Long): Boolean {
        val transaction = transactionRepository.getAllReal().firstOrNull { it.id == transactionId } ?: return false
        if (categoryRepository.getById(categoryId) == null) return false
        transactionRepository.setCategory(transaction.id, categoryId)
        val inSplit = payLaterRepository.refileSplitOf(transaction.id, categoryChanged = true, personChanged = false)
        if (com.xemmy.mmbank.domain.paylater.PayLaterAttribution.learnsMerchantRule(transaction, inSplit)) {
            transaction.merchant?.takeIf { it.isNotBlank() }?.let { merchant ->
                recordCategoryCorrection(transaction, categoryId)
                categoryRepository.learnMapping(merchant, categoryId)
            }
        }
        return true
    }

    /**
     * Keeps the subscription table current without being asked. After a real
     * debit lands, runs a full [com.xemmy.mmbank.domain.intelligence.SubscriptionRescan]
     * over the real ledger, so a newly-started subscription, a moved renewal
     * date or a price change shows up on its own instead of waiting for the
     * user to tap "Scan", and an unambiguous new charge joins the user-owned
     * row it belongs to. One code path for capture and the Scan button.
     */
    /** A captured debit that is the next Tabby installment of an open plan marks it paid rather than double counting. */
    private fun matchPayLaterInstallment(transaction: Transaction) {
        if (transaction.kind != TransactionKind.SPEND || transaction.excludeFromStats) return
        applicationScope.launch {
            runCatching {
                val plans = payLaterRepository.observePlansReal().first()
                val installments = payLaterRepository.observeInstallmentsReal().first()
                val matcher = com.xemmy.mmbank.domain.paylater.PayLaterAutoMatch
                // Already recorded with "Pay": the bank's message takes that row's place instead of being a second payment.
                val recordedIds = installments.filter { matcher.paidAround(it, transaction) }.mapNotNull { it.paymentTransactionId }.toSet()
                val recorded = if (recordedIds.isEmpty()) {
                    emptyMap()
                } else {
                    transactionRepository.getAllReal().filter { it.id in recordedIds }.associateBy { it.id }
                }
                val already = matcher.matchRecorded(plans, installments, recorded, transaction)
                if (already != null) {
                    payLaterRepository.replaceRecordedPayment(already.installment.id, transaction.id, transaction.timestampMillis)
                } else {
                    matcher.match(plans, installments, transaction)?.let {
                        payLaterRepository.matchInstallment(it.installment.id, transaction.id, transaction.timestampMillis)
                    }
                }
            }.onFailure { recordError("AppContainer.matchPayLaterInstallment", it) }
        }
    }

    /** A captured loan instalment ("payment ... in respect of financing facility ref ...") is linked to its LOAN account. */
    private fun matchLoanPayment(transaction: Transaction) {
        if (transaction.kind != TransactionKind.SPEND ||
            !com.xemmy.mmbank.domain.intelligence.LoanPayment.isLoanPayment(transaction.merchant, transaction.rawMessage, transaction.sender)
        ) return
        applicationScope.launch {
            runCatching {
                val accounts = accountRepository.observeActiveReal().first()
                com.xemmy.mmbank.domain.account.LoanAutoMatch.match(accounts, transaction)?.let {
                    transactionRepository.setLoanAccount(transaction.id, it)
                }
            }.onFailure { recordError("AppContainer.matchLoanPayment", it) }
        }
    }

    /**
     * One-time pass (0.145.0) for loan payments captured before they were recognised: the row gets the
     * name "Loan payment" when it has none, the Loans category when nothing the user chose is there,
     * and is linked to its LOAN account. A category the user picked is never touched. The linking part
     * runs once more after 0.185.0, for loans added since.
     */
    fun fileLoanPaymentsOnce() {
        if (preferences.loanPaymentsFiled && preferences.loanPaymentsLinked) return
        applicationScope.launch {
            runCatching {
                if (!preferences.loanPaymentsFiled) {
                    nameOldLoanPayments()
                    preferences.loanPaymentsFiled = true
                }
                linkMissingLoanPayments()
                preferences.loanPaymentsLinked = true
            }.onFailure { recordError("AppContainer.fileLoanPaymentsOnce", it) }
        }
    }

    /** One-time pass (0.206.0): Tabby top-ups and card payments captured as spending and income. */
    fun fileTabbyMovesOnce() {
        if (preferences.tabbyMovesFiled) return
        applicationScope.launch {
            runCatching {
                ledgerRepository.fileTabbyMoves()
                preferences.tabbyMovesFiled = true
            }.onFailure { recordError("AppContainer.fileTabbyMovesOnce", it) }
        }
    }

    private suspend fun nameOldLoanPayments() {
        val loansId = categoryRepository.findCategoryIdByName("Loans")
        transactionRepository.getAllReal()
            .filter { it.kind == TransactionKind.SPEND && it.direction == TransactionDirection.DEBIT }
            .filter { com.xemmy.mmbank.domain.intelligence.LoanPayment.isLoanPayment(it.merchant, it.rawMessage, it.sender) }
            .forEach { tx ->
                val userPicked = tx.categorySource == com.xemmy.mmbank.domain.model.AssignmentSource.USER
                val updated = tx.copy(
                    merchant = tx.merchant?.takeIf { it.isNotBlank() } ?: com.xemmy.mmbank.domain.intelligence.LoanPayment.MERCHANT,
                    spendingCategory = if (userPicked) tx.spendingCategory else com.xemmy.mmbank.domain.model.SpendingCategory.LOANS,
                    categoryId = if (userPicked) tx.categoryId else loansId ?: tx.categoryId,
                    categorySource = if (userPicked) tx.categorySource else com.xemmy.mmbank.domain.model.AssignmentSource.KEYWORD,
                )
                if (updated != tx) transactionRepository.update(updated)
            }
    }

    /**
     * A loan was added or edited: links the payments captured before it could match. Until they are
     * linked they look like a monthly subscription, and the instalment is planned twice.
     */
    fun linkLoanPayments() {
        applicationScope.launch {
            runCatching { linkMissingLoanPayments() }.onFailure { recordError("AppContainer.linkLoanPayments", it) }
        }
    }

    private suspend fun linkMissingLoanPayments() {
        val links = com.xemmy.mmbank.domain.account.LoanAutoMatch.missingLinks(
            accounts = accountRepository.observeActiveReal().first(),
            transactions = transactionRepository.getAllReal(),
        )
        links.forEach { (transactionId, loanAccountId) -> transactionRepository.setLoanAccount(transactionId, loanAccountId) }
        // Payments that now belong to a loan stop being a detected subscription; so do ones linked before 0.185.0.
        subscriptionRescanRequests.trySend(Unit)
    }

    /** Marks the bill this payment pays, by its company or by the payee the user once picked. */
    private fun matchBill(transaction: Transaction) {
        if (transaction.isDemo || transaction.merchant.isNullOrBlank()) return
        applicationScope.launch {
            runCatching {
                val bills = billRepository.observeAllReal().first()
                com.xemmy.mmbank.domain.intelligence.BillAutoMatch.match(bills, transaction)?.let { billRepository.save(it) }
            }.onFailure { recordError("AppContainer.matchBill", it) }
        }
    }

    /** The provider receipt arrived after the bank SMS: move the payment to the numbered line's bill. */
    private fun reassignProviderBill(transaction: Transaction) {
        applicationScope.launch {
            runCatching {
                val bills = billRepository.observeAllReal().first()
                com.xemmy.mmbank.domain.intelligence.BillAutoMatch.reassign(bills, transaction).forEach { billRepository.save(it) }
            }.onFailure { recordError("AppContainer.reassignProviderBill", it) }
        }
    }

    /** Rows the opt-in history prune keeps whatever their age (see [TransactionRetentionPlanner.protectedIds]). */
    suspend fun retentionProtectedIds(): Set<Long> {
        val installments = payLaterRepository.observeInstallmentsReal().first()
        val plans = payLaterRepository.observePlansReal().first()
        return com.xemmy.mmbank.domain.ai.TransactionRetentionPlanner.protectedIds(
            subscriptionCharges = subscriptionRepository.links().map { it.transactionId },
            payLaterRows = installments.mapNotNull { it.paymentTransactionId } + plans.mapNotNull { it.sourceTransactionId },
            labelledRows = labelRepository.observeLinks().first().map { it.transactionId },
        )
    }

    private fun refreshSubscriptionForMerchant(transaction: Transaction) {
        if (transaction.kind != TransactionKind.SPEND || transaction.excludeFromStats) return
        subscriptionRescanRequests.trySend(Unit)
    }

    /**
     * Capture-time rescans, one at a time. CONFLATED: a burst of captures (a pasted backlog of
     * fifty messages) leaves at most one rescan waiting behind the running one, and that one
     * reads the ledger when it starts, so it sees every row the burst added. Each waits a moment
     * first, so an import doesn't re-check the whole ledger after every second message.
     */
    private val subscriptionRescanRequests = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
        .also { requests ->
            applicationScope.launch {
                for (request in requests) {
                    kotlinx.coroutines.delay(RESCAN_SETTLE_MILLIS)
                    runCatching {
                        subscriptionRepository.rescan(transactionRepository.getAllReal(), demo = false)
                    }.onFailure { recordError("AppContainer.refreshSubscriptionForMerchant", it) }
                }
            }
        }

    /**
     * The four opt-in daily checks (Settings → Notifications). Each is planned only while its switch is
     * on, runs at about 9 in the morning and never speaks at night ([com.xemmy.mmbank.data.notify.ReminderSchedule]).
     */
    fun setSubscriptionRemindersEnabled(enabled: Boolean) {
        preferences.subscriptionRemindersEnabled = enabled
        planReminder(enabled, SubscriptionReminderWorker.WORK_NAME, SubscriptionReminderWorker::class.java)
    }

    fun setBillRemindersEnabled(enabled: Boolean) {
        preferences.billRemindersEnabled = enabled
        planReminder(enabled, BillReminderWorker.WORK_NAME, BillReminderWorker::class.java)
    }

    fun setWeeklyDigestEnabled(enabled: Boolean) {
        preferences.weeklyDigestNotificationsEnabled = enabled
        planReminder(enabled, WeeklyDigestWorker.WORK_NAME, WeeklyDigestWorker::class.java)
    }

    fun setPaydayRemindersEnabled(enabled: Boolean) {
        preferences.paydayRemindersEnabled = enabled
        planReminder(enabled, PaydayReminderWorker.WORK_NAME, PaydayReminderWorker::class.java)
    }

    /** Plans the checks whose switch is on, if they aren't already. Called at every app start. */
    fun ensureReminders() {
        if (preferences.subscriptionRemindersEnabled) planReminder(true, SubscriptionReminderWorker.WORK_NAME, SubscriptionReminderWorker::class.java)
        if (preferences.billRemindersEnabled) planReminder(true, BillReminderWorker.WORK_NAME, BillReminderWorker::class.java)
        if (preferences.weeklyDigestNotificationsEnabled) planReminder(true, WeeklyDigestWorker.WORK_NAME, WeeklyDigestWorker::class.java)
        if (preferences.paydayRemindersEnabled) planReminder(true, PaydayReminderWorker.WORK_NAME, PaydayReminderWorker::class.java)
    }

    private fun planReminder(on: Boolean, name: String, worker: Class<out com.xemmy.mmbank.data.notify.ReminderWorker>) {
        val schedule = com.xemmy.mmbank.data.notify.ReminderSchedule
        runCatching { if (on) schedule.ensure(appContext, name, worker) else schedule.cancel(appContext, name) }
            .onFailure { recordError("AppContainer.planReminder", it) }
    }

    /** Turns the opt-in "big spending day" alert on or off. It runs on capture, so nothing is scheduled. */
    fun setSpendDayAlertsEnabled(enabled: Boolean) {
        preferences.spendDayAlertsEnabled = enabled
    }

    /** Turns the opt-in weekly automatic backup on (folder + password chosen) or off. */
    fun setAutoBackup(enabled: Boolean, folderUri: String = preferences.autoBackupFolderUri, password: String? = null) {
        if (enabled) {
            preferences.autoBackupFolderUri = folderUri
            if (password != null) credentialStore.autoBackupPassword = password
            preferences.autoBackupEnabled = true
            ensureAutoBackupWork()
        } else {
            preferences.autoBackupEnabled = false
            credentialStore.autoBackupPassword = null
            runCatching {
                WorkManager.getInstance(appContext).cancelUniqueWork(com.xemmy.mmbank.data.backup.AutoBackupWorker.WORK_NAME)
            }.onFailure { recordError("AppContainer.setAutoBackup", it) }
        }
        autoBackup.refresh()
    }

    /** Re-arms the daily automatic-backup check if it's on. Idempotent (unique work with KEEP). */
    fun ensureAutoBackupWork() {
        if (!preferences.autoBackupEnabled) return
        runCatching {
            WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
                com.xemmy.mmbank.data.backup.AutoBackupWorker.WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<com.xemmy.mmbank.data.backup.AutoBackupWorker>(1, TimeUnit.DAYS).build(),
            )
        }.onFailure { recordError("AppContainer.ensureAutoBackupWork", it) }
    }

    /**
     * Whether today is a payday to remind about, and the amount to suggest
     * ([com.xemmy.mmbank.domain.advice.PaydayReminder]). Payday is the salary seen landing in the real
     * ledger, else the manual payday from the money profile. Null when there is nothing to send.
     */
    private suspend fun paydayReminderDue(today: LocalDate): com.xemmy.mmbank.domain.advice.PaydayReminder.Due? {
        val zone = ZoneId.systemDefault()
        val reminder = com.xemmy.mmbank.domain.advice.PaydayReminder
        val lastSent = preferences.paydayReminderLastSentDay.takeIf { it >= 0 }?.let(LocalDate::ofEpochDay)
        val pattern = com.xemmy.mmbank.domain.intelligence.CashFlowForecaster.detectIncomePattern(
            transactionRepository.getAllReal(),
            preferences.defaultCurrency,
        )
        val landed = pattern?.lastFullPayMillis?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        val payday = reminder.due(today, preferences.paycheckDayOfMonth.takeIf { it in 1..31 }, landed, lastSent) ?: return null
        val amount = runCatching { reminder.suggestedAmount(adviceSnapshot(realSide())) }
            .onFailure { recordError("AppContainer.paydayReminderDue", it) }
            .getOrNull()
        return com.xemmy.mmbank.domain.advice.PaydayReminder.Due(payday, amount)
    }

    private val paydayLock = kotlinx.coroutines.sync.Mutex()

    /** Sends the payday reminder if one is due. The day is remembered only once it was really shown. */
    suspend fun sendPaydayReminder() = paydayLock.withLock {
        if (!com.xemmy.mmbank.util.NotificationPermission.granted(appContext)) return@withLock
        val today = LocalDate.now()
        val due = paydayReminderDue(today) ?: return@withLock
        if (com.xemmy.mmbank.util.NudgeNotificationHelper.postPayday(appContext, due.amount, preferences.defaultCurrency)) {
            preferences.paydayReminderLastSentDay = today.toEpochDay()
        }
    }

    /**
     * The Money coach's top card for the weekly digest, worded with the base currency
     * ([com.xemmy.mmbank.domain.advice.AdviceEngine.forDigest]). Never stops the digest: any failure is
     * recorded and the digest goes out without it.
     */
    private suspend fun digestTopAdvice(): String? = runCatching {
        val base = preferences.defaultCurrency
        val advice = com.xemmy.mmbank.domain.advice.AdviceEngine.forDigest(
            adviceSnapshot(realSide()),
            com.xemmy.mmbank.domain.advice.AdviceDismissals.decode(preferences.adviceDismissalsRaw),
            System.currentTimeMillis(),
        ) ?: return@runCatching null
        val money = com.xemmy.mmbank.util.AlertMoney.now(appContext)
        appContext.adviceWording { money.of(it, base) }.render(advice).title
    }.onFailure { recordError("AppContainer.digestTopAdvice", it) }.getOrNull()

    /**
     * This week's [WhatChangedDigest] for the notification, from the real
     * ledger -- including a "capture looks quiet" line, because the weekly
     * digest is the only background check capture health gets (the battery
     * managers that kill the listener kill other workers too).
     */
    suspend fun buildWeeklyDigest(): WhatChangedDigest.Digest? {
        val transactions = transactionRepository.getAllReal()
        val base = preferences.defaultCurrency
        val ratesFromBase = ratesRepository.observeRates().first()
            .filter { it.baseCode.equals(base, ignoreCase = true) }
            .associate { it.quoteCode.uppercase() to it.rate.toDouble() }
        val now = System.currentTimeMillis()
        val health = captureHealthNow(transactions, now)
        val digest = WhatChangedDigest.build(
            transactions = transactions,
            categories = categoryRepository.observeAll().first(),
            subscriptions = subscriptionRepository.observeActiveReal().first(),
            upcoming = realUpcomingPayments(transactions),
            toBase = { tx -> CurrencyMath.toBase(tx.amount.toDouble(), tx.currencyCode, base, ratesFromBase) },
            baseCurrency = base,
            today = LocalDate.now(),
            captureQuietDays = health.takeIf { it.state == CaptureHealthEvaluator.State.QUIET }?.quietDays,
            capConvert = CategoryBudgetCalculator.converter(base, ratesFromBaseExact(base)),
            rolloverBudgets = preferences.budgetRollover,
        ) ?: return null
        return WhatChangedDigest.withTopAdvice(digest, digestTopAdvice())
    }

    /**
     * Turns the opt-in transaction-retention prune on or off, scheduling or
     * cancelling [TransactionRetentionWorker]. `months <= 0` disables it (and
     * cancels any scheduled run); nothing is ever scheduled at a value of 0,
     * matching [setSubscriptionRemindersEnabled]'s off-by-default posture.
     */
    fun setTransactionRetentionMonths(months: Int) {
        preferences.transactionRetentionMonths = months
        if (months > 0) ensureTransactionRetentionWork() else cancelTransactionRetentionWork()
    }

    /**
     * Re-arms the weekly prune if a retention window is set. Idempotent
     * (unique work with KEEP), so calling it on every app start just confirms
     * the existing schedule rather than resetting its period.
     */
    fun ensureTransactionRetentionWork() {
        if (preferences.transactionRetentionMonths <= 0) return
        runCatching {
            WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
                TransactionRetentionWorker.WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<TransactionRetentionWorker>(7, TimeUnit.DAYS).build(),
            )
        }.onFailure { recordError("AppContainer.ensureTransactionRetentionWork", it) }
    }

    private fun cancelTransactionRetentionWork() {
        runCatching {
            WorkManager.getInstance(appContext).cancelUniqueWork(TransactionRetentionWorker.WORK_NAME)
        }.onFailure { recordError("AppContainer.cancelTransactionRetentionWork", it) }
    }

    private val userActions: UserActions by lazy {
        UserActions(applicationScope, ::recordError) {
            ledgerNotices.tryEmit(say("action_failed", "That didn't work. Please try again."))
        }
    }

    /**
     * Every change a user asks for goes through here ([UserActions]): it is finished even if the page is
     * left, and a failure is logged and said. `await()` it only to act on the outcome.
     */
    fun <T> userAction(what: String, block: suspend () -> T): Deferred<Result<T>> = userActions.run(what, block)

    /** Restoring, exporting and Demo mode: one at a time, finished even if the page is left. */
    val pageWork: PageWork by lazy { PageWork(applicationScope, ::recordError) { ledgerNotices.tryEmit(it) } }

    /** What a page says when [pageWork] is still busy with something else. */
    fun stillBusy(): String = say("work_still_busy", "Still busy with something else. Try again in a moment.")

    /** Why a file couldn't be saved, and what to do; the storage app's own words are in the error log. */
    fun exportFailed(e: Throwable): String =
        say("vm_export_failed", "Couldn't save the file. %1\$s", com.xemmy.mmbank.domain.backup.SaveFailure.of(e).text(say))

    /** Why the AI server gave no answer, and what to do; its raw error is in the error log. */
    fun aiFailed(what: String, e: Throwable): String {
        recordError(what, e)
        val online = preferences.aiProviderMode == com.xemmy.mmbank.domain.ai.AiProviderMode.ONLINE
        return com.xemmy.mmbank.ui.util.aiErrorText(e, online, say)
    }

    /** Records a non-fatal exception (e.g. one caught instead of crashing a screen). */
    fun recordError(tag: String, throwable: Throwable) = Diagnostics.recordError(appContext, tag, throwable)

    /**
     * Runs [block] in the app's own scope, for work that must finish after the screen that asked
     * for it has gone (a closed detail sheet's lessons, 0.181.0). Failures are logged under [what].
     */
    fun launchInApp(what: String, block: suspend () -> Unit) {
        applicationScope.launch {
            runCatching { block() }.onFailure { recordError(what, it) }
        }
    }

    /**
     * Everything about to be paid from the real ledger, whatever Demo mode shows: what the reminders and
     * the weekly digest speak about. The screens' list is [upcomingPayments].
     */
    private suspend fun realUpcomingPayments(
        transactions: List<Transaction>? = null,
        /**
         * False while the reminders for bills and loans are switched off. A subscription that is also a
         * bill is listed once, as the bill, so without this nobody would remind of it.
         */
        withBillsAndLoans: Boolean = true,
    ): List<com.xemmy.mmbank.domain.intelligence.UpcomingPayments.Item> {
        val rows = transactions ?: transactionRepository.getAllReal()
        val accounts = accountRepository.observeActiveReal().first()
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        val fx = realLedgerFx()
        return com.xemmy.mmbank.domain.intelligence.UpcomingPayments.build(
            bills = if (withBillsAndLoans) billRepository.observeAllReal().first() else emptyList(),
            subscriptions = subscriptionRepository.observeActiveReal().first(),
            cards = com.xemmy.mmbank.domain.account.CardPaymentReminders.build(accounts, rows, fxLedgerEntries(rows, fx), today, fx, zone),
            today = today,
            zone = zone,
            payLater = com.xemmy.mmbank.domain.paylater.PayLaterSummary.unpaid(
                payLaterRepository.observePlansReal().first(),
                payLaterRepository.observeInstallmentsReal().first(),
                today,
                zone,
            ),
            loans = if (withBillsAndLoans) com.xemmy.mmbank.domain.advice.LoanSchedule.due(accounts, rows, today, zone) else emptyList(),
        )
    }

    /** The reminders of payments about to be due, and taking them away again once they are paid. */
    val paymentAlerts: com.xemmy.mmbank.data.notify.PaymentAlerts by lazy {
        com.xemmy.mmbank.data.notify.PaymentAlerts(
            appContext, preferences,
            upcoming = { realUpcomingPayments(withBillsAndLoans = preferences.billRemindersEnabled) },
            transactions = { transactionRepository.getAllReal() },
        )
    }

    /**
     * Takes an alert away soon after what it was about is done: a bill marked paid or matched to its bank
     * message, a payment filed in the app, a charge deleted. Costs nothing while no such alert is showing.
     * Called once from the Application.
     */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    fun startAlertCleanup() {
        applicationScope.launch {
            runCatching { com.xemmy.mmbank.util.AlertChannel.refreshNames(appContext) }
                .onFailure { recordError("AppContainer.refreshNames", it) }
            kotlinx.coroutines.flow.combine(
                transactionRepository.observeChanges(),
                billRepository.observeAllReal(),
                subscriptionRepository.observeActiveReal(),
                accountRepository.observeActiveReal(),
                payLaterRepository.observeInstallmentsReal(),
            ) { _, _, _, _, _ -> }
                .debounce(1_500)
                .collect {
                    runCatching { paymentAlerts.clearSettled() }.onFailure { recordError("AppContainer.startAlertCleanup", it) }
                }
        }
    }

    /** The ledger rows every balance is built from, with foreign-currency rows converted (see [ledgerFxFlow]). */
    private fun fxLedgerEntries(
        transactions: List<Transaction>,
        fx: com.xemmy.mmbank.domain.account.LedgerFx,
    ): List<com.xemmy.mmbank.domain.account.AccountBalanceCalculator.LedgerEntry> {
        val entries = transactions.map {
            com.xemmy.mmbank.domain.account.AccountBalanceCalculator.LedgerEntry(
                accountId = it.accountId,
                amount = it.amount,
                currencyCode = it.currencyCode,
                direction = it.direction,
                historyOnly = it.historyOnly,
            )
        }
        return fx.apply(entries)
    }

    private fun captureHealthNow(transactions: List<Transaction>, now: Long): CaptureHealthEvaluator.Health =
        CaptureHealthEvaluator.evaluate(
            CaptureHealthEvaluator.Inputs(
                notificationAccess = CaptureAccess.notificationAccess(appContext),
                smsPermission = CaptureAccess.sms(appContext),
                batteryExempt = CaptureAccess.batteryExempt(appContext),
                lastListenerEventAt = preferences.captureLastEventAt,
                listenerConnectedAt = preferences.captureListenerConnectedAt,
                listenerDisconnectedAt = preferences.captureListenerDisconnectedAt,
                captures = CaptureHealthEvaluator.capturesOf(transactions),
                snoozedUntil = 0L,
                now = now,
            ),
        )

    /**
     * Gathers everything the advice rules read and joins it ([com.xemmy.mmbank.domain.advice.AdviceAssembler])
     * for the pages: over the samples while Demo mode is on. Balances come from the same ledger every screen
     * uses. [profile] lets the profile page show what a change would do before it is saved.
     */
    suspend fun buildAdviceSnapshot(
        profile: com.xemmy.mmbank.domain.advice.AdviceProfile,
    ): com.xemmy.mmbank.domain.advice.AdviceSnapshot = adviceSnapshot(shownSide(), profile)

    private suspend fun adviceSnapshot(
        side: LedgerSide,
        profile: com.xemmy.mmbank.domain.advice.AdviceProfile =
            com.xemmy.mmbank.domain.advice.AdviceProfile.decode(side.personal.adviceProfileRaw),
    ): com.xemmy.mmbank.domain.advice.AdviceSnapshot {
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        val base = preferences.defaultCurrency
        val transactions = side.transactions()
        val accounts = side.accounts()
        val fx = side.fx()
        val entries = fxLedgerEntries(transactions, fx)
        val net = com.xemmy.mmbank.domain.account.AccountBalanceCalculator.netByAccount(entries)
        val ratesFromBase = ratesRepository.observeRates().first()
            .filter { it.baseCode.equals(base, ignoreCase = true) }
            .associate { it.quoteCode.uppercase() to it.rate.toDouble() }
        val lastBackup = preferences.lastBackupAt
        return com.xemmy.mmbank.domain.advice.AdviceAssembler.assemble(
            com.xemmy.mmbank.domain.advice.AdviceAssembler.Inputs(
                transactions = transactions,
                categories = categoryRepository.observeAll().first(),
                accounts = accounts.map {
                    com.xemmy.mmbank.domain.advice.AdviceAssembler.AccountBalance(
                        it,
                        com.xemmy.mmbank.domain.account.AccountBalanceCalculator.balanceOf(it, net),
                    )
                },
                cards = com.xemmy.mmbank.domain.account.CardPaymentReminders.build(accounts, transactions, entries, today, fx),
                bills = side.bills(),
                subscriptions = side.subscriptions(),
                payLater = com.xemmy.mmbank.domain.paylater.PayLaterSummary.unpaid(side.plans(), side.installments(), today, zone),
                goals = side.goals(),
                baseCurrency = base,
                toBase = { amount, currency -> CurrencyMath.toBase(amount, currency, base, ratesFromBase) },
                profile = profile,
                manualPaydayOfMonth = side.personal.paycheckDayOfMonth.takeIf { it in 1..31 },
                // The samples were not captured, so nothing can be missing from them.
                captureHealthy = side.demo || captureHealthNow(transactions, now).state == CaptureHealthEvaluator.State.HEALTHY,
                daysSinceBackup = if (lastBackup > 0L) (now - lastBackup) / (24L * 60 * 60 * 1000) else null,
                today = today,
                zone = zone,
                closedMonths = side.personal.closedMonths,
            ),
        )
    }

    /**
     * Everything the Data-health page shows (Money coach H4), over the rows on screen: the advice's own
     * confidence and learning plus the checks that live on other screens. One source, so the page,
     * the counts on Activity, Bills and the Integrity check never disagree on what is counted.
     */
    suspend fun buildDataHealth(): com.xemmy.mmbank.domain.advice.DataHealth.Report {
        val side = shownSide()
        val snapshot = adviceSnapshot(side)
        val transactions = side.transactions()
        val fixes = snapshot.confidence.fixes
        val lastBackup = preferences.lastBackupAt
        val now = System.currentTimeMillis()
        val inputs = com.xemmy.mmbank.domain.advice.DataHealth.Inputs(
            captureHealthy = fixes.none { it.kind == com.xemmy.mmbank.domain.advice.FixKind.CAPTURE },
            rowsNeedingAccount = transactions.count { it.needsAccount },
            toReview = com.xemmy.mmbank.domain.advice.DataHealth.toReviewCount(transactions),
            captureDuplicates = com.xemmy.mmbank.domain.ledger.CaptureDuplicateFinder
                .find(transactions, side.personal.dismissedCaptureDuplicateKeys).size,
            billDuplicates = com.xemmy.mmbank.domain.intelligence.BillDuplicateFinder.pairs(transactions).size,
            integrityIssues = integrityReport(side, transactions, now).actionableCount,
            unconvertedRows = fixes.firstOrNull { it.kind == com.xemmy.mmbank.domain.advice.FixKind.UNCONVERTED }?.count ?: 0,
            daysSinceBackup = if (lastBackup > 0L) (now - lastBackup) / (24L * 60 * 60 * 1000) else null,
        )
        return com.xemmy.mmbank.domain.advice.DataHealth.build(inputs, snapshot.confidence.level, snapshot.learning)
    }

    /** The Integrity check's report over [side]'s accounts and rows, with the user's mutes and retention cutoff. */
    private suspend fun integrityReport(
        side: LedgerSide,
        transactions: List<com.xemmy.mmbank.domain.model.Transaction>,
        now: Long,
    ): com.xemmy.mmbank.domain.ledger.IntegrityChecker.Report {
        val months = preferences.transactionRetentionMonths
        val cutoff = if (months > 0) com.xemmy.mmbank.domain.ai.TransactionRetentionPlanner.cutoffMillis(now, months) else null
        return com.xemmy.mmbank.domain.ledger.IntegrityChecker.check(
            side.accounts(), transactions, now, cutoff, side.personal.integrityMutedKeys,
        )
    }

    /** What is left to do before [month] can be closed ([com.xemmy.mmbank.domain.advice.MonthlyClose]). */
    suspend fun buildMonthlyCloseInputs(month: java.time.YearMonth, reportSeen: Boolean): com.xemmy.mmbank.domain.advice.MonthlyClose.Inputs {
        val zone = ZoneId.systemDefault()
        val side = shownSide()
        val transactions = side.transactions()
        val report = integrityReport(side, transactions, System.currentTimeMillis())
        val close = com.xemmy.mmbank.domain.advice.MonthlyClose
        return com.xemmy.mmbank.domain.advice.MonthlyClose.Inputs(
            toReview = close.toReview(transactions, month, zone),
            accountsToCheck = report.issues
                .filter { it.severity != com.xemmy.mmbank.domain.ledger.IntegrityChecker.Severity.INFO }
                .mapNotNull { it.accountId }
                .distinct().size,
            billsOpen = close.billsOpen(side.bills(), month, zone),
            subscriptionsOpen = close.subscriptionsOpen(side.subscriptions(), month, zone),
            reportSeen = reportSeen,
        )
    }

    private val _closedMonths by lazy { MutableStateFlow(shownPreferences.closedMonths) }
    val closedMonths: StateFlow<Set<String>> by lazy { _closedMonths.asStateFlow() }

    fun closeMonth(month: java.time.YearMonth) {
        val keys = shownPreferences.closedMonths + com.xemmy.mmbank.domain.advice.MonthlyClose.key(month)
        shownPreferences.closedMonths = keys
        _closedMonths.value = keys
    }

    /**
     * One-time pass after the v26 upgrade: the SQL migration can only tell a
     * plain debit from a plain credit, so ATM withdrawals, refunds, card
     * payments and own-account transfers recognizable from their message text
     * are re-read here with the full [TransactionKindDetector]. Bump
     * [LEDGER_KIND_BACKFILL_VERSION] to re-run it after the detector learns
     * new wording -- it only ever upgrades rows still on the plain default.
     */
    fun reclassifyLedgerOnce() {
        if (preferences.ledgerKindBackfillVersion >= LEDGER_KIND_BACKFILL_VERSION) return
        applicationScope.launch {
            runCatching {
                database.withTransaction {
                    val accountTypes = database.accountDao().getAll().associate { it.id to it.type }
                    database.transactionDao().getAll().forEach { entity ->
                        val tx = entity.toDomain()
                        val better = TransactionKindDetector.reclassify(tx, tx.accountId?.let { accountTypes[it] })
                            ?: return@forEach
                        database.transactionDao().update(entity.copy(kind = better))
                    }
                }
                preferences.ledgerKindBackfillVersion = LEDGER_KIND_BACKFILL_VERSION
            }.onFailure { recordError("AppContainer.reclassifyLedgerOnce", it) }
        }
    }

    /**
     * One-time pass for splits made before 0.143.0: their payments (named "Tabby") were filed under
     * whatever "Tabby" was taught. Each plan's payments now take the purchase's category and person
     * ([com.xemmy.mmbank.domain.paylater.PayLaterAttribution]); rows the user filed by hand are kept.
     */
    fun refileSplitsOnce() {
        if (preferences.splitAttributionRefiled) return
        applicationScope.launch {
            runCatching {
                payLaterRepository.refileAll()
                preferences.splitAttributionRefiled = true
            }.onFailure { recordError("AppContainer.refileSplitsOnce", it) }
        }
    }

    /**
     * Inserts the starter Tabby Card / Tabby Cash rules exactly once. They are
     * ordinary custom rules, so the Rules screen can edit them — including the
     * "assign matches to" account, which is the whole point: these messages
     * carry no account number, so each rule pins its card explicitly.
     */
    fun seedDefaultRulesOnce() {
        if (preferences.tabbyRulesSeeded) return
        applicationScope.launch {
            runCatching {
                parsingRuleRepository.save(
                    ParsingRule(
                        name = "Tabby Card spend",
                        pattern = "You spent (?<currency>[A-Z]{3}) (?<amount>[\\d,]+(?:\\.\\d+)?) " +
                            "at (?<merchant>[^.]+?)\\. Your available Tabby Card limit",
                        senderPattern = "tabby",
                        direction = TransactionDirection.DEBIT,
                        priority = 120,
                        sampleText = "You spent AED 94.60 at CAREEM RIDE. " +
                            "Your available Tabby Card limit is now AED 5238.16.",
                    )
                )
                parsingRuleRepository.save(
                    ParsingRule(
                        name = "Tabby Cash spend",
                        pattern = "You spent (?<currency>[A-Z]{3}) (?<amount>[\\d,]+(?:\\.\\d+)?) " +
                            "at (?<merchant>[^.]+?)\\. Your available Tabby Cash balance",
                        senderPattern = "tabby",
                        direction = TransactionDirection.DEBIT,
                        priority = 120,
                        sampleText = "You spent AED 41.75 at CARREFOUR-MAF MKT MALL. " +
                            "Your available Tabby Cash balance is now AED 2481.35.",
                    )
                )
                preferences.tabbyRulesSeeded = true
            }.onFailure { recordError("AppContainer.seedDefaultRules", it) }
        }
    }
}

/** See [AppContainer.reclassifyLedgerOnce]. */
private const val LEDGER_KIND_BACKFILL_VERSION = 1

/** How long a burst of captured payments gets to finish before the subscriptions are checked again. */
private const val RESCAN_SETTLE_MILLIS = 400L

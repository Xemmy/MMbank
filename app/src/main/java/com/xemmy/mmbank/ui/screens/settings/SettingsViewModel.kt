package com.xemmy.mmbank.ui.screens.settings

import androidx.lifecycle.SavedStateHandle
import com.xemmy.mmbank.data.backup.BackupPasswordRules
import com.xemmy.mmbank.ui.util.keptState
import com.xemmy.mmbank.util.AmountInput
import com.xemmy.mmbank.ui.designsystem.parseMoneyInput
import android.provider.Settings
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.Backup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xemmy.mmbank.data.backup.NewerBackupException
import com.xemmy.mmbank.data.backup.NotABackupException
import com.xemmy.mmbank.data.backup.WrongBackupPasswordException
import com.xemmy.mmbank.domain.backup.AutoBackupPolicy
import com.xemmy.mmbank.domain.intelligence.CaptureHealthEvaluator
import com.xemmy.mmbank.domain.ai.RetentionBackupGate
import com.xemmy.mmbank.domain.ai.RetentionPreview
import com.xemmy.mmbank.domain.ai.TransactionRetentionPlanner
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.ai.AiEndpointNormalizer
import com.xemmy.mmbank.domain.ai.AiProviderMode
import com.xemmy.mmbank.domain.ai.AiResponseParser
import com.xemmy.mmbank.domain.ai.AiTransactionPrompt
import com.xemmy.mmbank.domain.model.BackgroundStyle
import com.xemmy.mmbank.domain.model.ColorPalette
import com.xemmy.mmbank.domain.model.MotionLevel
import com.xemmy.mmbank.domain.model.ThemeMode
import com.xemmy.mmbank.domain.people.PersonBackfill
import com.xemmy.mmbank.domain.people.PersonCounts
import com.xemmy.mmbank.domain.people.PersonLists
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.util.binanceErrorText
import com.xemmy.mmbank.ui.util.offMain
import com.xemmy.mmbank.ui.util.ratesErrorText
import com.xemmy.mmbank.ui.util.recoverAndRetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


/** Obviously-fake sample used by the "Send test message" button -- never persisted, only logged. */
private const val TEST_AI_MESSAGE = "TEST MESSAGE — You spent AED 42.00 at Test Merchant. Your available balance is now AED 958.00."

class SettingsViewModel(savedState: SavedStateHandle, private val container: AppContainer) : ViewModel() {

    val defaultCurrency: StateFlow<String> get() = container.defaultCurrency

    /** When the exchange rates in use were fetched; null = there are none. */
    val ratesFetchedAt: StateFlow<Long?> =
        combine(container.ratesRepository.observeRates(), container.defaultCurrency) { rates, base ->
            rates.filter { it.baseCode == base }.maxOfOrNull { it.fetchedAt }
        }.flowOn(Dispatchers.Default)
            .recoverAndRetry("SettingsViewModel.ratesFetchedAt", container) { null }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** What is stored, so a field offers Save only while it says something else. */
    var savedPerson by mutableStateOf(container.shownPreferences.defaultPerson.orEmpty())
        private set
    var savedBudgetInput by mutableStateOf(budgetFieldText())
        private set

    private fun budgetFieldText(): String =
        container.shownPreferences.monthlySpendBudget.takeIf { it > 0.0 }?.let(AmountInput::fieldText).orEmpty()

    // The monthly budget Activity and Home measure this month against. <= 0 (or blank)
    // means no budget is set; the input mirrors aiDailyRequestLimitInput's
    // "type freely, Save commits" shape rather than saving on every keystroke.
    var monthlySpendBudgetInput by savedState.keptState("budget", budgetFieldText())
    var subscriptionRemindersEnabled by mutableStateOf(container.preferences.subscriptionRemindersEnabled)
        private set
    var billRemindersEnabled by mutableStateOf(container.preferences.billRemindersEnabled)
        private set

    var unusualChargeAlertsEnabled by mutableStateOf(container.preferences.unusualChargeAlertsEnabled)
        private set
    var weeklyDigestEnabled by mutableStateOf(container.preferences.weeklyDigestNotificationsEnabled)
        private set
    var spendDayAlertsEnabled by mutableStateOf(container.preferences.spendDayAlertsEnabled)
        private set
    var newPaymentAlertsEnabled by mutableStateOf(container.preferences.newPaymentAlertsEnabled)
        private set
    var paydayRemindersEnabled by mutableStateOf(container.preferences.paydayRemindersEnabled)
        private set
    var hasAppPin by mutableStateOf(container.hasAppPin)
        private set
    var secureScreen by mutableStateOf(container.secureScreen.value)
        private set
    var hideZeroBalances by mutableStateOf(container.preferences.hideZeroBalances)
    var budgetRollover by mutableStateOf(container.preferences.budgetRollover)
        private set
    var hideCryptoBalance by mutableStateOf(container.preferences.hideCryptoBalance)
        private set
    var excludeCryptoFromTotal by mutableStateOf(container.preferences.excludeCryptoFromTotal)
        private set
    var hideCreditCardBalance by mutableStateOf(container.preferences.hideCreditCardBalance)
        private set
    var excludeCreditCardFromTotal by mutableStateOf(container.preferences.excludeCreditCardFromTotal)
        private set
    var appLockEnabled by mutableStateOf(container.preferences.appLockEnabled)
        private set
    var appLockTimeoutMinutes by mutableStateOf(container.preferences.appLockTimeoutMinutes)
        private set
    var demoModeEnabled by mutableStateOf(container.preferences.demoModeEnabled)
        private set
    /** What the selected retention window would delete today; null until computed or when retention is off. */
    var retentionPreview by mutableStateOf<String?>(null)
        private set

    var transactionRetentionMonths by mutableStateOf(container.preferences.transactionRetentionMonths)
        private set

    val themeMode: StateFlow<ThemeMode> = container.themeMode
    fun setThemeMode(mode: ThemeMode) = container.setThemeMode(mode)
    val colorPalette: StateFlow<ColorPalette> = container.colorPalette
    fun setColorPalette(palette: ColorPalette) = container.setColorPalette(palette)
    val motionLevel: StateFlow<MotionLevel> = container.motionLevel
    fun setMotionLevel(level: MotionLevel) = container.setMotionLevel(level)

    // Ambient background style: a reactive flow (not a mutableStateOf snapshot)
    // since the root app scaffold applies it live the instant it's changed here.
    val backgroundStyle: StateFlow<BackgroundStyle> = container.backgroundPreset
    fun setBackgroundStyle(style: BackgroundStyle) = container.setBackgroundPreset(style)

    // --- Gate-2 AI parsing: local (loopback-only, e.g. Off Grid) or an explicit online provider ---
    var aiParsingEnabled by mutableStateOf(container.preferences.aiParsingEnabled)
        private set
    var aiProviderMode by mutableStateOf(container.preferences.aiProviderMode)
        private set
    var aiDailyRequestLimit by mutableStateOf(container.preferences.aiDailyRequestLimit)
        private set
    var aiDailyRequestLimitInput by savedState.keptState("ai_limit", container.preferences.aiDailyRequestLimit.toString())
    var aiEndpointUrl by savedState.keptState("ai_address", container.preferences.aiEndpointUrl)
    var aiModelName by savedState.keptState("ai_model", container.preferences.aiModelName)
    var aiApiKeyInput by mutableStateOf(container.credentialStore.aiApiKey.orEmpty())
    var aiTestStatus by mutableStateOf<String?>(null)
        private set
    var aiTesting by mutableStateOf(false)
        private set
    var aiTestMessageStatus by mutableStateOf<String?>(null)
        private set
    var sendingTestAiMessage by mutableStateOf(false)
        private set
    var aiRequestsUsedToday by mutableStateOf(container.aiRequestsUsedToday())
        private set

    var apiKeyInput by mutableStateOf("")
    var secretKeyInput by mutableStateOf("")
    var hasBinanceKeys by mutableStateOf(container.credentialStore.hasBinanceCredentials)
        private set
    var statusMessage by mutableStateOf<String?>(null)
        private set

    /** The message was shown; the next one, even with the same words, shows again. */
    fun clearStatus() {
        statusMessage = null
    }

    private var changing by mutableStateOf(false)
    private var allDataBusy by mutableStateOf(container.pageWork.running.value)

    /** Something started on a Settings page is still going, this visit or an earlier one. */
    val busy: Boolean get() = changing || allDataBusy

    /** One change at a time from this page. It is finished even if the page is left ([AppContainer.userAction]). */
    private fun <T> change(what: String, write: suspend () -> T, onDone: (T) -> Unit) {
        if (changing) return
        changing = true
        viewModelScope.launch {
            container.userAction("SettingsViewModel.$what", write).await().onSuccess(onDone)
            changing = false
        }
    }

    /** Work on all of the data ([com.xemmy.mmbank.util.PageWork]); [work] returns what to say when it is done. */
    private fun workOnAllData(what: String, saying: String, failed: (Throwable) -> String, work: suspend () -> String) {
        val started = container.pageWork.start("SettingsViewModel.$what", viewModelScope, { statusMessage = it }, saying, failed, work)
        if (!started) statusMessage = container.stillBusy()
    }

    /** What work on all of the data may have changed, except a field the user is typing in. */
    private fun readAgain() {
        demoModeEnabled = container.preferences.demoModeEnabled
        persons = container.shownPreferences.persons
        inactivePersons = container.shownPreferences.inactivePersons
        if (defaultPerson == savedPerson) defaultPerson = container.shownPreferences.defaultPerson.orEmpty()
        savedPerson = container.shownPreferences.defaultPerson.orEmpty()
        if (monthlySpendBudgetInput == savedBudgetInput) monthlySpendBudgetInput = budgetFieldText()
        savedBudgetInput = budgetFieldText()
        recomputeUnlisted()
        refreshRetentionPreview()
    }

    var defaultPerson by savedState.keptState("person", container.shownPreferences.defaultPerson.orEmpty())

    /** Saved people list — the person menu's source, editable here, exported in backups. */
    var persons by mutableStateOf(container.shownPreferences.persons)
        private set

    /** Saved people marked inactive: kept in filters and on old rows, not offered when assigning (see [PersonLists]). */
    var inactivePersons by mutableStateOf(container.shownPreferences.inactivePersons)
        private set

    fun isPersonActive(name: String): Boolean = !PersonLists.isInactive(name, inactivePersons)

    /** The default person receives every new capture, so it has to stay active. */
    fun isDefaultPerson(name: String): Boolean {
        // The saved default, not the text field being typed into.
        val saved = container.shownPreferences.defaultPerson ?: return false
        return PersonCounts.key(name) == PersonCounts.key(saved)
    }

    fun setPersonActive(name: String, active: Boolean) {
        if (!active && isDefaultPerson(name)) {
            statusMessage = container.say("vm_is_the_default_person_so_they_stay_activ", "%1\$s is the default person, so they stay active", name)
            return
        }
        container.shownPreferences.setPersonActive(name, active)
        inactivePersons = container.shownPreferences.inactivePersons
        statusMessage = if (active) container.say("vm_is_offered_when_assigning_again", "%1\$s is offered when assigning again", name) else container.say("vm_is_no_longer_offered_when_assigning", "%1\$s is no longer offered when assigning", name)
    }

    /** Names still on transactions but absent from the saved list (old data / deletions). */
    var unlistedPersons by mutableStateOf<List<String>>(emptyList())
        private set
    private var transactionPersons: List<String> = emptyList()

    /** Transactions with no person at all -- what the one-tap fill would assign (see [PersonBackfill]). */
    var noPersonIds by mutableStateOf<List<Long>>(emptyList())
        private set

    /**
     * Transaction count per person (keys normalized by [PersonCounts]) -- drives
     * the reassign-on-delete prompt. Compose state, not a plain field, so a
     * dialog reading it re-renders when the ledger emits.
     */
    private var personCounts by mutableStateOf<Map<String, Int>>(emptyMap())

    /**
     * False until the ledger's first emission. Until then a count of zero means
     * "not loaded yet", not "nobody uses this name" -- see [personDeleteNeedsPrompt].
     */
    private var personCountsLoaded by mutableStateOf(false)

    init {
        viewModelScope.launch {
            container.pageWork.running.collect { running ->
                val ended = allDataBusy && !running
                allDataBusy = running
                if (ended) readAgain()
            }
        }
        viewModelScope.launch {
            container.transactionRepository.observePeople()
                .map { rows ->
                    val names = rows.map { it.person }
                    PeopleOnRows(
                        names = names.mapNotNull { it?.trim() }.filter { it.isNotEmpty() }.distinctBy { PersonCounts.key(it) },
                        counts = PersonCounts.countByName(names),
                        withoutPerson = PersonBackfill.idsWithoutPerson(rows),
                    )
                }
                .flowOn(Dispatchers.Default)
                .catch { emit(PeopleOnRows()) }
                .collect { people ->
                    transactionPersons = people.names
                    personCounts = people.counts
                    noPersonIds = people.withoutPerson
                    personCountsLoaded = true
                    recomputeUnlisted()
                }
        }
    }

    /** Who the saved payments are for. */
    private class PeopleOnRows(
        val names: List<String> = emptyList(),
        val counts: Map<String, Int> = emptyMap(),
        val withoutPerson: List<Long> = emptyList(),
    )

    fun transactionCountForPerson(name: String): Int = PersonCounts.countFor(personCounts, name)

    /**
     * Whether removing [name] must go through the reassign picker rather than
     * deleting outright. Errs toward prompting while counts are still loading:
     * a stale zero would otherwise strip the person off transactions silently,
     * which is exactly what the picker exists to prevent.
     */
    fun personDeleteNeedsPrompt(name: String): Boolean =
        !personCountsLoaded || transactionCountForPerson(name) > 0

    private fun recomputeUnlisted() {
        unlistedPersons = transactionPersons
            .filter { p -> persons.none { it.equals(p, ignoreCase = true) } }
            .sorted()
    }

    /** Gives [name] to every transaction that has no person. Moves no balance. */
    fun fillMissingPerson(name: String) {
        val clean = name.trim()
        val ids = noPersonIds
        if (clean.isEmpty() || ids.isEmpty()) return
        change("fillMissingPerson", {
            container.shownPreferences.addPerson(clean)
            // Chunked: one statement binds every id, and old SQLite builds cap that at 999.
            ids.chunked(500).sumOf { container.transactionRepository.bulkSetPerson(it, clean) }
        }) { changed ->
            persons = container.shownPreferences.persons
            statusMessage = container.counted("assigned_person", changed, "Assigned %1\$s to %2\$d transaction", "Assigned %1\$s to %2\$d transactions", clean, changed)
        }
    }

    fun addPersonToList(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        container.shownPreferences.addPerson(clean)
        persons = container.shownPreferences.persons
        inactivePersons = container.shownPreferences.inactivePersons
        recomputeUnlisted()
    }

    fun removePersonFromList(name: String) {
        container.shownPreferences.persons = container.shownPreferences.persons - name
        if (container.shownPreferences.defaultPerson == name) {
            container.shownPreferences.defaultPerson = null
            defaultPerson = ""
            savedPerson = ""
        }
        persons = container.shownPreferences.persons
        recomputeUnlisted()
        statusMessage = container.say("vm_removed_from_the_list", "%1\$s removed from the list", name)
    }

    /**
     * Renames on the saved list AND on every transaction carrying the old
     * name. Also used to merge an old transaction-only name into a listed one.
     */
    fun renamePersonEverywhere(from: String, to: String) {
        val clean = to.trim()
        if (clean.isEmpty() || clean == from) return
        change("renamePerson", {
            container.transactionRepository.renamePerson(from, clean)
            container.shownPreferences.persons =
                container.shownPreferences.persons.map { if (it == from) clean else it }
            // The inactive mark follows the person to their new name.
            val wasInactive = PersonLists.isInactive(from, container.shownPreferences.inactivePersons)
            container.shownPreferences.inactivePersons =
                PersonLists.renamed(container.shownPreferences.inactivePersons, from, clean)
            container.shownPreferences.addPerson(clean)
            if (wasInactive) container.shownPreferences.setPersonActive(clean, false)
            if (container.shownPreferences.defaultPerson == from) container.shownPreferences.defaultPerson = clean
        }) {
            inactivePersons = container.shownPreferences.inactivePersons
            if (savedPerson == from) {
                defaultPerson = clean
                savedPerson = clean
            }
            persons = container.shownPreferences.persons
            recomputeUnlisted()
            statusMessage = container.say("vm_renamed_to_everywhere", "Renamed %1\$s to %2\$s everywhere", from, clean)
        }
    }

    /**
     * Removes [name] from the saved list and, if [reassignTo] is given,
     * moves every transaction carrying [name] onto it; otherwise those
     * transactions become unassigned. Also used for the plain "clear from
     * transactions" case by passing a null [reassignTo].
     */
    fun deletePersonAndReassign(name: String, reassignTo: String?) {
        val target = reassignTo?.trim()?.takeIf { it.isNotEmpty() }
        change("deletePerson", {
            container.transactionRepository.renamePerson(name, target)
            container.shownPreferences.persons = container.shownPreferences.persons - name
            if (container.shownPreferences.defaultPerson == name) container.shownPreferences.defaultPerson = target
        }) {
            if (savedPerson == name) {
                defaultPerson = target.orEmpty()
                savedPerson = defaultPerson
            }
            persons = container.shownPreferences.persons
            recomputeUnlisted()
            statusMessage = if (target != null) {
                container.say("vm_moved_s_transactions_to", "Moved %1\$s's transactions to %2\$s", name, target)
            } else {
                container.say("vm_removed_from_all_transactions", "Removed %1\$s from all transactions", name)
            }
        }
    }

    fun saveDefaultPerson() {
        container.shownPreferences.defaultPerson = defaultPerson
        defaultPerson = container.shownPreferences.defaultPerson.orEmpty()
        savedPerson = defaultPerson
        // The default person gets every new capture: make sure it is not left marked inactive.
        if (defaultPerson.isNotBlank() && PersonLists.isInactive(defaultPerson, container.shownPreferences.inactivePersons)) {
            container.shownPreferences.setPersonActive(defaultPerson, true)
        }
        inactivePersons = container.shownPreferences.inactivePersons
        statusMessage = if (defaultPerson.isBlank()) {
            container.say("vm_new_transactions_start_unassigned", "New transactions start unassigned")
        } else {
            container.say("vm_new_transactions_will_be_assigned_to", "New transactions will be assigned to %1\$s", defaultPerson)
        }
    }

    /** A budget is a plain amount in the currency totals are shown in, so it can't follow the change by itself. */
    fun chooseDefaultCurrency(code: String) {
        if (code == defaultCurrency.value) return
        container.userAction("SettingsViewModel.chooseDefaultCurrency") {
            container.changeDefaultCurrency(code)
            val budgeted = container.shownPreferences.monthlySpendBudget > 0.0 ||
                container.categoryRepository.observeAll().first().any { it.monthlyCap != null }
            statusMessage = if (budgeted) {
                container.say("vm_totals_now_in_check_budgets", "Totals are now shown in %1\$s. Check your budgets: their amounts did not change.", code)
            } else {
                container.say("vm_totals_now_in", "Totals are now shown in %1\$s", code)
            }
        }
    }

    /** Blank input clears the budget (the hero card then shows the total with no consumption bar). */
    fun saveMonthlySpendBudget() {
        val trimmed = monthlySpendBudgetInput.trim()
        if (trimmed.isEmpty()) {
            container.setMonthlySpendBudget(0.0)
            monthlySpendBudgetInput = ""
            savedBudgetInput = ""
            statusMessage = container.say("vm_monthly_budget_cleared", "Monthly budget cleared")
            return
        }
        val amount = parseMoneyInput(trimmed)?.toDouble()
        if (amount == null || amount <= 0.0) {
            monthlySpendBudgetInput = budgetFieldText()
            statusMessage = container.say("vm_budget_must_be_a_positive_amount", "Budget must be a positive amount")
            return
        }
        container.setMonthlySpendBudget(amount)
        monthlySpendBudgetInput = budgetFieldText()
        savedBudgetInput = monthlySpendBudgetInput
        statusMessage = container.say("vm_monthly_budget_set_to", "Monthly budget set to %1\$s", moneyLabel(amount, defaultCurrency.value))
    }

    /**
     * Schedules or cancels one of the app's periodic work items. Off by
     * default -- see [com.xemmy.mmbank.data.subscription.SubscriptionReminderWorker]
     * for why this is opt-in rather than always on.
     */
    fun updateSubscriptionReminders(enabled: Boolean) {
        container.setSubscriptionRemindersEnabled(enabled)
        subscriptionRemindersEnabled = enabled
        statusMessage = if (enabled) {
            container.say("vm_renewal_reminders_on", "Renewal reminders on: a few days before, in the morning.")
        } else {
            container.say("vm_renewal_reminders_off", "Renewal reminders off.")
        }
    }

    /**
     * Schedules or cancels one of the app's periodic work items, independent
     * of [updateSubscriptionReminders] -- see
     * [com.xemmy.mmbank.data.bills.BillReminderWorker].
     */
    fun updateBillReminders(enabled: Boolean) {
        container.setBillRemindersEnabled(enabled)
        billRemindersEnabled = enabled
        statusMessage = if (enabled) {
            container.say("vm_payment_reminders_on", "Payment reminders on: a few days before and on the day, in the morning.")
        } else {
            container.say("vm_bill_reminders_off", "Payment reminders off.")
        }
    }

    /**
     * Opt-in phone notification for unusual charges (see
     * [com.xemmy.mmbank.domain.intelligence.SpendAnomalyDetector]). Checked
     * on the capture path, so nothing is scheduled; the in-app insight shows
     * either way.
     */
    fun updateUnusualChargeAlerts(enabled: Boolean) {
        container.preferences.unusualChargeAlertsEnabled = enabled
        unusualChargeAlertsEnabled = enabled
        statusMessage = if (enabled) container.say("vm_unusual_charge_alerts_on", "Unusual charge alerts on.") else container.say("vm_unusual_charge_alerts_off", "Unusual charge alerts off.")
    }

    /**
     * Opt-in new-payment alert with category buttons (see
     * [com.xemmy.mmbank.domain.notify.NewPaymentAlert]). Checked on the capture path, so nothing is
     * scheduled.
     */
    fun updateNewPaymentAlerts(enabled: Boolean) {
        container.preferences.newPaymentAlertsEnabled = enabled
        newPaymentAlertsEnabled = enabled
        statusMessage = if (enabled) container.say("vm_new_payment_alerts_on", "New payment alerts on.") else container.say("vm_new_payment_alerts_off", "New payment alerts off.")
    }

    /** Sets (or changes) the app PIN; hashing runs off the main thread. */
    fun setAppPin(pin: String) {
        viewModelScope.launch {
            if (container.userAction("SettingsViewModel.setAppPin") { container.setAppPin(pin) }.await().isFailure) return@launch
            hasAppPin = true
            statusMessage = container.say("vm_app_pin_set", "App PIN set.")
        }
    }

    /** Removes the app PIN; turns the lock off too if nothing else could open it. */
    fun removeAppPin() {
        container.removeAppPin()
        hasAppPin = false
        appLockEnabled = container.preferences.appLockEnabled
        statusMessage = if (appLockEnabled) container.say("vm_app_pin_removed", "App PIN removed.") else container.say("vm_app_pin_removed_app_lock_is_off_this_pho", "App PIN removed. App lock is off: this phone has no other way to unlock it.")
    }

    fun updateSecureScreen(enabled: Boolean) {
        container.setSecureScreen(enabled)
        secureScreen = enabled
        statusMessage = if (enabled) container.say("vm_screenshots_blocked", "Screenshots blocked.") else container.say("vm_screenshots_allowed", "Screenshots allowed.")
    }

    /** Schedules or cancels the weekly "what changed" notification (see [com.xemmy.mmbank.data.digest.WeeklyDigestWorker]). */
    fun updateWeeklyDigest(enabled: Boolean) {
        container.setWeeklyDigestEnabled(enabled)
        weeklyDigestEnabled = enabled
        statusMessage = if (enabled) container.say("vm_weekly_digest_on_once_a_week_what_change", "Weekly digest on: once a week, what changed.") else container.say("vm_weekly_digest_off", "Weekly digest off.")
    }

    fun updateSpendDayAlerts(enabled: Boolean) {
        container.setSpendDayAlertsEnabled(enabled)
        spendDayAlertsEnabled = enabled
        statusMessage = if (enabled) container.say("vm_big_spending_day_alerts_on_at_most_one_a", "Big spending day alerts on: at most one a day.") else container.say("vm_big_spending_day_alerts_off", "Big spending day alerts off.")
    }

    fun updatePaydayReminders(enabled: Boolean) {
        container.setPaydayRemindersEnabled(enabled)
        paydayRemindersEnabled = enabled
        statusMessage = if (enabled) container.say("vm_payday_reminders_on_once_each_payday", "Payday reminders on: once each payday.") else container.say("vm_payday_reminders_off", "Payday reminders off.")
    }

    fun updateBudgetRollover(on: Boolean) {
        container.preferences.budgetRollover = on
        budgetRollover = on
    }

    fun updateHideZeroBalances(hide: Boolean) {
        container.preferences.hideZeroBalances = hide
        hideZeroBalances = hide
    }

    fun updateHideCryptoBalance(hide: Boolean) {
        container.preferences.hideCryptoBalance = hide
        hideCryptoBalance = hide
    }

    fun updateExcludeCryptoFromTotal(exclude: Boolean) {
        container.preferences.excludeCryptoFromTotal = exclude
        excludeCryptoFromTotal = exclude
    }

    fun updateHideCreditCardBalance(hide: Boolean) {
        container.preferences.hideCreditCardBalance = hide
        hideCreditCardBalance = hide
    }

    fun updateExcludeCreditCardFromTotal(exclude: Boolean) {
        container.preferences.excludeCreditCardFromTotal = exclude
        excludeCreditCardFromTotal = exclude
    }

    /** Call only after the enabling auth prompt has succeeded (the UI enforces that). */
    fun updateAppLockEnabled(enabled: Boolean) {
        container.setAppLockEnabled(enabled)
        appLockEnabled = enabled
    }

    fun updateAppLockTimeout(minutes: Int) {
        container.setAppLockTimeoutMinutes(minutes)
        appLockTimeoutMinutes = minutes
    }

    /** Recomputes [retentionPreview] with the same planner the weekly prune runs. */
    fun refreshRetentionPreview() {
        val months = transactionRetentionMonths
        if (months <= 0) {
            retentionPreview = null
            return
        }
        viewModelScope.launch {
            retentionPreview = runCatching {
                offMain {
                    val rows = container.transactionRepository.getAllReal()
                    val now = System.currentTimeMillis()
                    val plan = TransactionRetentionPlanner.plan(rows, months, now, protectedIds = container.retentionProtectedIds())
                    val last = container.preferences.lastBackupAt
                    RetentionPreview.describe(
                        RetentionPreview.summarize(plan, rows),
                        RetentionPreview.BackupContext(RetentionBackupGate.status(last, now), last, now),
                        container.say,
                    )
                }
            }.getOrNull()
        }
    }

    /** `0` means "keep everything forever" -- turns the retention prune off and cancels its schedule. */
    fun updateTransactionRetentionMonths(months: Int) {
        container.setTransactionRetentionMonths(months)
        transactionRetentionMonths = months
        refreshRetentionPreview()
        statusMessage = if (months <= 0) {
            container.say("vm_transaction_history_kept_forever", "Transaction history kept forever.")
        } else {
            container.say("vm_old_unremarkable_transactions_older_than", "Old, unremarkable transactions older than %1\$s will be pruned weekly.", transactionRetentionLabel(months, container.say))
        }
    }

    /**
     * Re-snapshots the app-lock prefs. The root Settings menu and the Security
     * subpage are separate nav destinations with separate SettingsViewModel
     * instances, so the menu's subtitle must refresh on resume after the
     * subpage changed the underlying preference.
     */
    fun refreshAppLockState() {
        appLockEnabled = container.preferences.appLockEnabled
        appLockTimeoutMinutes = container.preferences.appLockTimeoutMinutes
    }

    /** Another page can have switched Demo mode (separate VM instances per nav destination): then everything here is the other side's. */
    fun refreshDemoState() {
        if (demoModeEnabled != container.preferences.demoModeEnabled) readAgain()
    }

    // --- AI parsing settings (local loopback, or an explicit online provider) ---

    fun updateAiParsingEnabled(enabled: Boolean) {
        container.preferences.aiParsingEnabled = enabled
        aiParsingEnabled = enabled
    }

    /**
     * Switching modes clears any Test-connection status from the other mode
     * (a stale "Connected" from Local shouldn't linger once Online is picked,
     * or vice versa) but never touches the saved endpoint/model/key fields.
     */
    fun updateAiProviderMode(mode: AiProviderMode) {
        container.preferences.aiProviderMode = mode
        aiProviderMode = mode
        aiTestStatus = null
    }

    /**
     * Persists the daily cap on automatic Gate-2 escalations (background
     * parsing only -- manual "Parse with AI" and the test buttons below stay
     * uncapped). Invalid/blank input is ignored, leaving the field showing
     * the last saved value rather than silently zeroing the limit.
     */
    fun saveAiDailyRequestLimit() {
        val limit = AmountInput.wholeNumber(aiDailyRequestLimitInput)
        if (limit == null || limit < 1) {
            aiDailyRequestLimitInput = aiDailyRequestLimit.toString()
            statusMessage = container.say("vm_ai_limit_invalid", "The daily limit must be 1 or more")
            return
        }
        container.preferences.aiDailyRequestLimit = limit
        aiDailyRequestLimit = container.preferences.aiDailyRequestLimit
        aiDailyRequestLimitInput = aiDailyRequestLimit.toString()
        statusMessage = container.say("vm_ai_limit_saved", "Daily limit saved: %1\$s", aiDailyRequestLimit.toString())
    }

    /** Persists the endpoint + model fields (mode-appropriate validation happens at call time by the engine). */
    fun saveAiEndpoint() {
        // Normalize at save time (not request time) so the corrected URL is
        // visible in the field: completes base URLs to /chat/completions and
        // rewrites Google's native Gemini path -- which rejects Bearer auth
        // with a bare 401 -- to Google's OpenAI-compatibility endpoint.
        val normalized = AiEndpointNormalizer.normalize(aiEndpointUrl)
        val corrected = normalized != aiEndpointUrl.trim().trimEnd('/')
        container.preferences.aiEndpointUrl = normalized
        container.preferences.aiModelName = aiModelName.trim()
        aiEndpointUrl = container.preferences.aiEndpointUrl
        aiModelName = container.preferences.aiModelName
        aiTestStatus = if (corrected) container.say("vm_saved_endpoint_completed_to", "Saved — endpoint completed to %1\$s", normalized) else container.say("vm_saved", "Saved")
    }

    /** Persists the online-provider API key, encrypted (SecureCredentialStore), never in plain prefs. */
    fun saveAiApiKey() {
        storeAiApiKey()
        statusMessage = container.say("vm_saved", "Saved")
    }

    private fun storeAiApiKey() {
        container.credentialStore.aiApiKey = aiApiKeyInput.trim()
        aiApiKeyInput = container.credentialStore.aiApiKey.orEmpty()
    }

    fun clearAiApiKey() {
        container.credentialStore.clearAiApiKey()
        aiApiKeyInput = ""
        statusMessage = container.say("vm_ai_key_removed", "API key removed")
    }

    /** Allowed to read notifications, but none have reached the app for a day or Android cut it off. */
    fun notificationsStoppedArriving(): Boolean = with(container.preferences) {
        CaptureHealthEvaluator.listenerLooksDown(
            lastEventAt = captureLastEventAt,
            connectedAt = captureListenerConnectedAt,
            disconnectedAt = captureListenerDisconnectedAt,
            now = System.currentTimeMillis(),
        )
    }

    /** Re-snapshots AI settings (separate VM instances per nav destination). */
    fun refreshAiState() {
        aiParsingEnabled = container.preferences.aiParsingEnabled
        aiProviderMode = container.preferences.aiProviderMode
        aiDailyRequestLimit = container.preferences.aiDailyRequestLimit
        aiDailyRequestLimitInput = aiDailyRequestLimit.toString()
        aiRequestsUsedToday = container.aiRequestsUsedToday()
        aiEndpointUrl = container.preferences.aiEndpointUrl
        aiModelName = container.preferences.aiModelName
        aiApiKeyInput = container.credentialStore.aiApiKey.orEmpty()
    }

    /** Saves the current fields (+ key, if online), then probes the configured server and reports the result. */
    fun testAiConnection() {
        if (aiTesting) return
        saveAiEndpoint()
        if (aiProviderMode == AiProviderMode.ONLINE) storeAiApiKey()
        viewModelScope.launch {
            aiTesting = true
            aiTestStatus = container.say("vm_testing", "Testing…")
            aiTestStatus = container.localAiManager.testConnection().fold(
                onSuccess = { container.say("vm_connected_ai_server_is_reachable", "Connected — AI server is reachable") },
                onFailure = { container.aiFailed("SettingsViewModel.testAiConnection", it) },
            )
            aiTesting = false
        }
    }

    /**
     * Sends a canned, obviously-fake bank message through the real configured
     * engine (local or online) and its logging wrapper, so the request/response
     * log below can be exercised without waiting for a genuine unparsed
     * notification. Ignores the enabled flag, like [testAiConnection] --
     * lets a provider be tried before AI parsing is switched on. Deliberately
     * calls the engine directly rather than routing through the Gate-2
     * self-healing hook: this must only ever produce a log entry, never a
     * pending rule or a ledger write.
     */
    fun sendTestAiMessage() {
        if (sendingTestAiMessage) return
        saveAiEndpoint()
        if (aiProviderMode == AiProviderMode.ONLINE) storeAiApiKey()
        viewModelScope.launch {
            sendingTestAiMessage = true
            aiTestMessageStatus = container.say("vm_sending", "Sending…")
            val prompt = AiTransactionPrompt.build(TEST_AI_MESSAGE)
            aiTestMessageStatus = container.localAiManager.testGenerate(prompt).fold(
                onSuccess = { raw ->
                    val parsed = AiResponseParser.parse(raw, container.preferences.defaultCurrency)
                    if (parsed?.transactionIntent == true) {
                        container.say("vm_test_sent_parsed", "Test sent — parsed %1\$s %2\$s at %3\$s. See the log below.", parsed.currency ?: "", parsed.amount ?: "", parsed.merchant ?: "?")
                    } else {
                        container.say("vm_test_sent_unparsed", "Test sent — response logged below, but it didn't parse as a transaction.")
                    }
                },
                onFailure = { container.aiFailed("SettingsViewModel.sendTestAiMessage", it) },
            )
            sendingTestAiMessage = false
        }
    }

    /**
     * Turns Demo mode ON — real data hides, a fresh sample batch appears. Call
     * only after the enabling auth prompt has succeeded (the UI enforces that).
     */
    fun enableDemoMode() {
        if (busy) return
        workOnAllData("enableDemoMode", container.say("vm_loading_demo_data", "Loading demo data…"), { tryAgain() }) {
            container.enableDemoMode()
            container.say("vm_demo_mode_on_your_real_data_is_hidden", "Demo mode on — your real data is hidden")
        }
    }

    private fun tryAgain(): String = container.say("action_failed", "That didn't work. Please try again.")

    /**
     * Turns Demo mode OFF — deletes the sample data and restores the real
     * ledger, rules and people. Call only after the biometric prompt has
     * succeeded (revealing real data is the guarded step; the UI enforces it).
     */
    fun disableDemoMode() {
        if (busy) return
        workOnAllData("disableDemoMode", container.say("vm_removing_demo_data", "Removing demo data…"), { tryAgain() }) {
            container.disableDemoMode()
            container.say("vm_demo_mode_off_your_real_data_is_back", "Demo mode off — your real data is back")
        }
    }

    fun saveBinanceKeys() {
        container.credentialStore.binanceApiKey = apiKeyInput
        container.credentialStore.binanceSecretKey = secretKeyInput
        hasBinanceKeys = container.credentialStore.hasBinanceCredentials
        apiKeyInput = ""
        secretKeyInput = ""
        statusMessage = if (hasBinanceKeys) container.say("vm_binance_keys_saved_encrypted", "Binance keys saved (encrypted)") else container.say("vm_both_keys_are_required", "Both keys are required")
    }

    fun clearBinanceKeys() {
        container.credentialStore.clearBinanceCredentials()
        hasBinanceKeys = false
        statusMessage = container.say("vm_binance_keys_removed", "Binance keys removed")
    }

    /** Read-only round trip to /api/v3/account — verifies keys and pulls balances. */
    fun testBinanceConnection() {
        if (busy) return
        viewModelScope.launch {
            changing = true
            statusMessage = container.say("vm_contacting_binance", "Contacting Binance…")
            container.portfolioRepository.syncSpotBalances()
                .onSuccess {
                    val failed = container.binanceWalletAssets.lastFailedWallets
                    statusMessage = if (failed.isEmpty()) {
                        container.say("vm_connected_holdings_synced_spot_funding_e", "Connected — %1\$s holdings synced (Spot · Funding · Earn)", it)
                    } else {
                        container.say("vm_synced_holdings_but_couldn_t_read", "Synced %1\$s holdings, but couldn't read: %2\$s. Enable those permissions on the API key.", it, failed.joinToString(", "))
                    }
                }
                .onFailure { statusMessage = binanceErrorText(container.say) }
            changing = false
        }
    }

    fun refreshRates() {
        if (busy) return
        viewModelScope.launch {
            changing = true
            statusMessage = container.say("vm_fetching_rates", "Updating the exchange rates…")
            container.ratesUpdater.refreshNow()
                .onSuccess { statusMessage = container.say("vm_exchange_rates_updated", "Exchange rates updated") }
                .onFailure { statusMessage = ratesErrorText(it, container.say) }
            changing = false
        }
    }

    var backupPassword by mutableStateOf("")
    var autoBackupFolder by mutableStateOf(container.preferences.autoBackupFolderUri)
        private set

    /** Whether the weekly backup is on and how the last one went; the menu and the backup page read it. */
    val autoBackup = container.autoBackup.state

    /** Remembers the chosen folder. While the weekly backup is on, one is saved there at once, so a bad folder shows. */
    fun chooseAutoBackupFolder(uri: String) {
        autoBackupFolder = uri
        container.preferences.autoBackupFolderUri = uri
        if (autoBackup.value.enabled) backUpNow()
    }

    /** Whether the weekly backup can be switched on: a folder, and a password typed the same way twice. */
    val canTurnOnAutoBackup: Boolean
        get() = AutoBackupPolicy.canEnable(autoBackupFolder, backupPassword) &&
            BackupPasswordRules.canExport(backupPassword, backupPasswordConfirm)

    /** Saves an automatic backup right now and says how it went. */
    fun backUpNow() {
        if (busy) return
        workOnAllData("backUpNow", container.say("auto_backup_running", "Saving a backup…"), container::exportFailed) {
            container.autoBackup.run(force = true)
            container.say("auto_backup_done", "Backup saved")
        }
    }

    /** Switches the weekly automatic backup on with the password typed above, or off (forgetting that password). */
    fun setAutoBackup(on: Boolean) {
        if (on) {
            if (!canTurnOnAutoBackup) return
            container.setAutoBackup(true, autoBackupFolder, backupPassword)
            backUpNow()
        } else {
            container.setAutoBackup(false)
        }
    }
    var backupPasswordConfirm by mutableStateOf("")

    /** [writeBytes] runs on IO and streams the encrypted blob to the chosen document. */
    fun exportBackup(writeBytes: suspend (ByteArray) -> Unit) {
        if (busy) return
        if (!BackupPasswordRules.canExport(backupPassword, backupPasswordConfirm)) return askPasswordAgain()
        val password = backupPassword.toCharArray()
        workOnAllData("exportBackup", container.say("vm_encrypting_backup", "Encrypting backup…"), container::exportFailed) {
            val blob = container.backupManager.export(password)
            withContext(Dispatchers.IO) { writeBytes(blob) }
            // A restorable backup now exists, which is what lets the retention prune run.
            container.preferences.lastBackupAt = System.currentTimeMillis()
            container.autoBackup.refresh()
            container.say("vm_backup_exported_encrypted", "Backup exported (encrypted)")
        }
    }

    /** [writeText] runs on IO and streams the unencrypted CSV to the chosen document. */
    fun exportCsv(writeText: suspend (String) -> Unit) {
        if (busy) return
        workOnAllData("exportCsv", container.say("vm_exporting_csv", "Exporting CSV…"), container::exportFailed) {
            val csv = container.backupManager.exportCsv()
            withContext(Dispatchers.IO) { writeText(csv) }
            container.say("vm_transactions_exported_to_csv", "Transactions exported to CSV")
        }
    }

    /** [readBytes] runs on IO and loads the chosen document. Import REPLACES current data. */
    fun importBackup(readBytes: suspend () -> ByteArray) {
        if (busy) return
        if (!BackupPasswordRules.canImport(backupPassword)) return askPasswordAgain()
        val password = backupPassword.toCharArray()
        workOnAllData("importBackup", container.say("vm_restoring_backup", "Restoring backup…"), ::restoreFailed) {
            val blob = withContext(Dispatchers.IO) { readBytes() }
            val (accounts, transactions) = container.backupManager.import(blob, password)
            // Import clears every table (demo rows included) and restores real
            // data, so Demo mode must not stay on pointing at an empty partition.
            container.forceDemoModeOff()
            container.changeDefaultCurrency(container.preferences.defaultCurrency)
            container.reloadAdviceSettings()
            container.say(
                "vm_backup_restored_accounts_transactions",
                "Backup restored: %1\$s, %2\$s",
                container.say.counted("accounts_count", accounts, "%1\$d account", "%1\$d accounts"),
                container.say.counted("transactions_count", transactions, "%1\$d transaction", "%1\$d transactions"),
            )
        }
    }

    /** Android closed the app behind the file list, and a password is never kept anywhere for that. */
    private fun askPasswordAgain() {
        statusMessage = container.say(
            "backup_password_again",
            "The app was closed while you were choosing the file, so the password is gone. Type it again, then try once more.",
        )
    }

    /** The tables are replaced all together or not at all, so a failed restore left everything as it was. */
    private fun restoreFailed(e: Throwable): String = when (e) {
        is WrongBackupPasswordException ->
            container.say("restore_wrong_password", "Nothing was changed. The password is wrong, or the file is damaged.")
        is NotABackupException ->
            container.say("restore_not_a_backup", "Nothing was changed. That file isn't an MMbank backup.")
        is NewerBackupException ->
            container.say("restore_newer_version", "Nothing was changed. This backup was made by a newer version of MMbank: update the app, then restore it.")
        else -> container.say("restore_failed", "Nothing was changed. The backup couldn't be restored.")
    }
}

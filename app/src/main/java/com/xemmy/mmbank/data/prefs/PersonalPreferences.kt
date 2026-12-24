package com.xemmy.mmbank.data.prefs

import android.content.SharedPreferences
import com.xemmy.mmbank.domain.people.PersonLists

/**
 * What the user told the app about their own money and people, as opposed to how the app looks or behaves
 * ([AppPreferences]): the people payments are for, the money profile, the payday, the budget, which shops are
 * never a subscription. Demo mode has a second set of these ([DemoPreferences]), so nothing of the user's
 * shows among the sample data and nothing they try there is kept.
 *
 * Screens read `AppContainer.shownPreferences`; work that runs by itself (capture, reminders, the backup)
 * reads `AppContainer.preferences`.
 */
open class PersonalPreferences(protected val prefs: SharedPreferences) {

    /** Saved people, newline-separated. Editable in Settings, included in backups. */
    var personsRaw: String
        get() = prefs.getString(KEY_PERSONS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_PERSONS, value).apply()

    /** The saved people as a clean list, in saved order. */
    var persons: List<String>
        get() = personsRaw.split('\n').map(String::trim).filter(String::isNotEmpty).distinct()
        set(value) {
            personsRaw = value.map(String::trim).filter(String::isNotEmpty).distinct().joinToString("\n")
        }

    /**
     * Adds [name] to the saved people if it isn't there yet (case-insensitive).
     * Naming someone again also makes them active: you just used them.
     */
    fun addPerson(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val current = persons
        if (current.none { it.equals(clean, ignoreCase = true) }) persons = current + clean
        if (PersonLists.isInactive(clean, inactivePersons)) setPersonActive(clean, true)
    }

    /**
     * Saved people marked inactive, newline-separated: kept on their old
     * transactions and in filters, but not offered when assigning (see
     * [PersonLists]). Included in backups.
     */
    var inactivePersonsRaw: String
        get() = prefs.getString(KEY_INACTIVE_PERSONS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_INACTIVE_PERSONS, value).apply()

    var inactivePersons: List<String>
        get() = inactivePersonsRaw.split('\n').map(String::trim).filter(String::isNotEmpty).distinct()
        set(value) {
            inactivePersonsRaw = value.map(String::trim).filter(String::isNotEmpty).distinct().joinToString("\n")
        }

    fun setPersonActive(name: String, active: Boolean) {
        inactivePersons = PersonLists.setActive(inactivePersons, persons, name, active)
    }

    /** Person newly captured transactions are assigned to; null = unassigned. */
    var defaultPerson: String?
        get() = prefs.getString(KEY_DEFAULT_PERSON, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_DEFAULT_PERSON, value?.trim().orEmpty()).apply()

    /**
     * The account the last manual entry was saved on; a new entry starts there (see
     * [com.xemmy.mmbank.domain.account.DefaultAccount]). null = none yet. Not in backups.
     */
    var lastManualAccountId: Long?
        get() = prefs.getLong(KEY_LAST_MANUAL_ACCOUNT_ID, -1L).takeIf { it > 0 }
        set(value) = prefs.edit().putLong(KEY_LAST_MANUAL_ACCOUNT_ID, value ?: -1L).apply()

    /** Savings goal target, in the default currency. <= 0 means no goal set. */
    var goalTargetAmount: Double
        get() = prefs.getFloat(KEY_GOAL_TARGET, 0f).toDouble()
        set(value) = prefs.edit().putFloat(KEY_GOAL_TARGET, value.toFloat()).apply()

    /**
     * Planned saving per month for the goal. <= 0 means "estimate from the
     * ledger" (average net flow of recent months).
     */
    var goalMonthlySaving: Double
        get() = prefs.getFloat(KEY_GOAL_MONTHLY, 0f).toDouble()
        set(value) = prefs.edit().putFloat(KEY_GOAL_MONTHLY, value.toFloat()).apply()

    /**
     * Monthly spend threshold, in [AppPreferences.defaultCurrency], that the Activity tab's
     * Premium hero card measures the currently filtered total against.
     * <= 0 means no budget is set — the hero card then shows the total
     * without a consumption bar.
     */
    var monthlySpendBudget: Double
        get() = prefs.getFloat(KEY_MONTHLY_SPEND_BUDGET, 0f).toDouble()
        set(value) = prefs.edit().putFloat(KEY_MONTHLY_SPEND_BUDGET, value.toFloat()).apply()

    /**
     * Committed monthly spend (rent, installments, subscriptions, …) subtracted
     * from [monthlySpendBudget] before splitting the rest across the days left
     * in the month -- see [com.xemmy.mmbank.domain.budget.DailyBudgetPacing].
     * 0 (default) means the whole budget is treated as discretionary.
     */
    var fixedMonthlyExpenses: Double
        get() = prefs.getFloat(KEY_FIXED_MONTHLY_EXPENSES, 0f).toDouble()
        set(value) = prefs.edit().putFloat(KEY_FIXED_MONTHLY_EXPENSES, value.toFloat()).apply()

    /**
     * Manual payday override (day of month, 1-31) for
     * [com.xemmy.mmbank.domain.intelligence.CashFlowForecaster] — wins over
     * the auto-detected recurring-income pattern when set. 0 = no override.
     */
    var paycheckDayOfMonth: Int
        get() = prefs.getInt(KEY_PAYCHECK_DAY_OF_MONTH, 0)
        set(value) = prefs.edit().putInt(KEY_PAYCHECK_DAY_OF_MONTH, value.coerceIn(0, 31)).apply()

    /** The optional money profile as [com.xemmy.mmbank.domain.advice.AdviceProfile.encode] writes it; "" = none. Backed up. */
    var adviceProfileRaw: String
        get() = prefs.getString(KEY_ADVICE_PROFILE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_ADVICE_PROFILE, value).apply()

    /** Advice cards the user snoozed or dismissed, as [com.xemmy.mmbank.domain.advice.AdviceDismissals.encode] writes it; not in backups. */
    var adviceDismissalsRaw: String
        get() = prefs.getString(KEY_ADVICE_DISMISSALS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_ADVICE_DISMISSALS, value).apply()

    /** Months the user closed in the monthly close ("2026-11"); not in backups, like the advice dismissals. */
    var closedMonths: Set<String>
        get() = prefs.getStringSet(KEY_CLOSED_MONTHS, emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_CLOSED_MONTHS, value).apply()

    /** Integrity-check hints the user muted (IntegrityChecker.mutedCurrencyKey / mutedDueDayKey); not in backups. */
    var integrityMutedKeys: Set<String>
        get() = prefs.getStringSet(KEY_INTEGRITY_MUTED, emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_INTEGRITY_MUTED, value).apply()

    /** Brand keys the user marked "never a subscription" (see NeverSubscription); not in backups. */
    var neverSubscriptionKeys: Set<String>
        get() = prefs.getStringSet(KEY_NEVER_SUBSCRIPTION, emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_NEVER_SUBSCRIPTION, value).apply()

    /** Detected provider bills (BillDetector.DetectedBill.id) the user said are not bills to track. */
    var notBillIds: Set<String>
        get() = prefs.getStringSet(KEY_NOT_BILL, emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_NOT_BILL, value).apply()

    /** Tabby split purchases (transaction ids) the user said are "Not a split"; not in backups. */
    var dismissedPayLaterSplitIds: Set<Long>
        get() = (prefs.getStringSet(KEY_DISMISSED_PAY_LATER_SPLITS, emptySet()) ?: emptySet())
            .mapNotNull { it.toLongOrNull() }.toSet()
        set(value) = prefs.edit().putStringSet(KEY_DISMISSED_PAY_LATER_SPLITS, value.map { it.toString() }.toSet()).apply()

    /** Capture-duplicate pairs ("minId-maxId") the user said are "Not a duplicate"; not in backups. */
    var dismissedCaptureDuplicateKeys: Set<String>
        get() = prefs.getStringSet(KEY_DISMISSED_CAPTURE_DUPLICATES, emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_DISMISSED_CAPTURE_DUPLICATES, value).apply()

    /** The user's shop-type rules, `CAFE=12;GYM=7` ([com.xemmy.mmbank.domain.categorize.MerchantTypeRules]). Not in backups. */
    var merchantTypeRules: String
        get() = prefs.getString(KEY_MERCHANT_TYPE_RULES, "") ?: ""
        set(value) = prefs.edit().putString(KEY_MERCHANT_TYPE_RULES, value).apply()

    /** How often a guessed shop of a type was moved to a category, `CAFE:12=2`. Not in backups. */
    var merchantTypeCorrections: String
        get() = prefs.getString(KEY_MERCHANT_TYPE_CORRECTIONS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_MERCHANT_TYPE_CORRECTIONS, value).apply()

    /** Monthly spend per cashback category, encoded as "key=amount;key=amount". */
    var cashbackSpendRaw: String
        get() = prefs.getString(KEY_CASHBACK_SPEND, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CASHBACK_SPEND, value).apply()

    /**
     * The debt planner's monthly budget, as typed (a plain decimal string so
     * it round-trips exactly; blank = not set). Plain value: only the planner
     * reads or writes it.
     */
    var debtPlannerBudget: String
        get() = prefs.getString(KEY_DEBT_PLANNER_BUDGET, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_DEBT_PLANNER_BUDGET, value).apply()

    private companion object {
        const val KEY_ADVICE_DISMISSALS = "advice_dismissals"
        const val KEY_ADVICE_PROFILE = "advice_profile"
        const val KEY_CASHBACK_SPEND = "cashback_spend"
        const val KEY_CLOSED_MONTHS = "closed_months"
        const val KEY_DEBT_PLANNER_BUDGET = "debt_planner_budget"
        const val KEY_DEFAULT_PERSON = "default_person"
        const val KEY_DISMISSED_CAPTURE_DUPLICATES = "dismissed_capture_duplicates"
        const val KEY_DISMISSED_PAY_LATER_SPLITS = "dismissed_pay_later_split_ids"
        const val KEY_FIXED_MONTHLY_EXPENSES = "fixed_monthly_expenses"
        const val KEY_GOAL_MONTHLY = "goal_monthly"
        const val KEY_GOAL_TARGET = "goal_target"
        const val KEY_INACTIVE_PERSONS = "inactive_persons"
        const val KEY_INTEGRITY_MUTED = "integrity_muted_keys"
        const val KEY_LAST_MANUAL_ACCOUNT_ID = "last_manual_account_id"
        const val KEY_MERCHANT_TYPE_CORRECTIONS = "merchant_type_corrections"
        const val KEY_MERCHANT_TYPE_RULES = "merchant_type_rules"
        const val KEY_MONTHLY_SPEND_BUDGET = "monthly_spend_budget"
        const val KEY_NEVER_SUBSCRIPTION = "never_subscription_keys"
        const val KEY_NOT_BILL = "not_bill_ids"
        const val KEY_PAYCHECK_DAY_OF_MONTH = "paycheck_day_of_month"
        const val KEY_PERSONS = "persons"
    }
}

/**
 * The [PersonalPreferences] of Demo mode, in a file of their own ([FILE]) that starts over each time Demo mode
 * is switched on and is emptied when it is switched off.
 */
class DemoPreferences(prefs: SharedPreferences) : PersonalPreferences(prefs) {

    /** Starts over with the sample [people] and nothing else. */
    fun reset(people: List<String>) {
        prefs.edit().clear().putBoolean(KEY_STARTED, true).apply()
        persons = people
    }

    fun clear() = prefs.edit().clear().apply()

    /**
     * Until 0.202.0 Demo mode wrote the sample people over the user's own and kept those aside, in [aside].
     * Updating while Demo mode is on puts them back where they belong; every later call does nothing. The
     * user's own list is never emptied for want of a kept one.
     */
    fun takeOver(own: PersonalPreferences, aside: String, people: List<String>): Boolean {
        if (prefs.getBoolean(KEY_STARTED, false)) return false
        // Nothing kept aside and no sample people among the user's own: theirs were never swapped.
        if (aside.isNotBlank() || own.persons.containsAll(people)) own.personsRaw = aside
        reset(people)
        return true
    }

    companion object {
        const val FILE = "mmbank_demo_prefs"
        private const val KEY_STARTED = "demo_started"
    }
}

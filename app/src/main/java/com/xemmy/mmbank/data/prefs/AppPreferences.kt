package com.xemmy.mmbank.data.prefs

import android.content.Context
import com.xemmy.mmbank.domain.ai.AiProviderMode
import com.xemmy.mmbank.domain.model.BackgroundStyle
import com.xemmy.mmbank.domain.filter.PeriodUnit
import com.xemmy.mmbank.domain.model.ColorPalette
import com.xemmy.mmbank.domain.model.MotionLevel
import com.xemmy.mmbank.domain.model.ThemeMode

/** Non-sensitive app settings, and the user's own [PersonalPreferences]. */
class AppPreferences(context: Context) :
    PersonalPreferences(context.getSharedPreferences(FILE, Context.MODE_PRIVATE)),
    com.xemmy.mmbank.domain.backup.AutoBackupMemory {

    /** Currency assumed when a bank message carries an amount but no currency token. */
    var defaultCurrency: String
        get() = prefs.getString(KEY_DEFAULT_CURRENCY, "USD") ?: "USD"
        set(value) = prefs.edit().putString(KEY_DEFAULT_CURRENCY, value.trim().uppercase()).apply()

    /** Masks every amount on the dashboard until toggled back. */
    var hideBalances: Boolean
        get() = prefs.getBoolean(KEY_HIDE_BALANCES, false)
        set(value) = prefs.edit().putBoolean(KEY_HIDE_BALANCES, value).apply()

    /** Hides dust/zero-USD crypto holdings and wallets on the Dashboard. Default matches prior behavior. */
    var hideZeroBalances: Boolean
        get() = prefs.getBoolean(KEY_HIDE_ZERO_BALANCES, true)
        set(value) = prefs.edit().putBoolean(KEY_HIDE_ZERO_BALANCES, value).apply()

    /** Last format picked in Activity's export dialog (ExportFormat name); "" = CSV. */
    var activityExportFormat: String
        get() = prefs.getString(KEY_ACTIVITY_EXPORT_FORMAT, "") ?: ""
        set(value) = prefs.edit().putString(KEY_ACTIVITY_EXPORT_FORMAT, value).apply()

    /** Home screen section order/visibility, encoded by ScreenLayoutCodec; "" = default layout. */
    var homeLayoutRaw: String
        get() = prefs.getString(KEY_HOME_LAYOUT, "") ?: ""
        set(value) = prefs.edit().putString(KEY_HOME_LAYOUT, value).apply()

    /** "Due soon" was moved under Net worth once in an arrangement saved before 0.205.0; it stays where it is put after that. */
    var homeDueSoonPlaced: Boolean
        get() = prefs.getBoolean(KEY_HOME_DUE_SOON_PLACED, false)
        set(value) = prefs.edit().putBoolean(KEY_HOME_DUE_SOON_PLACED, value).apply()

    /** The one-time filing of Tabby top-ups and card payments (0.206.0) has run. */
    var tabbyMovesFiled: Boolean
        get() = prefs.getBoolean(KEY_TABBY_MOVES_FILED, false)
        set(value) = prefs.edit().putBoolean(KEY_TABBY_MOVES_FILED, value).apply()

    /** Insights screen section order/visibility, encoded by ScreenLayoutCodec; "" = default layout. */
    var insightsLayoutRaw: String
        get() = prefs.getString(KEY_INSIGHTS_LAYOUT, "") ?: ""
        set(value) = prefs.edit().putString(KEY_INSIGHTS_LAYOUT, value).apply()

    /** The user waved the Home "finish setting up" checklist away; it never returns. */
    var onboardingDismissed: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_DISMISSED, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING_DISMISSED, value).apply()

    /** When an encrypted backup was last exported (millis; 0 = never). The retention prune needs a recent one. */
    override var lastBackupAt: Long
        get() = prefs.getLong(KEY_LAST_BACKUP_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_BACKUP_AT, value).apply()

    /** Envelope budgets: unspent category cap carries into the next month (see BudgetRollover). Off by default. */
    var budgetRollover: Boolean
        get() = prefs.getBoolean(KEY_BUDGET_ROLLOVER, false)
        set(value) = prefs.edit().putBoolean(KEY_BUDGET_ROLLOVER, value).apply()

    /** Hides the whole Crypto (Binance) section from the Dashboard. */
    var hideCryptoBalance: Boolean
        get() = prefs.getBoolean(KEY_HIDE_CRYPTO_BALANCE, false)
        set(value) = prefs.edit().putBoolean(KEY_HIDE_CRYPTO_BALANCE, value).apply()

    /**
     * Leaves crypto's dollar value out of the net-worth total, independent of
     * [hideCryptoBalance] — the section can stay visible while its value is
     * excluded from totals, or vice versa.
     */
    var excludeCryptoFromTotal: Boolean
        get() = prefs.getBoolean(KEY_EXCLUDE_CRYPTO_FROM_TOTAL, false)
        set(value) = prefs.edit().putBoolean(KEY_EXCLUDE_CRYPTO_FROM_TOTAL, value).apply()

    /** Hides CREDIT_CARD accounts from the Dashboard's account list entirely. */
    var hideCreditCardBalance: Boolean
        get() = prefs.getBoolean(KEY_HIDE_CREDIT_CARD_BALANCE, false)
        set(value) = prefs.edit().putBoolean(KEY_HIDE_CREDIT_CARD_BALANCE, value).apply()

    /**
     * Leaves CREDIT_CARD accounts' balance out of the net-worth total,
     * independent of [hideCreditCardBalance] — the accounts can stay visible
     * while their value is excluded from totals, or vice versa.
     */
    var excludeCreditCardFromTotal: Boolean
        get() = prefs.getBoolean(KEY_EXCLUDE_CREDIT_CARD_FROM_TOTAL, false)
        set(value) = prefs.edit().putBoolean(KEY_EXCLUDE_CREDIT_CARD_FROM_TOTAL, value).apply()

    /** One-shot flag: the starter Tabby Card/Cash rules were inserted once. */
    var tabbyRulesSeeded: Boolean
        get() = prefs.getBoolean(KEY_TABBY_RULES_SEEDED, false)
        set(value) = prefs.edit().putBoolean(KEY_TABBY_RULES_SEEDED, value).apply()

    /** The one-time pass that named, categorised and linked old loan payments has run (see AppContainer.fileLoanPaymentsOnce). */
    var loanPaymentsFiled: Boolean
        get() = prefs.getBoolean(KEY_LOAN_PAYMENTS_FILED, false)
        set(value) = prefs.edit().putBoolean(KEY_LOAN_PAYMENTS_FILED, value).apply()

    /** The one-time pass that linked older loan payments to loans added after them has run (0.185.0). */
    var loanPaymentsLinked: Boolean
        get() = prefs.getBoolean(KEY_LOAN_PAYMENTS_LINKED, false)
        set(value) = prefs.edit().putBoolean(KEY_LOAN_PAYMENTS_LINKED, value).apply()

    /**
     * The one-time pass that filed existing Pay Later payments under their purchase's category and
     * person has run (see AppContainer.refileSplitsOnce).
     */
    var splitAttributionRefiled: Boolean
        get() = prefs.getBoolean(KEY_SPLIT_ATTRIBUTION_REFILED, false)
        set(value) = prefs.edit().putBoolean(KEY_SPLIT_ATTRIBUTION_REFILED, value).apply()

    /**
     * "Demo mode" is on: real accounts/transactions are hidden and disposable
     * sample data is shown instead. Persisted so the state survives a restart;
     * the demo rows themselves live in the DB tagged isDemo=1.
     */
    var demoModeEnabled: Boolean
        get() = prefs.getBoolean(KEY_DEMO_MODE_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_DEMO_MODE_ENABLED, value).apply()

    /**
     * Where versions before 0.202.0 kept the user's own people while Demo mode was on, with the
     * sample ones written over them. Read once after the update ([DemoPreferences.takeOver]).
     */
    var demoPersonsBackup: String
        get() = prefs.getString(KEY_DEMO_PERSONS_BACKUP, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DEMO_PERSONS_BACKUP, value).apply()

    /** Opt-in biometric app lock (lock on background + idle timeout). */
    var appLockEnabled: Boolean
        get() = prefs.getBoolean(KEY_APP_LOCK_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_APP_LOCK_ENABLED, value).apply()

    /** Minutes of inactivity before an enabled app lock re-engages. */
    var appLockTimeoutMinutes: Int
        get() = prefs.getInt(KEY_APP_LOCK_TIMEOUT_MIN, 5)
        set(value) = prefs.edit().putInt(KEY_APP_LOCK_TIMEOUT_MIN, value.coerceAtLeast(1)).apply()

    /**
     * Wall-clock millis when the app was last active (backgrounded or unlocked).
     * The app lock uses it to require auth only after the timeout has actually
     * elapsed, so a quick switch away and back doesn't re-prompt. 0 = never.
     */
    var appLockLastActiveAt: Long
        get() = prefs.getLong(KEY_APP_LOCK_LAST_ACTIVE, 0L)
        set(value) = prefs.edit().putLong(KEY_APP_LOCK_LAST_ACTIVE, value).apply()

    /**
     * Gate-2 local AI parsing: when on, messages the regex/signature parser
     * misses are forwarded to a local (loopback-only) OpenAI-compatible server
     * (e.g. the Off Grid app). Off by default; opt-in in Settings.
     */
    var aiParsingEnabled: Boolean
        get() = prefs.getBoolean(KEY_AI_PARSING_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_AI_PARSING_ENABLED, value).apply()

    /**
     * Full /v1/chat/completions URL of the local AI server. MUST be a loopback
     * address ([com.xemmy.mmbank.domain.ai.LoopbackGuard] rejects anything
     * else); the default targets the common on-device server port.
     */
    var aiEndpointUrl: String
        get() = prefs.getString(KEY_AI_ENDPOINT_URL, DEFAULT_AI_ENDPOINT) ?: DEFAULT_AI_ENDPOINT
        set(value) = prefs.edit().putString(KEY_AI_ENDPOINT_URL, value.trim()).apply()

    /** Model name sent in the chat request. Blank = let the server use its loaded model. */
    var aiModelName: String
        get() = prefs.getString(KEY_AI_MODEL_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_AI_MODEL_NAME, value.trim()).apply()

    /**
     * LOCAL (default): loopback-only, enforced in code and by the network
     * security config -- the original, hard privacy boundary. ONLINE is an
     * explicit opt-in to a cloud OpenAI-compatible API; the API key itself is
     * NOT stored here (see [com.xemmy.mmbank.data.prefs.SecureCredentialStore.aiApiKey]),
     * only this non-secret mode flag.
     */
    var aiProviderMode: AiProviderMode
        get() = runCatching {
            AiProviderMode.valueOf(prefs.getString(KEY_AI_PROVIDER_MODE, null) ?: AiProviderMode.LOCAL.name)
        }.getOrDefault(AiProviderMode.LOCAL)
        set(value) = prefs.edit().putString(KEY_AI_PROVIDER_MODE, value.name).apply()

    /**
     * Caps automatic Gate-2 escalations (see [com.xemmy.mmbank.domain.ai.AiDailyBudget]) to
     * this many per local day. Only the unattended background path is capped; the manual
     * "Parse with AI" action and the Settings test buttons are unaffected.
     */
    var aiDailyRequestLimit: Int
        get() = prefs.getInt(KEY_AI_DAILY_LIMIT, DEFAULT_AI_DAILY_LIMIT)
        set(value) = prefs.edit().putInt(KEY_AI_DAILY_LIMIT, value.coerceAtLeast(1)).apply()

    /** Local-day key (e.g. "2026-07-21") the automatic-parsing budget below was last consumed for. */
    var aiBudgetDayKey: String
        get() = prefs.getString(KEY_AI_BUDGET_DAY_KEY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_AI_BUDGET_DAY_KEY, value).apply()

    /** Automatic Gate-2 requests consumed so far on [aiBudgetDayKey]. Stale once the day rolls over. */
    var aiBudgetDayCount: Int
        get() = prefs.getInt(KEY_AI_BUDGET_DAY_COUNT, 0)
        set(value) = prefs.edit().putInt(KEY_AI_BUDGET_DAY_COUNT, value).apply()

    /**
     * Shops the AI category step was already asked about, as "name<TAB>millis" lines (see
     * [com.xemmy.mmbank.domain.categorize.AiCategoryFallback]). Not in backups: it is only a
     * 30-day "don't ask again" memory.
     */
    var aiCategoryAsked: String
        get() = prefs.getString(KEY_AI_CATEGORY_ASKED, "") ?: ""
        set(value) = prefs.edit().putString(KEY_AI_CATEGORY_ASKED, value).apply()

    /** App theme (Dark / Light / System). Dark by default; unknown stored values fall back to Dark. */
    var themeMode: ThemeMode
        get() = ThemeMode.fromStored(prefs.getString(KEY_THEME_MODE, null))
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value.name).apply()

    /** Last unit (week / month / year) chosen on the period bar; Month by default. */
    var periodUnit: PeriodUnit
        get() = PeriodUnit.fromStored(prefs.getString(KEY_PERIOD_UNIT, null))
        set(value) = prefs.edit().putString(KEY_PERIOD_UNIT, value.name).apply()

    /** Colour theme (Obsidian / Graphite). Obsidian by default; unknown stored values fall back to it. */
    var colorPalette: ColorPalette
        get() = ColorPalette.fromStored(prefs.getString(KEY_COLOR_PALETTE, null))
        set(value) = prefs.edit().putString(KEY_COLOR_PALETTE, value.name).apply()

    /** How much the app animates (Full / Subtle / Off). Full by default; unknown stored values fall back to it. */
    var motionLevel: MotionLevel
        get() = MotionLevel.fromStored(prefs.getString(KEY_MOTION_LEVEL, null))
        set(value) = prefs.edit().putString(KEY_MOTION_LEVEL, value.name).apply()

    /** Ambient background style drawn behind the whole app. Minimal Slate by default. */
    var backgroundPreset: BackgroundStyle
        get() = runCatching {
            BackgroundStyle.valueOf(prefs.getString(KEY_BACKGROUND_PRESET, null) ?: BackgroundStyle.MINIMAL_SLATE.name)
        }.getOrDefault(BackgroundStyle.MINIMAL_SLATE)
        set(value) = prefs.edit().putString(KEY_BACKGROUND_PRESET, value.name).apply()

    /**
     * Category-cap alerts already announced, as
     * `"{categoryId}:{yyyy-MM}:{NEAR|OVER}"` keys (see
     * [com.xemmy.mmbank.domain.budget.CategoryBudgetCalculator.alertKey]) --
     * so each threshold notifies once per category per month instead of on
     * every transaction that keeps it over the line.
     *
     * Keys carry their own month, so a new month alerts again with no reset
     * job. Old months are pruned on write to stop the set growing forever.
     */
    var categoryBudgetAlerts: Set<String>
        get() = prefs.getStringSet(KEY_CATEGORY_BUDGET_ALERTS, emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_CATEGORY_BUDGET_ALERTS, value).apply()

    /**
     * Opt-in daily reminder shortly before a detected subscription renews.
     *
     * **Off by default, deliberately.** Turning it on schedules one of the
     * app's periodic work items (see
     * [com.xemmy.mmbank.data.subscription.SubscriptionReminderWorker]); the
     * README sells "no background polling" as a battery property, so nothing is
     * scheduled until the user asks for it.
     *
     * A plain boolean rather than a reactive [com.xemmy.mmbank.di.AppContainer]
     * flow: only the Settings screen and the worker read it, so no other
     * ViewModel needs to reflect the change live.
     */
    var subscriptionRemindersEnabled: Boolean
        get() = prefs.getBoolean(KEY_SUBSCRIPTION_REMINDERS, false)
        set(value) = prefs.edit().putBoolean(KEY_SUBSCRIPTION_REMINDERS, value).apply()

    /** Renewals already announced ([com.xemmy.mmbank.domain.notify.PaymentReminders.Reminder.key]), pruned on each run. */
    var subscriptionRemindersSent: Set<String>
        get() = prefs.getStringSet(KEY_SUBSCRIPTION_REMINDERS_SENT, emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_SUBSCRIPTION_REMINDERS_SENT, value).apply()

    /**
     * Months of transaction history to keep before the opt-in retention job
     * (see [com.xemmy.mmbank.data.retention.TransactionRetentionWorker]) prunes
     * older, non-significant rows -- built on [com.xemmy.mmbank.domain.ai.AiRetentionScorer],
     * which phase-ai-c shipped without a job to consult it. `0` (the default)
     * means retention is off: nothing is ever deleted and nothing is scheduled,
     * same off-by-default posture as [subscriptionRemindersEnabled].
     */
    var transactionRetentionMonths: Int
        get() = prefs.getInt(KEY_TRANSACTION_RETENTION_MONTHS, 0)
        set(value) = prefs.edit().putInt(KEY_TRANSACTION_RETENTION_MONTHS, value.coerceAtLeast(0)).apply()

    /**
     * Last version of the one-time ledger re-classification pass that ran
     * (see AppContainer.reclassifyLedgerOnce). 0 = never.
     */
    var ledgerKindBackfillVersion: Int
        get() = prefs.getInt(KEY_LEDGER_KIND_BACKFILL_VERSION, 0)
        set(value) = prefs.edit().putInt(KEY_LEDGER_KIND_BACKFILL_VERSION, value).apply()

    /**
     * Opt-in daily reminder shortly before a manually tracked [com.xemmy.mmbank.domain.model.Bill]
     * is due. Same off-by-default posture as [subscriptionRemindersEnabled],
     * and independent of it -- a user may want one reminder stream but not
     * the other.
     */
    var billRemindersEnabled: Boolean
        get() = prefs.getBoolean(KEY_BILL_REMINDERS, false)
        set(value) = prefs.edit().putBoolean(KEY_BILL_REMINDERS, value).apply()

    /**
     * Opt-in phone notification when a freshly captured charge is far above
     * what that merchant usually costs (see
     * [com.xemmy.mmbank.domain.intelligence.SpendAnomalyDetector]). Off by
     * default; the in-app Smart insight shows regardless. Plain boolean: only
     * Settings writes it and only the capture-path hook reads it.
     */
    var unusualChargeAlertsEnabled: Boolean
        get() = prefs.getBoolean(KEY_UNUSUAL_CHARGE_ALERTS, false)
        set(value) = prefs.edit().putBoolean(KEY_UNUSUAL_CHARGE_ALERTS, value).apply()

    /**
     * Opt-in new-payment alert with category buttons (see
     * [com.xemmy.mmbank.domain.notify.NewPaymentAlert]). Off by default, not in backups. Plain
     * boolean: only Settings writes it and only the capture-path hook reads it.
     */
    var newPaymentAlertsEnabled: Boolean
        get() = prefs.getBoolean(KEY_NEW_PAYMENT_ALERTS, false)
        set(value) = prefs.edit().putBoolean(KEY_NEW_PAYMENT_ALERTS, value).apply()

    /**
     * Opt-in "big spending day" notification (see [com.xemmy.mmbank.domain.advice.SpendAlert]). Off by
     * default, not in backups. Plain boolean: only Settings writes it and only the capture-path hook reads it.
     */
    var spendDayAlertsEnabled: Boolean
        get() = prefs.getBoolean(KEY_SPEND_DAY_ALERTS, false)
        set(value) = prefs.edit().putBoolean(KEY_SPEND_DAY_ALERTS, value).apply()

    /** Epoch day the big-spending-day alert was last posted (-1 = never), so it fires at most once a day. */
    var spendDayAlertLastDay: Long
        get() = prefs.getLong(KEY_SPEND_DAY_ALERT_LAST_DAY, -1L)
        set(value) = prefs.edit().putLong(KEY_SPEND_DAY_ALERT_LAST_DAY, value).apply()

    /**
     * Opt-in payday "pay yourself first" reminder (see [com.xemmy.mmbank.domain.advice.PaydayReminder]
     * and [com.xemmy.mmbank.data.advice.PaydayReminderWorker]). Off by default, not in backups.
     */
    var paydayRemindersEnabled: Boolean
        get() = prefs.getBoolean(KEY_PAYDAY_REMINDERS, false)
        set(value) = prefs.edit().putBoolean(KEY_PAYDAY_REMINDERS, value).apply()

    /** Epoch day the payday reminder was last posted (-1 = never): once per pay cycle. */
    var paydayReminderLastSentDay: Long
        get() = prefs.getLong(KEY_PAYDAY_REMINDER_LAST_SENT, -1L)
        set(value) = prefs.edit().putLong(KEY_PAYDAY_REMINDER_LAST_SENT, value).apply()

    /** Opt-in weekly encrypted backup into [autoBackupFolderUri] (see AutoBackupWorker). Off by default, not in backups. */
    override var autoBackupEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_BACKUP, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_BACKUP, value).apply()

    /** The folder (a persisted SAF tree URI) automatic backups are written to; "" = none chosen. */
    override var autoBackupFolderUri: String
        get() = prefs.getString(KEY_AUTO_BACKUP_FOLDER, "") ?: ""
        set(value) = prefs.edit().putString(KEY_AUTO_BACKUP_FOLDER, value).apply()

    /** When the last automatic backup was written (millis; 0 = never). */
    override var autoBackupLastAt: Long
        get() = prefs.getLong(KEY_AUTO_BACKUP_LAST, 0L)
        set(value) = prefs.edit().putLong(KEY_AUTO_BACKUP_LAST, value).apply()

    /** One line about the last automatic attempt ("Saved mmbank-auto-….mmb", or why it failed); "" = none yet. */
    override var autoBackupStatus: String
        get() = prefs.getString(KEY_AUTO_BACKUP_STATUS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_AUTO_BACKUP_STATUS, value).apply()

    // --- Capture health (see domain/intelligence/CaptureHealthEvaluator) ---
    // Plain values written by the capture services and read by Home's
    // banner. 0 = never recorded.

    /** Last time any notification reached the listener (throttled heartbeat). */
    var captureLastEventAt: Long
        get() = prefs.getLong(KEY_CAPTURE_LAST_EVENT, 0L)
        set(value) = prefs.edit().putLong(KEY_CAPTURE_LAST_EVENT, value).apply()

    var captureListenerConnectedAt: Long
        get() = prefs.getLong(KEY_CAPTURE_CONNECTED, 0L)
        set(value) = prefs.edit().putLong(KEY_CAPTURE_CONNECTED, value).apply()

    var captureListenerDisconnectedAt: Long
        get() = prefs.getLong(KEY_CAPTURE_DISCONNECTED, 0L)
        set(value) = prefs.edit().putLong(KEY_CAPTURE_DISCONNECTED, value).apply()

    /** Home's capture-health banner stays hidden until this time ("Snooze 24h"). */
    var captureHealthSnoozedUntil: Long
        get() = prefs.getLong(KEY_CAPTURE_SNOOZED_UNTIL, 0L)
        set(value) = prefs.edit().putLong(KEY_CAPTURE_SNOOZED_UNTIL, value).apply()

    /** Home's "Automatic backup isn't working" stays hidden until this time ("Snooze 24h"). */
    var backupWarningSnoozedUntil: Long
        get() = prefs.getLong(KEY_BACKUP_SNOOZED_UNTIL, 0L)
        set(value) = prefs.edit().putLong(KEY_BACKUP_SNOOZED_UNTIL, value).apply()

    /**
     * Opt-in weekly "what changed" notification (see
     * [com.xemmy.mmbank.data.digest.WeeklyDigestWorker]). Off by default;
     * Home's weekly card shows the same digest regardless.
     */
    var weeklyDigestNotificationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_WEEKLY_DIGEST_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_WEEKLY_DIGEST_ENABLED, value).apply()

    // --- App PIN attempts and screenshot blocking (Phase 18.7) ---

    /** Wrong app-PIN tries since the last correct one (see [com.xemmy.mmbank.domain.auth.PinAttemptLimiter]). */
    var pinFailedAttempts: Int
        get() = prefs.getInt(KEY_PIN_FAILED_ATTEMPTS, 0)
        set(value) = prefs.edit().putInt(KEY_PIN_FAILED_ATTEMPTS, value).apply()

    /** No app-PIN tries are checked before this time. */
    var pinLockedUntil: Long
        get() = prefs.getLong(KEY_PIN_LOCKED_UNTIL, 0L)
        set(value) = prefs.edit().putLong(KEY_PIN_LOCKED_UNTIL, value).apply()

    /**
     * "Block screenshots": `FLAG_SECURE` app-wide. Mirrored by
     * [com.xemmy.mmbank.di.AppContainer.secureScreen], since MainActivity must
     * react live while Settings changes it.
     */
    var secureScreenEnabled: Boolean
        get() = prefs.getBoolean(KEY_SECURE_SCREEN, false)
        set(value) = prefs.edit().putBoolean(KEY_SECURE_SCREEN, value).apply()

    /** ISO week ("2026-W45") the weekly digest was last sent for, so a week is never sent twice. */
    var weeklyDigestLastSentKey: String
        get() = prefs.getString(KEY_WEEKLY_DIGEST_LAST_SENT, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_WEEKLY_DIGEST_LAST_SENT, value).apply()

    /**
     * Due bills, card payments, Pay Later and loan payments already announced
     * ([com.xemmy.mmbank.domain.notify.PaymentReminders.Reminder.key]), pruned on each run.
     */
    var paymentRemindersSent: Set<String>
        get() = prefs.getStringSet(KEY_BILL_REMINDERS_SENT, emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_BILL_REMINDERS_SENT, value).apply()

    private companion object {
        const val FILE = "mmbank_prefs"
        const val DEFAULT_AI_ENDPOINT = "http://127.0.0.1:11434/v1/chat/completions"
        const val KEY_AI_PARSING_ENABLED = "ai_parsing_enabled"
        const val KEY_AI_ENDPOINT_URL = "ai_endpoint_url"
        const val KEY_AI_MODEL_NAME = "ai_model_name"
        const val KEY_AI_PROVIDER_MODE = "ai_provider_mode"
        const val KEY_AI_DAILY_LIMIT = "ai_daily_limit"
        const val KEY_AI_BUDGET_DAY_KEY = "ai_budget_day_key"
        const val KEY_AI_BUDGET_DAY_COUNT = "ai_budget_day_count"
        const val KEY_AI_CATEGORY_ASKED = "ai_category_asked"
        const val DEFAULT_AI_DAILY_LIMIT = 50
        const val KEY_DEFAULT_CURRENCY = "default_currency"
        const val KEY_HIDE_BALANCES = "hide_balances"
        const val KEY_HIDE_ZERO_BALANCES = "hide_zero_balances"
        const val KEY_ACTIVITY_EXPORT_FORMAT = "activity_export_format"
        const val KEY_HOME_LAYOUT = "home_layout"
        const val KEY_TABBY_MOVES_FILED = "tabby_moves_filed"
        const val KEY_HOME_DUE_SOON_PLACED = "home_due_soon_placed"
        const val KEY_INSIGHTS_LAYOUT = "insights_layout"
        const val KEY_BUDGET_ROLLOVER = "budget_rollover"
        const val KEY_LAST_BACKUP_AT = "last_backup_at"
        const val KEY_ONBOARDING_DISMISSED = "onboarding_dismissed"
        const val KEY_HIDE_CRYPTO_BALANCE = "hide_crypto_balance"
        const val KEY_EXCLUDE_CRYPTO_FROM_TOTAL = "exclude_crypto_from_total"
        const val KEY_HIDE_CREDIT_CARD_BALANCE = "hide_credit_card_balance"
        const val KEY_EXCLUDE_CREDIT_CARD_FROM_TOTAL = "exclude_credit_card_from_total"
        const val KEY_TABBY_RULES_SEEDED = "tabby_rules_seeded"
        const val KEY_LOAN_PAYMENTS_FILED = "loan_payments_filed"
        const val KEY_LOAN_PAYMENTS_LINKED = "loan_payments_linked"
        const val KEY_SPLIT_ATTRIBUTION_REFILED = "split_attribution_refiled"
        const val KEY_DEMO_MODE_ENABLED = "demo_mode_enabled"
        const val KEY_DEMO_PERSONS_BACKUP = "demo_persons_backup"
        const val KEY_APP_LOCK_ENABLED = "app_lock_enabled"
        const val KEY_APP_LOCK_TIMEOUT_MIN = "app_lock_timeout_min"
        const val KEY_APP_LOCK_LAST_ACTIVE = "app_lock_last_active_at"
        const val KEY_DESIGN_MODE = "design_mode"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_COLOR_PALETTE = "color_palette"
        const val KEY_MOTION_LEVEL = "motion_level"
        const val KEY_PERIOD_UNIT = "period_unit"
        const val KEY_FILTER_BAR_LAYOUT = "filter_bar_layout"
        const val KEY_BACKGROUND_PRESET = "background_preset"
        const val KEY_CATEGORY_BUDGET_ALERTS = "category_budget_alerts"
        const val KEY_SUBSCRIPTION_REMINDERS = "subscription_reminders_enabled"
        const val KEY_SUBSCRIPTION_REMINDERS_SENT = "subscription_reminders_sent"
        const val KEY_TRANSACTION_RETENTION_MONTHS = "transaction_retention_months"
        const val KEY_LEDGER_KIND_BACKFILL_VERSION = "ledger_kind_backfill_version"
        const val KEY_BILL_REMINDERS = "bill_reminders_enabled"
        const val KEY_UNUSUAL_CHARGE_ALERTS = "unusual_charge_alerts_enabled"
        const val KEY_SPEND_DAY_ALERTS = "spend_day_alerts_enabled"
        const val KEY_NEW_PAYMENT_ALERTS = "new_payment_alerts_enabled"
        const val KEY_SPEND_DAY_ALERT_LAST_DAY = "spend_day_alert_last_day"
        const val KEY_AUTO_BACKUP = "auto_backup_enabled"
        const val KEY_AUTO_BACKUP_FOLDER = "auto_backup_folder"
        const val KEY_AUTO_BACKUP_LAST = "auto_backup_last_at"
        const val KEY_AUTO_BACKUP_STATUS = "auto_backup_status"
        const val KEY_PAYDAY_REMINDERS = "payday_reminders_enabled"
        const val KEY_PAYDAY_REMINDER_LAST_SENT = "payday_reminder_last_sent_day"
        const val KEY_CAPTURE_LAST_EVENT = "capture_last_event_at"
        const val KEY_CAPTURE_CONNECTED = "capture_listener_connected_at"
        const val KEY_CAPTURE_DISCONNECTED = "capture_listener_disconnected_at"
        const val KEY_CAPTURE_SNOOZED_UNTIL = "capture_health_snoozed_until"
        const val KEY_BACKUP_SNOOZED_UNTIL = "backup_warning_snoozed_until"
        const val KEY_WEEKLY_DIGEST_ENABLED = "weekly_digest_notifications_enabled"
        const val KEY_WEEKLY_DIGEST_LAST_SENT = "weekly_digest_last_sent"
        const val KEY_PIN_FAILED_ATTEMPTS = "pin_failed_attempts"
        const val KEY_PIN_LOCKED_UNTIL = "pin_locked_until"
        const val KEY_SECURE_SCREEN = "secure_screen_enabled"
        const val KEY_BILL_REMINDERS_SENT = "bill_reminders_sent"
    }
}

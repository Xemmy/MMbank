package com.xemmy.mmbank.ui.screens.search

import com.xemmy.mmbank.ui.navigation.Routes
import com.xemmy.mmbank.ui.screens.plan.PlanEntry
import com.xemmy.mmbank.ui.screens.settings.SettingsEntry
import com.xemmy.mmbank.ui.screens.settings.title
import com.xemmy.mmbank.ui.util.Say

/**
 * Every screen and setting the search can jump to. The Plan tools come
 * straight from [PlanEntry] and the Settings rows from [SettingsEntry], so a
 * new one is searchable the day it is added; the keyword text is what lets
 * "pin" find App lock and "forex" find Currency & preferences.
 */
object SearchDestinations {

    private val settingsKeywords: Map<SettingsEntry, String> = mapOf(
        SettingsEntry.CAPTURE to "sms notifications listener permission battery",
        SettingsEntry.IMPORT to "paste backlog ignore mute",
        SettingsEntry.RULES to "regex bank message format sender",
        SettingsEntry.AI to "ai model online provider privacy gemma",
        SettingsEntry.NOTIFICATIONS to "alerts reminders weekly digest unusual charge subscription bill due",
        SettingsEntry.PREFERENCES to "main default currency forex exchange rates default person retention",
        SettingsEntry.MONEY_PROFILE to "advice family dependents visa job income emergency fund target payday salary day",
        SettingsEntry.CATEGORIES_PEOPLE to "category people person manage",
        SettingsEntry.LABELS to "tags label tag transactions rename merge",
        SettingsEntry.MERCHANT_RENAMES to "merchant rename alias name subscription",
        SettingsEntry.APPEARANCE to "theme dark light background style colours colors palette graphite obsidian green motion animation animations confetti reduce",
        SettingsEntry.SECURITY to "pin biometric fingerprint password lock security screenshot",
        SettingsEntry.BACKUP to "export import encrypted file mmb",
        SettingsEntry.INTEGRITY to "reconcile bank balance compare books",
        SettingsEntry.DATA_HEALTH to "data quality trust duplicates review backup capture no account exchange rate",
        SettingsEntry.BINANCE to "crypto exchange api keys",
        SettingsEntry.DIAGNOSTICS to "crash log errors capture log",
        SettingsEntry.DEMO to "sample data",
    )

    private fun tabs(say: Say) = listOf(
        place(say("tab_home", "Home"), "Home", "dashboard overview net worth", Routes.HOME),
        place(say("tab_activity", "Activity"), "Activity", "transactions list history", Routes.ACTIVITY),
        place(say("tab_insights", "Insights"), "Insights", "analytics charts spending trends", Routes.INSIGHTS),
        place(say("tab_plan", "Plan"), "Plan", "budgets bills goals", Routes.PLAN),
        place(say("tab_accounts", "Accounts"), "Accounts", "balances cards banks", Routes.ACCOUNTS),
    )

    private fun tools(say: Say) = listOf(
        place(say("insights_monthly_report", "Monthly report"), "Monthly report", "statement month export", Routes.MONTHLY_REPORT),
        place(
            say("advice_act_close", "Close the month"), "Close the month",
            "monthly close checklist review reconcile bills subscriptions report", Routes.MONTHLY_CLOSE,
        ),
        place(
            say("monthly_report_year_in_review", "Year in review"), "Year in review",
            "annual yearly summary totals wrapped", Routes.YEAR_IN_REVIEW,
        ),
        place(
            say("insights_money_coach", "Money coach"), "Money coach",
            "advice tips next step health check emergency fund debt savings", Routes.ADVICE,
        ),
        place(
            say("insights_financial_copilot", "Financial Copilot"), "Financial Copilot",
            "ask question chat assistant", Routes.COPILOT,
        ),
        place(
            say("review_title", "To review"), "To review",
            "review uncategorized categorize queue inbox suggestions", Routes.REVIEW_TRANSACTIONS,
        ),
        place(
            say("integrity_compare_with_a_bank_statement", "Compare with a bank statement"), "Compare with a bank statement",
            "reconcile csv statement missing transactions", Routes.STATEMENT_RECONCILE,
        ),
    )

    private fun planTools(say: Say) = PlanEntry.entries.map { entry ->
        val key = "plan_entry_${entry.name.lowercase()}"
        place(say(key, entry.title), entry.title, "${entry.subtitle} ${say("${key}_about", entry.subtitle)}", entry.route)
    }

    private fun settings(say: Say) = settingsKeywords.map { (entry, words) ->
        place(entry.title(say), entry.title(), words, entry.route)
    }

    /** The English name keeps finding a place when the app is in Arabic: people type both. */
    private fun place(title: String, englishTitle: String, words: String, route: String) =
        SearchDestination(title, if (title == englishTitle) words else "$englishTitle $words", route)

    /** Every place, named in the app language. */
    fun all(say: Say = Say.English): List<SearchDestination> = tabs(say) + planTools(say) + tools(say) + settings(say)

    private val oftenNeeded = listOf(
        Routes.REVIEW_TRANSACTIONS, Routes.MONTHLY_REPORT, Routes.BILLS, Routes.SUBSCRIPTIONS,
        Routes.STATEMENT_RECONCILE, SettingsEntry.BACKUP.route,
    )

    /** The places offered before anything is typed: useful, and not a tap away already. */
    fun often(say: Say = Say.English): List<SearchDestination> {
        val byRoute = all(say).associateBy { it.route }
        return oftenNeeded.mapNotNull(byRoute::get)
    }

    /** Keywords for every [SettingsEntry], so a test can prove none was forgotten. */
    internal val settingsEntriesCovered: Set<SettingsEntry> get() = settingsKeywords.keys
}

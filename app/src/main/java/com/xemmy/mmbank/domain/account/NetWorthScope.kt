package com.xemmy.mmbank.domain.account

import com.xemmy.mmbank.domain.ledger.OwnMove
import com.xemmy.mmbank.domain.model.Account

/**
 * The one rule for which accounts count toward net worth: every account unless the user switched
 * "Count in net worth" off. An excluded account keeps its balance, history, debts and reminders;
 * only the net-worth sums (Home, the Insights trend, the monthly report, financial health) leave
 * it out. Pure so every screen applies the same rule.
 */
object NetWorthScope {

    /** The exchange the app can connect to. */
    const val EXCHANGE = "Binance"

    /**
     * Whether [account] counts. With [exchangeAdded] (the connected exchange's own balance is added
     * to the total), a crypto account kept by hand for that exchange doesn't: it would count twice.
     */
    fun counts(account: Account, exchangeAdded: Boolean = false): Boolean =
        !account.excludeFromTotals && !(exchangeAdded && OwnMove.standsFor(account, EXCHANGE))

    fun filter(accounts: List<Account>): List<Account> = accounts.filter { counts(it) }

    /** True when [accounts] holds at least one account left out of net worth (to show a notice). */
    fun anyExcluded(accounts: List<Account>): Boolean = accounts.any { !counts(it) }
}

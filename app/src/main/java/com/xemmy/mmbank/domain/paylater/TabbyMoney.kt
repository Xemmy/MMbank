package com.xemmy.mmbank.domain.paylater

import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection

/**
 * The user's own money moving through Tabby (0.206.0): a top-up of the Tabby balance and a payment
 * of the Tabby Card. Both are told from the notification's text alone, which is all a stored row
 * keeps. Pure.
 */
object TabbyMoney {

    /** Starts with the card-payment rule prefix, so the kind detector reads it as one. */
    const val CARD_PAYMENT_RULE = "builtin.en.transfer.tabby-card"

    private val TOP_UP = Regex("your\\s+new\\s+balance\\s+is", RegexOption.IGNORE_CASE)
    private val CARD_PAYMENT = Regex("Tabby\\s+Card\\s+statement", RegexOption.IGNORE_CASE)

    /** Money that reached the Tabby balance. Only a move of the user's own when a bank debit matches it. */
    fun isTopUp(direction: TransactionDirection?, body: String?, sender: String?): Boolean =
        direction == TransactionDirection.CREDIT && body != null && PayLaterProviders.isProviderSender(sender) &&
            TOP_UP.containsMatchIn(body)

    /** Tabby thanking for a payment of its card. */
    fun isCardPayment(direction: TransactionDirection?, body: String?, sender: String?): Boolean =
        direction == TransactionDirection.DEBIT && body != null && PayLaterProviders.isProviderSender(sender) &&
            CARD_PAYMENT.containsMatchIn(body)

    fun isTopUp(tx: Transaction): Boolean = isTopUp(tx.direction, tx.rawMessage, tx.sender)

    fun isCardPayment(tx: Transaction): Boolean = isCardPayment(tx.direction, tx.rawMessage, tx.sender)

    /** The one account that holds the Tabby balance, or null when there is none or several. */
    fun balanceAccount(accounts: List<Account>, currency: String): Account? = named(accounts, currency) {
        it == AccountType.CHECKING || it == AccountType.SAVINGS || it == AccountType.CASH
    }

    /** The one Tabby Card account, or null when there is none or several. */
    fun cardAccount(accounts: List<Account>, currency: String): Account? =
        named(accounts, currency) { it == AccountType.CREDIT_CARD }

    private fun named(accounts: List<Account>, currency: String, fits: (AccountType) -> Boolean): Account? =
        accounts.filter {
            !it.archived && !it.isDemo && fits(it.type) && it.currencyCode.equals(currency, ignoreCase = true) &&
                (PayLaterProviders.namesTabby(it.name) || PayLaterProviders.namesTabby(it.bankName))
        }.singleOrNull()
}

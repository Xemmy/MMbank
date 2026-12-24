package com.xemmy.mmbank.domain.account

import com.xemmy.mmbank.domain.account.CreditCardStatusCalculator.CardStatus
import com.xemmy.mmbank.domain.account.CreditCardStatusCalculator.Status
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.days
import java.time.LocalDate
import java.time.ZoneId

/**
 * Where every credit card stands on its next payment, and which ones are due soon. Reminding about
 * them is decided with every other payment, in [com.xemmy.mmbank.domain.notify.PaymentReminders]. Pure.
 */
object CardPaymentReminders {

    data class CardReminder(val accountId: Long, val accountName: String, val currencyCode: String, val status: CardStatus)

    /**
     * Status of every credit card in [accounts], balances taken from the
     * same ledger entries every screen uses. Shared by the reminders, the
     * Dashboard and the Accounts screen so they can't disagree.
     */
    fun build(
        accounts: List<Account>,
        transactions: List<Transaction>,
        entries: List<AccountBalanceCalculator.LedgerEntry>,
        today: LocalDate,
        /** The converter [entries] went through; required so no caller can forget foreign-currency rows. */
        fx: LedgerFx?,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<CardReminder> {
        val cards = accounts.filter { it.type == AccountType.CREDIT_CARD }
        if (cards.isEmpty()) return emptyList()
        val net = AccountBalanceCalculator.netByAccount(entries)
        return cards.map { card ->
            CardReminder(
                accountId = card.id,
                accountName = card.name,
                currencyCode = card.currencyCode,
                status = CreditCardStatusCalculator.status(
                    account = card,
                    balance = AccountBalanceCalculator.balanceOf(card, net),
                    transactions = transactions,
                    today = today,
                    zone = zone,
                    fx = fx,
                ),
            )
        }
    }

    /** Cards with a payment due within a week or overdue, most urgent first -- the Dashboard strip. */
    fun dueSoon(cards: List<CardReminder>): List<CardReminder> =
        cards.filter { it.status.status == Status.DUE_SOON || it.status.status == Status.OVERDUE }
            .sortedBy { it.status.daysUntilDue }

    /** "due in 3 days", "due today", "was due 2 days ago". */
    fun whenText(daysUntilDue: Long, say: Say = Say.English): String = when {
        daysUntilDue < 0L -> say("due_when_overdue", "was due %1\$s ago", say.days(-daysUntilDue))
        daysUntilDue == 0L -> say("due_when_today", "due today")
        daysUntilDue == 1L -> say("due_when_tomorrow", "due tomorrow")
        else -> say("due_when_in_days", "due in %1\$s", say.days(daysUntilDue))
    }
}

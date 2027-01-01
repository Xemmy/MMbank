package com.xemmy.mmbank.domain.account

import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType

/**
 * The account a new manual entry starts on (0.181.0), so it doesn't land in "Unassigned" unless the
 * user picks one every time.
 *
 * 1. The account the last manual entry was saved on, while it is still open.
 * 2. Else the only account a payment can come from (current, savings, cash or a card), when there
 *    is exactly one: no choice to make.
 * 3. Else none: the user picks, as before.
 *
 * A loan, crypto or investment account is never guessed; it is kept only when the user chose it
 * last time.
 */
object DefaultAccount {

    private val SPENDABLE = setOf(AccountType.CHECKING, AccountType.SAVINGS, AccountType.CASH, AccountType.CREDIT_CARD)

    fun pick(lastManualAccountId: Long?, accounts: List<Account>): Long? {
        val open = accounts.filterNot { it.archived }
        open.firstOrNull { it.id == lastManualAccountId }?.let { return it.id }
        return open.filter { it.type in SPENDABLE }.singleOrNull()?.id
    }
}

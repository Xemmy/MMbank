package com.xemmy.mmbank.ui.screens.accounts

import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.util.Say
import java.math.BigDecimal

/**
 * An account balance is signed, but MoneyText takes a magnitude plus a kind.
 * Negative balances (money owed) render with a minus sign via SPEND; zero and
 * positive balances render unsigned via TRANSFER (the neutral, no-sign kind).
 */
fun balanceKind(balance: BigDecimal): TransactionKind =
    if (balance.signum() < 0) TransactionKind.SPEND else TransactionKind.TRANSFER

/** The unsigned amount handed to MoneyText alongside [balanceKind]. */
fun balanceMagnitude(balance: BigDecimal): Double = balance.abs().toDouble()

/**
 * What stands under an account's name wherever it is listed: the bank, where the name doesn't say it
 * already, the kind of account, and the last digits of its number.
 */
fun accountDetails(account: Account, say: Say = Say.English): List<String> = listOfNotNull(
    account.bankName?.trim()?.takeIf { it.isNotEmpty() && !account.name.contains(it, ignoreCase = true) },
    accountTypeLabel(account.type, say),
    account.accountNumber?.trim()?.takeIf { it.isNotEmpty() }?.let { "••" + it.takeLast(4) },
)

/** The figure an account card leads with. [stillOwed]: a loan's own amount owed, not a balance. */
data class AccountHeadline(val amount: BigDecimal, val stillOwed: Boolean)

/**
 * A loan leads with what is still owed, as the user entered it: its ledger balance is usually 0,
 * which read as "nothing owed". Net worth doesn't use that figure, so it is labelled, not signed.
 */
fun accountHeadline(type: AccountType, balance: BigDecimal, outstanding: BigDecimal?): AccountHeadline =
    if (type == AccountType.LOAN && outstanding != null && outstanding.signum() > 0) {
        AccountHeadline(outstanding, stillOwed = true)
    } else {
        AccountHeadline(balance, stillOwed = false)
    }

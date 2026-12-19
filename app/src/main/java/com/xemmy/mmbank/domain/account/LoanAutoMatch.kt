package com.xemmy.mmbank.domain.account

import com.xemmy.mmbank.domain.intelligence.LoanPayment
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.BankNames
import com.xemmy.mmbank.domain.model.Transaction
import java.math.BigDecimal

/**
 * Finds the LOAN account a captured loan payment belongs to (0.145.0). Pure. First hit wins:
 *  1. the facility reference in the message is the loan's number (or sits in its notes);
 *  2. same bank and the amount is within 1% of the loan's instalment;
 *  3. the only loan at that bank.
 * More than one candidate at a step means no link: a wrong link is worse than none.
 */
object LoanAutoMatch {

    private val TOLERANCE = BigDecimal("0.01")

    /** Compares a ref with a stored number: equal, or one ends with the other's last 4+ characters. */
    internal fun refMatches(ref: String, stored: String?): Boolean {
        val s = LoanPayment.normalize(stored)
        if (s.length < 4 || ref.length < 4) return false
        return ref == s || ref.endsWith(s) || s.endsWith(ref)
    }

    fun match(accounts: List<Account>, tx: Transaction): Long? {
        val loans = accounts.filter { it.type == AccountType.LOAN && !it.archived && !it.isDemo }
        if (loans.isEmpty()) return null

        LoanPayment.refOf(tx.rawMessage)?.let { ref ->
            val byRef = loans.filter { refMatches(ref, it.accountNumber) || LoanPayment.normalize(it.loanNotes).contains(ref) }
            if (byRef.size == 1) return byRef.single().id
            if (byRef.size > 1) return null
        }

        val bank = BankNames.displayName(tx.sender)?.lowercase()
        val sameBank = loans.filter { sameBank(it.bankName, bank) }
        if (sameBank.isEmpty()) return null

        val byAmount = sameBank.filter { loan ->
            val due = loan.nextInstallmentAmount
            due != null && due.signum() > 0 && tx.amount.subtract(due).abs() <= due.multiply(TOLERANCE)
        }
        if (byAmount.size == 1) return byAmount.single().id
        if (byAmount.size > 1) return null

        return sameBank.singleOrNull()?.id
    }

    private fun sameBank(accountBank: String?, txBank: String?): Boolean {
        val a = accountBank?.trim()?.lowercase().orEmpty()
        val t = txBank?.trim().orEmpty()
        if (a.isEmpty() || t.isEmpty()) return false
        return a == t || a.contains(t) || t.contains(a)
    }
}

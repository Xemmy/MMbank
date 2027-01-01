package com.xemmy.mmbank.domain.ledger

import com.xemmy.mmbank.domain.ledger.IntegrityChecker.Issue
import com.xemmy.mmbank.domain.ledger.IntegrityChecker.LinkProblem
import com.xemmy.mmbank.domain.ledger.IntegrityChecker.SetupItem
import com.xemmy.mmbank.domain.ledger.IntegrityChecker.Type
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.util.Say
import java.math.BigDecimal

/**
 * What an [Issue] says, in words. Pure and formatter-injected (money and date
 * come from the UI's own formatters), so the sentences a user will read are
 * unit tested instead of living inside a composable.
 */
object IntegrityWording {

    data class Text(val title: String, val detail: String)

    fun describe(
        issue: Issue,
        accountName: String?,
        money: (BigDecimal, String) -> String,
        date: (Long) -> String,
        say: Say = Say.English,
    ): Text {
        val account = accountName ?: say("integrity_an_account", "An account")
        val currency = issue.currencyCode.orEmpty()
        val one = issue.count == 1
        val n = issue.count.toString()
        return when (issue.type) {
            Type.BALANCE_DRIFT -> {
                val drift = issue.amount ?: BigDecimal.ZERO
                val bank = money(issue.bankBalance ?: BigDecimal.ZERO, currency)
                val app = money(effectiveApp(issue), currency)
                val said = issue.asOfMillis?.let { say("integrity_drift_on", "Your bank said %1\$s on %2\$s but MMbank adds up to %3\$s.", bank, date(it), app) }
                    ?: say("integrity_drift_undated", "Your bank said %1\$s but MMbank adds up to %2\$s.", bank, app)
                val missing = if (drift.signum() > 0) {
                    say("integrity_money_in_missing", "Money in (a deposit, refund or payment) may be missing.")
                } else {
                    say("integrity_money_out_missing", "Money out (a purchase, fee or withdrawal) may be missing.")
                }
                Text(
                    title = say("integrity_drift", "%1\$s differs from your bank by %2\$s", account, money(drift.abs(), currency)),
                    detail = "$said $missing",
                )
            }
            Type.UNPAIRED_MOVE -> {
                val kind = issue.transactionKind ?: TransactionKind.TRANSFER
                Text(
                    title = say(
                        "integrity_unpaired",
                        "%1\$s of %2\$s has no matching other side",
                        say("kind_" + kind.name.lowercase(), kind.label),
                        money(issue.amount ?: BigDecimal.ZERO, currency),
                    ),
                    detail = listOfNotNull(
                        issue.asOfMillis?.let { say("integrity_from", "From %1\$s.", date(it)) },
                        say("integrity_unpaired_body", "A message for the other account may be missing, or that account isn't tracked in MMbank. If it really is a purchase, change its type."),
                    ).joinToString(" "),
                )
            }
            Type.BROKEN_LINK -> Text(
                title = say("integrity_broken", "A linked pair doesn't add up"),
                detail = when (issue.linkProblem) {
                    LinkProblem.PARTNER_MISSING -> say("integrity_broken_missing", "The other side of this transfer was deleted.")
                    LinkProblem.NOT_MUTUAL -> say("integrity_broken_one_way", "One side points at a transaction that doesn't point back.")
                    LinkProblem.AMOUNT_DIFFERS -> say("integrity_broken_amounts", "The two sides are in the same currency but different amounts.")
                    LinkProblem.SAME_ACCOUNT -> say("integrity_broken_same", "Both sides are on the same account, so nothing actually moved.")
                    null -> say("integrity_broken_other", "These two transactions are linked inconsistently.")
                },
            )
            Type.UNASSIGNED -> if (one) {
                Text(say("integrity_unassigned_one", "1 transaction is in no account"), say("integrity_unassigned_one_body", "It counts in Spent and Received but in no balance. Assign it to an account."))
            } else {
                Text(say("integrity_unassigned_many", "%1\$s transactions are in no account", n), say("integrity_unassigned_many_body", "They count in Spent and Received but in no balance. Assign them to an account."))
            }
            Type.CURRENCY_MISMATCH -> Text(
                title = if (one) say("integrity_currency_one", "%1\$s: 1 transaction in another currency", account) else say("integrity_currency_many", "%1\$s: %2\$s transactions in another currency", account, n),
                detail = say("integrity_currency_body", "Balances add amounts at face value, so this account can't be checked against your bank."),
            )
            Type.CARD_SETUP -> {
                val limit = SetupItem.CREDIT_LIMIT in issue.setupMissing
                val due = SetupItem.DUE_DAY in issue.setupMissing
                Text(
                    title = when {
                        limit && due -> say("integrity_setup_both", "%1\$s: add a credit limit and a payment due day", account)
                        limit -> say("integrity_setup_limit", "%1\$s: add a credit limit", account)
                        else -> say("integrity_setup_due", "%1\$s: add a payment due day", account)
                    },
                    detail = listOfNotNull(
                        if (issue.blocksBankCheck) say("integrity_setup_limit_body", "Your bank reports available credit, but it can only be checked once the limit is set.") else null,
                        if (due) say("integrity_setup_due_body", "The due day is needed for payment reminders.") else null,
                    ).joinToString(" "),
                )
            }
        }
    }

    /** The app-side balance the drift was measured against: bank minus drift. */
    private fun effectiveApp(issue: Issue): BigDecimal =
        (issue.bankBalance ?: BigDecimal.ZERO) - (issue.amount ?: BigDecimal.ZERO)
}

package com.xemmy.mmbank.domain.account

import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.BankNames
import com.xemmy.mmbank.domain.model.ReportedBalanceKind
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.util.Digits
import java.math.BigDecimal

/**
 * "5 messages from card ••4543 -- add it?" Groups captured transactions that
 * belong to no account by the account/card ending their message revealed, when
 * that ending matches none of the user's accounts. Pure, so the grouping and
 * the type guess are unit tested.
 *
 * Grouped per (ending, currency): a backfill puts every row of a group into one
 * account, and mixing currencies there would silently corrupt its balance.
 */
object UnknownAccountSuggestions {

    data class Suggestion(
        /** Digits only, at least [AccountNumberMatcher.MIN_DIGITS] long. */
        val digits: String,
        val currencyCode: String,
        val transactionIds: List<Long>,
        /** Distinct sender labels, most frequent first. */
        val senders: List<String>,
        val suggestedType: AccountType,
        /** The newest balance a message of this group printed, if any. */
        val latestReportedBalance: BigDecimal?,
        val latestReportedKind: ReportedBalanceKind?,
        val latestReportedAtMillis: Long?,
        val latestAtMillis: Long,
    ) {
        val count: Int get() = transactionIds.size

        private val ending: String get() = "••" + digits.takeLast(4)

        /** What the user is shown as the name of the thing: "card ••4543". */
        fun label(say: Say = Say.English): String =
            if (suggestedType == AccountType.CREDIT_CARD) {
                say("accounts_ending_card", "card %1\$s", ending)
            } else {
                say("accounts_ending_account", "account %1\$s", ending)
            }

        /** A name to start from, "ADIB ••4543": the bank its messages come from. Empty when that isn't known. */
        fun suggestedName(): String =
            senders.firstNotNullOfOrNull { BankNames.displayName(it)?.takeIf { bank -> bank != "SMS" } }?.let { "$it $ending" }.orEmpty()
    }

    fun suggest(transactions: List<Transaction>, accounts: List<Account>): List<Suggestion> {
        val known = accounts.flatMap {
            AccountNumberMatcher.numbersOf(
                AccountNumberMatcher.Candidate(it.id, it.accountNumber, it.cardEndings, it.currencyCode),
            )
        }.distinct()

        return transactions
            .asSequence()
            // "History only" rows were set aside on purpose: no account is wanted for them.
            .filter { it.needsAccount }
            .mapNotNull { tx ->
                val digits = Digits.only(tx.accountNumberSuffix)
                if (digits.length < AccountNumberMatcher.MIN_DIGITS) return@mapNotNull null
                // An ending that overlaps any account is not unknown: the matcher either already
                // files it there or refused on a tie, which is a different problem to solve.
                if (known.any { digits.endsWith(it) || it.endsWith(digits) }) return@mapNotNull null
                Triple(digits, tx.currencyCode.uppercase(), tx)
            }
            .groupBy({ it.first to it.second }, { it.third })
            .map { (key, rows) -> build(key.first, key.second, rows) }
            .sortedWith(compareByDescending<Suggestion> { it.count }.thenByDescending { it.latestAtMillis })
    }

    private fun build(digits: String, currency: String, rows: List<Transaction>): Suggestion {
        val newestFirst = rows.sortedWith(compareByDescending<Transaction> { it.timestampMillis }.thenByDescending { it.id })
        val withBalance = newestFirst.firstOrNull { it.reportedBalance != null }
        val kind = withBalance?.reportedBalanceKind
        return Suggestion(
            digits = digits,
            currencyCode = currency,
            transactionIds = rows.map { it.id },
            senders = rows.mapNotNull { it.sender?.trim()?.takeIf(String::isNotEmpty) }
                .groupingBy { it }.eachCount()
                .entries.sortedByDescending { it.value }.map { it.key },
            // A printed "available credit" only ever comes from a card.
            suggestedType = if (kind == ReportedBalanceKind.AVAILABLE_CREDIT) AccountType.CREDIT_CARD else AccountType.CHECKING,
            latestReportedBalance = withBalance?.reportedBalance,
            latestReportedKind = kind,
            latestReportedAtMillis = withBalance?.timestampMillis,
            latestAtMillis = newestFirst.first().timestampMillis,
        )
    }

    /**
     * The new account for "Add as new account": carries the ending as its account
     * number and an opening balance that reconciles it with the bank's printed
     * balance (see [OpeningBalanceSolver]); zero when no message printed one.
     */
    fun newAccountFor(
        suggestion: Suggestion,
        rows: List<Transaction>,
        name: String,
        type: AccountType,
        creditLimit: BigDecimal? = null,
    ): Account = Account(
        name = name.trim(),
        type = type,
        currencyCode = suggestion.currencyCode,
        accountNumber = suggestion.digits,
        creditLimit = if (type == AccountType.CREDIT_CARD) creditLimit else null,
        openingBalance = OpeningBalanceSolver.solve(type, rows, creditLimit) ?: BigDecimal.ZERO,
    )

    /** "It's my existing account": [existing] with the ending added to its card endings, nothing else touched. */
    fun linkTo(existing: Account, suggestion: Suggestion): Account =
        AccountMerge.merge(
            existing,
            // Only the ending is offered; merge appends it to the card endings and touches nothing else.
            existing.copy(accountNumber = null, cardEndings = suggestion.digits, bankName = null, notes = null, iban = null, swift = null, accountTitle = null),
        ).account
}

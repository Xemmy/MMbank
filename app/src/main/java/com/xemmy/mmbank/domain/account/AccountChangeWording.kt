package com.xemmy.mmbank.domain.account

import com.xemmy.mmbank.domain.model.AccountChange
import com.xemmy.mmbank.domain.model.AccountChangeSource
import com.xemmy.mmbank.domain.model.AccountChangeType
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.join

/**
 * Plain-language wording for an [AccountChange], kept pure so each sentence is
 * unit tested. The [Line.headline] never contains an amount; anything that
 * does ([Line.from], [Line.to], [Line.extra]) is flagged by [Line.sensitive]
 * so the screen can mask it when balances are hidden.
 */
object AccountChangeWording {

    /**
     * @param sensitive true when [from], [to] or [extra] carry amounts: mask all three while balances are hidden.
     * @param by who made the change, as a short phrase ("you", "retention clean-up").
     */
    data class Line(
        val headline: String,
        val from: String? = null,
        val to: String? = null,
        val extra: String? = null,
        val sensitive: Boolean = false,
        val by: String = "you",
    )

    private val moneyFields = setOf("openingBalance", "creditLimit", "outstandingBalance", "nextInstallment")

    fun fieldLabel(field: String?, say: Say = Say.English): String = when (field) {
        "name" -> say("change_field_name", "Name")
        "type" -> say("change_field_type", "Type")
        "currency" -> say("change_field_currency", "Currency")
        "accountNumber" -> say("change_field_accountnumber", "Account number")
        "cardEndings" -> say("change_field_cardendings", "Card endings")
        "bankName" -> say("change_field_bankname", "Bank")
        "accountTitle" -> say("change_field_accounttitle", "Account title")
        "iban" -> say("change_field_iban", "IBAN")
        "swift" -> say("change_field_swift", "SWIFT")
        "creditLimit" -> say("change_field_creditlimit", "Credit limit")
        "statementDay" -> say("change_field_statementday", "Statement day")
        "dueDay" -> say("change_field_dueday", "Due day")
        "outstandingBalance" -> say("change_field_outstandingbalance", "Outstanding balance")
        "nextInstallment" -> say("change_field_nextinstallment", "Next installment")
        "profitRate" -> say("change_field_profitrate", "Profit rate")
        "maturity" -> say("change_field_maturity", "Maturity date")
        "notes" -> say("change_field_notes", "Notes")
        "loanNotes" -> say("change_field_loannotes", "Loan notes")
        "fxTolerance" -> say("change_field_fxtolerance", "Foreign-charge price tolerance")
        "openingBalance" -> say("change_field_openingbalance", "Opening balance")
        else -> say("change_field_details", "Details")
    }

    private fun rowFieldWord(field: String, say: Say): String? = when (field) {
        "amount" -> say("change_word_amount", "amount")
        "direction" -> say("change_word_direction", "direction")
        "currency" -> say("change_word_currency", "currency")
        "date" -> say("change_word_date", "date")
        else -> null
    }

    fun by(source: AccountChangeSource, say: Say = Say.English): String = when (source) {
        AccountChangeSource.USER -> say("change_by_you", "you")
        AccountChangeSource.CAPTURE_SUGGESTION -> say("change_by_suggestion", "a suggestion from your messages")
        AccountChangeSource.RETENTION -> say("change_by_retention", "retention clean-up")
        AccountChangeSource.BACKUP_RESTORE -> say("change_by_backup", "a backup restore")
        AccountChangeSource.HISTORY_FILING -> say("change_by_filing", "MMbank, to keep your balance")
    }

    /** "amount", "amount and date", "amount, direction and date". */
    internal fun joinWords(words: List<String>, say: Say = Say.English): String {
        if (words.size < 2) return words.firstOrNull().orEmpty()
        val listed = words.dropLast(1).reduce { a, b -> say("list_comma", "%1\$s, %2\$s", a, b) }
        return say("list_and", "%1\$s and %2\$s", listed, words.last())
    }

    /** The account a row came from or went to, as stored; the change log keeps it in English. */
    private fun otherAccount(name: String?, say: Say): String = when {
        name.isNullOrBlank() -> say("change_another_account", "another account")
        name == NO_ACCOUNT -> say("change_no_account", "No account")
        else -> name
    }

    /** How the change log stores "in no account" ([com.xemmy.mmbank.domain.ledger.LedgerChangeDiff]). */
    private const val NO_ACCOUNT = "No account"

    /** [count] > 1 describes a bulk move or delete collapsed into one line (see [AccountTimeline]). */
    fun line(change: AccountChange, count: Int = 1, say: Say = Say.English): Line {
        val who = by(change.source, say)
        val merchant = change.note?.takeIf { it.isNotBlank() }
        return when (change.type) {
            AccountChangeType.CREATED ->
                Line(say("change_created", "Account created"), to = change.newValue, extra = fieldLabel("openingBalance", say), sensitive = true, by = who)

            AccountChangeType.DETAILS_EDITED -> {
                val money = change.field in moneyFields
                // A date stored as epoch millis reads as noise; the headline says it changed.
                val showValues = change.field != "maturity"
                Line(
                    say("change_field_changed", "%1\$s changed", fieldLabel(change.field, say)),
                    from = change.oldValue.takeIf { showValues },
                    to = change.newValue.takeIf { showValues },
                    sensitive = money,
                    by = who,
                )
            }

            AccountChangeType.OPENING_BALANCE_CHANGED ->
                if (change.source == AccountChangeSource.HISTORY_FILING) {
                    // The balance did not move; the opening balance underneath it did. Lead with the reason.
                    Line(
                        BalanceNeutralFiling.summaryIn(merchant, say) ?: say("change_filed", "Older transactions filed, balance kept"),
                        from = change.oldValue,
                        to = change.newValue,
                        extra = fieldLabel("openingBalance", say),
                        sensitive = true,
                        by = who,
                    )
                } else {
                    Line(say("change_opening", "Opening balance changed"), from = change.oldValue, to = change.newValue, sensitive = true, by = who)
                }

            AccountChangeType.BALANCE_ADJUSTED -> Line(
                say("change_adjusted", "Balance adjusted"),
                extra = listOfNotNull(BalanceChangeReason.labelFor(change.reason, say), change.note?.trim()?.takeIf { it.isNotEmpty() })
                    .distinct()
                    .let { say.join(it, " — ") }
                    .ifEmpty { null },
                by = who,
            )

            AccountChangeType.ARCHIVED -> Line(say("change_archived", "Account archived"), by = who)
            AccountChangeType.RESTORED -> Line(say("change_restored", "Account restored"), by = who)
            AccountChangeType.DELETED -> Line(say("change_deleted", "Account deleted"), from = change.oldValue, by = who)

            AccountChangeType.TRANSACTION_EDITED -> {
                val words = change.field.orEmpty().split(',').mapNotNull { rowFieldWord(it.trim(), say) }
                Line(
                    if (words.isEmpty()) say("change_tx_edited", "Transaction edited") else say("change_tx_edited_what", "Transaction edited: %1\$s", joinWords(words, say)),
                    from = change.oldValue,
                    to = change.newValue,
                    extra = merchant,
                    sensitive = true,
                    by = who,
                )
            }

            AccountChangeType.TRANSACTION_MOVED_IN -> {
                val from = otherAccount(change.oldValue, say)
                Line(
                    if (count > 1) say("change_moved_in_many", "%1\$s transactions moved in from %2\$s", count.toString(), from) else say("change_moved_in", "Transaction moved in from %1\$s", from),
                    extra = change.note.takeIf { count == 1 },
                    sensitive = count == 1,
                    by = who,
                )
            }

            AccountChangeType.TRANSACTION_MOVED_OUT -> {
                val to = otherAccount(change.newValue, say)
                Line(
                    if (count > 1) say("change_moved_out_many", "%1\$s transactions moved out to %2\$s", count.toString(), to) else say("change_moved_out", "Transaction moved out to %1\$s", to),
                    extra = change.note.takeIf { count == 1 },
                    sensitive = count == 1,
                    by = who,
                )
            }

            AccountChangeType.TRANSACTION_DELETED -> Line(
                if (count > 1) say("change_tx_deleted_many", "%1\$s transactions deleted", count.toString()) else say("change_tx_deleted", "Transaction deleted"),
                from = change.oldValue.takeIf { count == 1 },
                extra = merchant.takeIf { count == 1 },
                sensitive = count == 1,
                by = who,
            )

            AccountChangeType.RETENTION_FOLDED -> Line(
                say("change_folded", "Old transactions folded into the opening balance"),
                from = change.oldValue,
                to = change.newValue,
                sensitive = true,
                by = who,
            )

            AccountChangeType.BACKUP_RESTORED ->
                Line(say("change_backup", "Restored from a backup"), to = change.newValue, extra = fieldLabel("openingBalance", say), sensitive = true, by = who)
        }
    }
}

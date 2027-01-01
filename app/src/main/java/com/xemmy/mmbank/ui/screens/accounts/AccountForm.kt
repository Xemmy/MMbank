package com.xemmy.mmbank.ui.screens.accounts

import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.util.Digits
import com.xemmy.mmbank.util.AmountInput
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.Currencies
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId

/**
 * Parses an amount the way people type it: "1,250.50", " -300 ", "2 000".
 * Null for blank or unparseable input. Shared by the account form and the
 * balance-adjust dialog so the two never disagree about what "1,000" means.
 */
internal fun parseMoneyInput(raw: String): BigDecimal? =
    AmountInput.parse(raw)

/** Human name for an account type, for pickers and labels. */
internal fun accountTypeLabel(type: AccountType, say: Say = Say.English): String = when (type) {
    AccountType.CHECKING -> say("accounts_type_checking", "Current / checking")
    AccountType.SAVINGS -> say("accounts_type_savings", "Savings")
    AccountType.CASH -> say("accounts_type_cash", "Cash wallet")
    AccountType.CREDIT_CARD -> say("accounts_type_credit_card", "Credit card")
    AccountType.LOAN -> say("accounts_type_loan", "Loan")
    AccountType.CRYPTO_SPOT -> say("accounts_type_crypto", "Crypto")
    AccountType.INVESTMENT -> say("accounts_type_investment", "Investment")
}

/** Which optional sections the account form shows for a type. */
internal fun AccountType.hasCards(): Boolean =
    this == AccountType.CHECKING || this == AccountType.SAVINGS || this == AccountType.CREDIT_CARD

internal fun AccountType.isCreditCard(): Boolean = this == AccountType.CREDIT_CARD

internal fun AccountType.isLoan(): Boolean = this == AccountType.LOAN

/** Money you owe rather than have: a card or a loan. */
internal fun AccountType.isOwed(): Boolean = isCreditCard() || isLoan()

/**
 * Everything the account dialog collects, as typed. Pure, so validation and
 * the "which fields belong to which type" rule are unit tested rather than
 * buried in a composable.
 */
internal data class AccountFormInput(
    val name: String,
    val type: AccountType,
    val currency: String,
    val openingBalance: String,
    val accountNumber: String = "",
    val cardEndings: String = "",
    val bankName: String = "",
    val accountTitle: String = "",
    val iban: String = "",
    val swift: String = "",
    val notes: String = "",
    // Credit card
    val creditLimit: String = "",
    val statementDay: String = "",
    // Credit card (payment due) and loan (installment due)
    val dueDay: String = "",
    // Loan
    val outstanding: String = "",
    val nextInstallment: String = "",
    val profitRate: String = "",
    val maturity: String = "",
    val loanNotes: String = "",
    /** Percent a foreign-currency charge may drift and still be one subscription; blank = the standard 12. */
    val fxTolerance: String = "",
)

internal enum class AccountField {
    NAME, CURRENCY, OPENING, CREDIT_LIMIT, STATEMENT_DAY, DUE_DAY, OUTSTANDING, INSTALLMENT, PROFIT_RATE, MATURITY, FX_TOLERANCE,
}

/** "8", "8%", "7,5" or "٧٫٥٪" -> 8.0 / 7.5; null when blank or not a number. */
internal fun parseFxTolerance(raw: String): Double? = AmountInput.percent(raw)

internal object AccountFormValidator {

    /** Field -> problem, for every field that's filled in wrong. Empty = savable. */
    fun errors(input: AccountFormInput, say: Say = Say.English): Map<AccountField, String> = buildMap {
        val notANumber = say("accounts_error_not_a_number", "Not a number")
        val day = say("accounts_error_day", "Day 1-31")
        if (input.name.isBlank()) put(AccountField.NAME, say("accounts_error_name", "Give it a name"))
        if (Currencies.codeIn(input.currency) == null) put(AccountField.CURRENCY, say("accounts_error_currency", "Choose a currency"))
        if (parseMoneyInput(input.openingBalance.ifBlank { "0" }) == null) put(AccountField.OPENING, notANumber)
        if (input.fxTolerance.isNotBlank()) {
            val pct = parseFxTolerance(input.fxTolerance)
            if (pct == null || pct < 0.0 || pct > 30.0) put(AccountField.FX_TOLERANCE, say("accounts_error_fx_tolerance", "0 to 30"))
        }

        if (input.type.isCreditCard()) {
            if (input.creditLimit.isNotBlank()) {
                val limit = parseMoneyInput(input.creditLimit)
                if (limit == null || limit.signum() <= 0) put(AccountField.CREDIT_LIMIT, say("accounts_error_positive", "A positive amount"))
            }
            if (!isDayOrBlank(input.statementDay)) put(AccountField.STATEMENT_DAY, day)
        }
        if (input.type.isCreditCard() || input.type.isLoan()) {
            if (!isDayOrBlank(input.dueDay)) put(AccountField.DUE_DAY, day)
        }
        if (input.type.isLoan()) {
            if (input.outstanding.isNotBlank() && parseMoneyInput(input.outstanding) == null) {
                put(AccountField.OUTSTANDING, notANumber)
            }
            if (input.nextInstallment.isNotBlank() && parseMoneyInput(input.nextInstallment) == null) {
                put(AccountField.INSTALLMENT, notANumber)
            }
            if (input.profitRate.isNotBlank()) {
                val rate = AmountInput.percent(input.profitRate)
                if (rate == null || rate < 0) put(AccountField.PROFIT_RATE, say("accounts_error_rate", "A rate like 5.49"))
            }
            if (input.maturity.isNotBlank() && parseIsoDate(input.maturity) == null) {
                put(AccountField.MATURITY, say("accounts_error_date", "Use YYYY-MM-DD"))
            }
        }
    }

    /**
     * [existing] updated from [input]. Fields that don't apply to the chosen
     * type are cleared, so switching a "loan" to a current account doesn't
     * leave a hidden outstanding balance behind. Call only when [errors] is
     * empty.
     */
    fun apply(existing: Account, input: AccountFormInput, zone: ZoneId = ZoneId.systemDefault()): Account {
        val type = input.type
        fun text(s: String) = s.trim().takeIf { it.isNotEmpty() }
        fun day(s: String) = AmountInput.wholeNumber(s)?.takeIf { it in 1..31 }
        val card = type.isCreditCard()
        val loan = type.isLoan()
        return existing.copy(
            name = input.name.trim(),
            type = type,
            currencyCode = input.currency.trim().uppercase(),
            openingBalance = parseMoneyInput(input.openingBalance) ?: BigDecimal.ZERO,
            notes = text(input.notes),
            accountNumber = text(input.accountNumber),
            cardEndings = if (type.hasCards()) normalizeCardEndings(input.cardEndings) else null,
            bankName = text(input.bankName),
            accountTitle = text(input.accountTitle),
            iban = text(input.iban),
            swift = text(input.swift),
            creditLimit = if (card) parseMoneyInput(input.creditLimit) else null,
            statementCycleDay = if (card) day(input.statementDay) else null,
            dueDayOfMonth = if (card || loan) day(input.dueDay) else null,
            outstandingBalance = if (loan) parseMoneyInput(input.outstanding) else null,
            nextInstallmentAmount = if (loan) parseMoneyInput(input.nextInstallment) else null,
            profitRatePa = if (loan) AmountInput.percent(input.profitRate) else null,
            maturityDateMillis = if (loan) {
                parseIsoDate(input.maturity)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
            } else {
                null
            },
            loanNotes = if (loan) text(input.loanNotes) else null,
            fxTolerancePercent = parseFxTolerance(input.fxTolerance)?.coerceIn(0.0, 30.0),
        )
    }

    /** "4321, *8765 ,  12" -> "4321, 8765": digits only (Arabic digits read as 0-9), at least 3, de-duplicated. Null when nothing's left. */
    fun normalizeCardEndings(raw: String): String? =
        raw.split(',', ';', '/', '\n', ' ')
            .map { Digits.only(it) }
            .filter { it.length >= 3 }
            .distinct()
            .joinToString(", ")
            .takeIf { it.isNotEmpty() }

    private fun isDayOrBlank(s: String) = s.isBlank() || AmountInput.wholeNumber(s)?.let { it in 1..31 } == true

    private fun parseIsoDate(s: String): LocalDate? = runCatching { LocalDate.parse(s.trim()) }.getOrNull()
}

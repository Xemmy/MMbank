package com.xemmy.mmbank.domain.usecase

import com.xemmy.mmbank.domain.categorize.TypedCategory
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.AssignmentSource
import com.xemmy.mmbank.domain.model.Currencies
import com.xemmy.mmbank.domain.model.SpendingCategory
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.util.AmountInput
import java.math.BigDecimal

/**
 * Turns what the quick-add sheet collected -- an amount and an optional
 * merchant -- into a cash spend (backlog B.5 #1), or says why it can't. The
 * sheet opens from a launcher shortcut or a Quick Settings tile so a coffee
 * paid in cash is two taps and a number, not a trip through the app.
 *
 * The row lands on the user's cash account when there is one (preferring one
 * in the same currency), else on [build]'s `fallbackAccountId` (the account
 * the last manual entry used, see `DefaultAccount`), and unassigned otherwise,
 * where the Unassigned warning will surface it. The shop's name files it under a category the way a
 * captured message would be ([TypedCategory]), and it belongs to the default person. It is an ordinary manual SPEND: visible in
 * Activity, editable and deletable like any other.
 */
object QuickAdd {

    sealed interface Result {
        data class Ok(val transaction: Transaction) : Result
        data class Invalid(val reason: String) : Result
    }

    const val MAX_AMOUNT = 10_000_000L
    const val MAX_MERCHANT_CHARS = 60
    const val RULE_LABEL = "Quick add"

    fun build(
        amountText: String,
        merchantText: String,
        currency: String,
        accounts: List<Account>,
        nowMillis: Long,
        fallbackAccountId: Long? = null,
        category: TypedCategory.Found? = null,
        person: String? = null,
        say: Say = Say.English,
    ): Result {
        val amount = parseAmount(amountText)?.stripTrailingZeros()
            ?: return Result.Invalid(say("quickadd_need_amount", "Enter an amount, like 12.50"))
        if (amount.signum() <= 0) return Result.Invalid(say("quickadd_zero", "The amount must be more than zero"))
        if (amount > BigDecimal(MAX_AMOUNT)) return Result.Invalid(say("quickadd_too_large", "That amount is too large"))

        val code = currency.trim().uppercase().ifEmpty { return Result.Invalid(say("quickadd_no_currency", "No currency is set")) }
        // 1.255 is a real price in Kuwait, and a slip of the finger in dirhams.
        val decimals = maxOf(2, Currencies.decimals(code))
        if (amount.scale() > decimals) return Result.Invalid(say("quickadd_decimals", "Use at most %1\$s decimals", decimals.toString()))
        val merchant = merchantText.trim().take(MAX_MERCHANT_CHARS).takeIf { it.isNotBlank() }
        val cash = accounts.filter { it.type == AccountType.CASH && !it.archived }
        val account = cash.firstOrNull { it.currencyCode.equals(code, ignoreCase = true) } ?: cash.firstOrNull()
            ?: accounts.firstOrNull { it.id == fallbackAccountId && !it.archived }

        return Result.Ok(
            Transaction(
                amount = if (amount.scale() < 0) amount.setScale(0) else amount,
                currencyCode = code,
                direction = TransactionDirection.DEBIT,
                merchant = merchant,
                source = TransactionSource.MANUAL,
                timestampMillis = nowMillis,
                accountId = account?.id,
                matchedRuleName = RULE_LABEL,
                categoryId = category?.categoryId,
                categorySource = category?.source ?: AssignmentSource.DEFAULT,
                spendingCategory = category?.spendingCategory ?: SpendingCategory.UNCATEGORIZED,
                person = person?.trim()?.takeIf { it.isNotEmpty() },
                kind = TransactionKind.SPEND,
                // The user entered it, so automation never second-guesses it.
                kindUserSet = true,
            ),
        )
    }

    /** What the sheet says as it closes: where the spend went, so a wrong category is noticed. */
    fun savedText(categoryName: String?, demo: Boolean, say: Say = Say.English): String = when {
        demo -> say("quickadd_saved_demo", "Saved with the Demo mode data")
        categoryName != null -> say("quickadd_saved_under", "Saved under %1\$s", categoryName)
        else -> say("vm_saved", "Saved")
    }

    /** "12.5", "1,250.00" and "12,5" (a decimal comma) all read as numbers; anything with a sign or a letter is null. */
    internal fun parseAmount(text: String): BigDecimal? =
        if (text.any { it.isLetter() || it == '-' || it == '+' }) null else AmountInput.parse(text)
}

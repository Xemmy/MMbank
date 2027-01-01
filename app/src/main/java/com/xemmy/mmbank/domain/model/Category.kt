package com.xemmy.mmbank.domain.model

import java.math.BigDecimal

/**
 * A user-facing spending category. The starter set (Groceries, Dining, …) is
 * seeded once on first run; [isCustom] marks categories created later — either
 * by hand via [com.xemmy.mmbank.ui.components.CategoryPickerBottomSheet] or
 * accepted from an AI suggestion in the Uncategorized queue — so the UI can
 * tell the two apart without a separate flag table.
 */
data class Category(
    val id: Long = 0,
    val name: String,
    val icon: String,
    val colorHex: String,
    val isCustom: Boolean = false,
    /** Optional monthly spend cap in the transaction's currency; null = no cap. */
    val monthlyCap: BigDecimal? = null,
    /**
     * Parent category, for a two-level hierarchy (e.g. "Dining" under "Food").
     * A parent's [com.xemmy.mmbank.domain.budget.CategoryBudgetCalculator] status
     * rolls up its children's spend on top of its own, so its cap reads as a
     * combined budget. Null = a top-level category.
     */
    val parentCategoryId: Long? = null,
    /** Position in lists and pickers; lower comes first. New categories go to the end. */
    val sortOrder: Int = 0,
    /** Whether this category is for money going out or coming in. Only sorts and groups; never hides one. */
    val flow: CategoryFlow = CategoryFlow.EXPENSE,
    /**
     * Whether spending here is a need or a want, as the user set it; null = not set, so the advice
     * engine falls back to a default from the name (see [com.xemmy.mmbank.domain.advice.SpendKindResolver]).
     */
    val spendKind: com.xemmy.mmbank.domain.advice.SpendKind? = null,
)

/** Which side of the ledger a [Category] mostly belongs to. */
enum class CategoryFlow {
    EXPENSE,
    INCOME,
    ;

    companion object {
        fun fromStored(value: String?): CategoryFlow = entries.firstOrNull { it.name == value } ?: EXPENSE
    }
}

/**
 * A learned merchant -> category rule, consulted at capture time (see
 * [com.xemmy.mmbank.domain.parser.CategoryMatcher]) so future transactions
 * from the same merchant self-categorize without asking again.
 *
 * [pending] distinguishes a confirmed rule (categoryId set, matched by
 * [com.xemmy.mmbank.domain.parser.CategoryMatcher]) from an unconfirmed AI
 * guess awaiting human approval (categoryId null, the suggested* fields carry
 * the proposal) — mirrors the existing pending-[ParsingRule] pattern used by
 * [com.xemmy.mmbank.domain.ai.AiSelfHealingRuleGenerator].
 */
data class MerchantCategoryMapping(
    val id: Long = 0,
    /**
     * Case-insensitively compared against the whole merchant string when
     * [isExactMatch] is true; otherwise treated as a case-insensitive regex
     * tested against it.
     */
    val merchantPattern: String,
    val categoryId: Long?,
    val isExactMatch: Boolean = true,
    val pending: Boolean = false,
    val suggestedName: String? = null,
    val suggestedIcon: String? = null,
    val suggestedColorHex: String? = null,
)

/**
 * A learned merchant -> account rule, consulted at capture time (see
 * [com.xemmy.mmbank.domain.parser.AccountMatcher]) after the account number in
 * the message fails to identify an account.
 *
 * The sibling of [MerchantCategoryMapping], kept as its own table rather than
 * a column on that one: the two learnings are independent, and folding them
 * together would mean category maintenance (`repointMappings`,
 * `deleteByCategory`) destroying account knowledge as a side effect.
 *
 * [merchantPattern] holds the raw merchant the user corrected, never a
 * normalized key — see [com.xemmy.mmbank.domain.parser.MerchantNormalizer].
 */
data class MerchantAccountMapping(
    val id: Long = 0,
    val merchantPattern: String,
    val accountId: Long,
    val createdAt: Long = System.currentTimeMillis(),
)

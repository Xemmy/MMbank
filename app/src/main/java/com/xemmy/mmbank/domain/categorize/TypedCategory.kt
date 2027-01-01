package com.xemmy.mmbank.domain.categorize

import com.xemmy.mmbank.domain.model.AssignmentSource
import com.xemmy.mmbank.domain.model.CategoryMigrationMapping
import com.xemmy.mmbank.domain.model.SpendingCategory
import com.xemmy.mmbank.domain.parser.CaptureCategoryResolver
import com.xemmy.mmbank.domain.parser.MerchantCategorizer

/**
 * The category a shop's name leads to when the user types the payment themselves (the add page and
 * Quick add), found in the order a captured message follows ([CaptureCategoryResolver]): what they
 * taught for the shop, their rule for that kind of shop, the bundled shop list, then a keyword.
 *
 * A guess of the AI still waiting for approval is not asked about: unlike a capture, the person is
 * right there and can pick another category.
 */
class TypedCategory(
    private val taught: suspend (merchant: String) -> Long?,
    private val typeRules: () -> Map<MerchantType, Long>,
    private val idByName: suspend (String) -> Long?,
    /** Null for a category that is gone. */
    private val nameById: suspend (Long) -> String?,
) {

    data class Found(
        val categoryId: Long,
        val name: String,
        val source: AssignmentSource,
        /** The older fixed category that goes with it, for the parts that still read that one. */
        val spendingCategory: SpendingCategory,
    )

    suspend fun of(merchant: String?): Found? {
        val shop = merchant?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val keyword = MerchantCategorizer.categorize(shop)
        val listed = if (keyword == SpendingCategory.LOANS) null else {
            MerchantDirectoryMatcher.match(shop)?.takeIf { it.confidence != DirectoryConfidence.LOW }
        }
        val resolution = CaptureCategoryResolver.decide(
            confirmedCategoryId = taught(shop)?.takeIf { nameById(it) != null },
            hasPendingSuggestion = false,
            bridgedCategoryId = idOf(keyword),
            directoryCategoryId = idOf(listed?.category),
            typeRuleCategoryId = listed?.type?.let { typeRules()[it] }?.takeIf { nameById(it) != null },
        )
        val id = resolution.categoryId ?: return null
        val name = nameById(id) ?: return null
        return Found(id, name, resolution.source, CategoryMigrationMapping.CATEGORY_NAME_TO_ENUM[name] ?: SpendingCategory.UNCATEGORIZED)
    }

    private suspend fun idOf(category: SpendingCategory?): Long? = category
        ?.takeIf { it != SpendingCategory.UNCATEGORIZED }
        ?.let { CategoryMigrationMapping.ENUM_TO_CATEGORY_NAME[it] }
        ?.let { idByName(it) }
}

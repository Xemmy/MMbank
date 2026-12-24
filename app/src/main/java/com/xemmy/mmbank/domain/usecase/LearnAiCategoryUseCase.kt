package com.xemmy.mmbank.domain.usecase

import com.xemmy.mmbank.domain.ai.AiParseResult
import com.xemmy.mmbank.domain.repository.CategoryRepository
import kotlinx.coroutines.flow.first

/**
 * Files the AI's category guess for a merchant: an existing category becomes a
 * learned rule, a brand-new one a pending suggestion the user approves.
 *
 * Only for a merchant no confirmed rule answers for yet. Saving a rule replaces
 * the one the merchant had and re-files its past rows, and an AI guess must
 * never do that to what the user taught.
 */
class LearnAiCategoryUseCase(private val categories: CategoryRepository) {

    suspend operator fun invoke(merchant: String, result: AiParseResult) {
        if (categories.findCategoryForMerchant(merchant) != null) return
        val existingName = result.categoryName
        val newName = result.suggestedCategoryName
        if (existingName != null) {
            val category = categories.observeAll().first()
                .firstOrNull { it.name.equals(existingName, ignoreCase = true) }
            if (category != null) categories.learnMapping(merchant, category.id)
        } else if (newName != null) {
            categories.suggestPending(merchant, newName, result.suggestedCategoryIcon, result.suggestedCategoryColorHex)
        }
    }
}

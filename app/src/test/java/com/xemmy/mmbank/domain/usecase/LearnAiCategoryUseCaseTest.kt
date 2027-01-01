package com.xemmy.mmbank.domain.usecase

import com.xemmy.mmbank.domain.ai.AiParseResult
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.CategoryFlow
import com.xemmy.mmbank.domain.model.MerchantCategoryMapping
import com.xemmy.mmbank.domain.parser.CategoryMatcher
import com.xemmy.mmbank.domain.repository.CategoryRepository
import java.math.BigDecimal
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnAiCategoryUseCaseTest {

    private class FakeCategories(private val rules: List<MerchantCategoryMapping> = emptyList()) : CategoryRepository {
        val learned = mutableListOf<Pair<String, Long>>()
        val suggested = mutableListOf<Pair<String, String>>()

        override fun observeAll(): Flow<List<Category>> = flowOf(
            listOf(
                Category(id = 1, name = "Groceries", icon = "cart", colorHex = "#00AA00"),
                Category(id = 2, name = "Shopping", icon = "bag", colorHex = "#AA0000"),
            ),
        )
        override fun observeMappings(): Flow<List<MerchantCategoryMapping>> = flowOf(rules)
        override suspend fun getById(id: Long): Category? = null
        override suspend fun save(category: Category): Long = category.id
        override suspend fun delete(id: Long) = Unit
        override suspend fun setOrder(orderedIds: List<Long>) = Unit
        override suspend fun setFlow(id: Long, flow: CategoryFlow) = Unit
        override suspend fun merge(fromId: Long, intoId: Long): Boolean = false
        override suspend fun deleteReassigning(id: Long, reassignTo: Long?) = Unit
        override suspend fun repointMappings(oldCategoryId: Long, newCategoryId: Long?): Int = 0
        override suspend fun findCategoryForMerchant(merchant: String): Long? = CategoryMatcher.match(merchant, rules)
        override suspend fun findPendingSuggestion(merchant: String): MerchantCategoryMapping? = null
        override suspend fun findCategoryIdByName(name: String): Long? = null
        override suspend fun learnMapping(merchant: String, categoryId: Long, isExactMatch: Boolean): Int {
            learned += merchant to categoryId
            return 0
        }
        override suspend fun suggestPending(merchant: String, name: String, icon: String?, colorHex: String?): Int {
            suggested += merchant to name
            return 0
        }
    }

    private fun result(category: String? = null, newCategory: String? = null) = AiParseResult(
        transactionIntent = true, amount = BigDecimal("20"), currency = "AED", merchant = "Amazon",
        categoryName = category, suggestedCategoryName = newCategory,
    )

    private val taught = listOf(MerchantCategoryMapping(id = 1, merchantPattern = "Amazon", categoryId = 1))

    @Test
    fun `a guess never replaces the rule the user taught`() = runBlocking {
        val categories = FakeCategories(taught)
        LearnAiCategoryUseCase(categories)("AMAZON", result(category = "Shopping"))
        LearnAiCategoryUseCase(categories)("AMAZON", result(newCategory = "Gadgets"))
        assertTrue(categories.learned.isEmpty())
        assertTrue(categories.suggested.isEmpty())
    }

    @Test
    fun `an existing category is learned for a merchant with no rule`() = runBlocking {
        val categories = FakeCategories()
        LearnAiCategoryUseCase(categories)("Amazon", result(category = "shopping"))
        assertEquals(listOf("Amazon" to 2L), categories.learned)
        assertTrue(categories.suggested.isEmpty())
    }

    @Test
    fun `a new category is only suggested for a merchant with no rule`() = runBlocking {
        val categories = FakeCategories()
        LearnAiCategoryUseCase(categories)("Amazon", result(newCategory = "Gadgets"))
        assertEquals(listOf("Amazon" to "Gadgets"), categories.suggested)
        assertTrue(categories.learned.isEmpty())
    }

    @Test
    fun `an unknown category or no guess at all does nothing`() = runBlocking {
        val categories = FakeCategories()
        LearnAiCategoryUseCase(categories)("Amazon", result(category = "Travel"))
        LearnAiCategoryUseCase(categories)("Amazon", result())
        assertTrue(categories.learned.isEmpty())
        assertTrue(categories.suggested.isEmpty())
    }
}

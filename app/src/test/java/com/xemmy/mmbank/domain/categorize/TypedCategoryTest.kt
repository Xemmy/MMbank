package com.xemmy.mmbank.domain.categorize

import com.xemmy.mmbank.domain.model.AssignmentSource
import com.xemmy.mmbank.domain.model.SpendingCategory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What a payment the user types in is filed under, by the shop's name alone. */
class TypedCategoryTest {
    private val categories = mutableMapOf(
        1L to "Groceries", 2L to "Dining", 3L to "Coffee", 4L to "Health", 5L to "Loans", 6L to "Shopping",
    )
    private var taught = mapOf<String, Long>()
    private var typeRules = mapOf<MerchantType, Long>()

    private fun of(shop: String?): TypedCategory.Found? = runBlocking {
        TypedCategory(
            taught = { taught[it.lowercase()] },
            typeRules = { typeRules },
            idByName = { name -> categories.entries.firstOrNull { it.value == name }?.key },
            nameById = { categories[it] },
        ).of(shop)
    }

    @Test
    fun `what the user taught for the shop comes first`() {
        taught = mapOf("starbucks" to 6L)
        typeRules = mapOf(MerchantType.CAFE to 3L)
        val found = of("  Starbucks ")!!
        assertEquals(6L, found.categoryId)
        assertEquals("Shopping", found.name)
        assertEquals(AssignmentSource.LEARNED, found.source)
        assertEquals(SpendingCategory.SHOPPING, found.spendingCategory)
    }

    @Test
    fun `their rule for that kind of shop beats the shop list`() {
        typeRules = mapOf(MerchantType.CAFE to 3L)
        val found = of("Starbucks")!!
        assertEquals("Coffee", found.name)
        assertEquals(AssignmentSource.DIRECTORY, found.source)
        assertEquals("a category of the user's own has no older one", SpendingCategory.UNCATEGORIZED, found.spendingCategory)
    }

    @Test
    fun `the shop list, then a keyword`() {
        assertEquals("Dining", of("Starbucks")!!.name)
        assertEquals(AssignmentSource.DIRECTORY, of("Starbucks")!!.source)
        assertEquals("Groceries", of("Carrefour")!!.name)
        assertEquals("Groceries", of("كارفور")!!.name)
    }

    @Test
    fun `nothing is guessed for no name or one nobody knows`() {
        assertNull(of(null))
        assertNull(of("   "))
        assertNull(of("Zxqv Trading"))
    }

    @Test
    fun `a category that was deleted is passed over`() {
        taught = mapOf("starbucks" to 99L)
        typeRules = mapOf(MerchantType.CAFE to 98L)
        assertEquals("Dining", of("Starbucks")!!.name)
        categories.remove(2L)
        assertNull(of("Starbucks"))
    }
}

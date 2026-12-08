package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.model.CategoryFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpendKindResolverTest {

    private fun resolve(name: String, flow: CategoryFlow = CategoryFlow.EXPENSE) =
        SpendKindResolver.resolve(cat(1, name, flow = flow), emptyMap())

    @Test
    fun `the seeded categories resolve to their natural kind`() {
        listOf("Groceries", "Transport", "Utilities", "Health", "Fuel", "Loans", "Fees").forEach {
            assertEquals(it, SpendKind.NEED, resolve(it))
        }
        listOf("Dining", "Shopping", "Entertainment", "Travel", "Subscriptions").forEach {
            assertEquals(it, SpendKind.WANT, resolve(it))
        }
    }

    @Test
    fun `income, transfers and uncategorized have no kind`() {
        assertNull(resolve("Salary", CategoryFlow.INCOME))
        assertNull(resolve("Rent income", CategoryFlow.INCOME))
        assertNull(resolve("Transfers"))
        assertNull(resolve("Uncategorized"))
        assertNull(resolve("Gym"))
    }

    @Test
    fun `custom names are recognised`() {
        assertEquals(SpendKind.NEED, resolve("Rent"))
        assertEquals(SpendKind.NEED, resolve("School fees"))
        assertEquals(SpendKind.NEED, resolve("Pharmacy"))
        assertEquals(SpendKind.NEED, resolve("Car insurance"))
        assertEquals(SpendKind.WANT, resolve("Coffee"))
        assertEquals(SpendKind.WANT, resolve("Netflix subscription"))
        assertEquals(SpendKind.WANT, resolve("Food delivery"))
        assertNull(resolve("Car rental"))
    }

    @Test
    fun `an explicit kind wins over the name`() {
        val dining = cat(1, "Dining")
        assertEquals(SpendKind.NEED, SpendKindResolver.resolve(dining, mapOf(1L to dining), mapOf(1L to SpendKind.NEED)))
    }

    @Test
    fun `a child takes its parent's explicit kind before its own name`() {
        val food = cat(1, "Food")
        val groceries = cat(2, "Groceries", parent = 1)
        val byId = mapOf(1L to food, 2L to groceries)
        assertEquals(SpendKind.WANT, SpendKindResolver.resolve(groceries, byId, mapOf(1L to SpendKind.WANT)))
        // The child's own explicit kind still beats the parent's.
        assertEquals(
            SpendKind.NEED,
            SpendKindResolver.resolve(groceries, byId, mapOf(1L to SpendKind.WANT, 2L to SpendKind.NEED)),
        )
    }

    @Test
    fun `a child with a plain name falls back to its parent's name`() {
        val housing = cat(1, "Housing")
        val misc = cat(2, "Misc", parent = 1)
        assertEquals(SpendKind.NEED, SpendKindResolver.resolve(misc, mapOf(1L to housing, 2L to misc)))
        assertNull(SpendKindResolver.resolve(cat(3, "Misc"), emptyMap()))
        assertNull(SpendKindResolver.resolve(null, emptyMap()))
    }

    @Test
    fun `the uncategorized bucket is recognised by name`() {
        assertTrue(SpendKindResolver.isUncategorizedBucket(cat(1, "Uncategorized")))
        assertTrue(SpendKindResolver.isUncategorizedBucket(cat(1, "uncategorised")))
        assertEquals(false, SpendKindResolver.isUncategorizedBucket(cat(1, "Groceries")))
        assertEquals(false, SpendKindResolver.isUncategorizedBucket(null))
    }

    @Test
    fun `stored values parse leniently`() {
        assertEquals(SpendKind.NEED, SpendKind.fromStored("NEED"))
        assertNull(SpendKind.fromStored("nonsense"))
        assertNull(SpendKind.fromStored(null))
    }
}

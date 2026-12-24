package com.xemmy.mmbank.ui.screens.transactions

import com.xemmy.mmbank.domain.filter.ActivityFilters
import com.xemmy.mmbank.domain.model.Category
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryFilterLabelTest {

    private fun cat(id: Long, name: String, parent: Long? = null) =
        Category(id = id, name = name, icon = "", colorHex = "#000000", parentCategoryId = parent)

    private val categories = listOf(cat(1, "Food"), cat(5, "Coffee", parent = 1), cat(6, "Bakery", parent = 1), cat(2, "Dining"))

    @Test
    fun `one category shows its name`() {
        assertEquals("Dining", categoryFilterLabel(setOf(2), categories))
    }

    @Test
    fun `a category tree leads with the parent`() {
        assertEquals("Food + 2 more", categoryFilterLabel(setOf(5, 1, 6), categories))
    }

    @Test
    fun `categories that no longer exist still read sensibly`() {
        assertEquals("Selected categories", categoryFilterLabel(setOf(99), categories))
    }

    @Test
    fun `the no-category id reads as Uncategorized`() {
        val none = ActivityFilters.NO_CATEGORY_ID
        assertEquals("Uncategorized", categoryFilterLabel(setOf(none), categories))
        // Orphaned ids that rode along with it change nothing.
        assertEquals("Uncategorized", categoryFilterLabel(setOf(none, 77), categories))
    }

    @Test
    fun `no-category adds nothing when a category called Uncategorized is already chosen`() {
        val withUncategorized = categories + cat(9, "Uncategorized")
        assertEquals("Uncategorized", categoryFilterLabel(setOf(9, ActivityFilters.NO_CATEGORY_ID), withUncategorized))
    }

    @Test
    fun `no-category next to other categories counts as one more`() {
        assertEquals("Dining + 1 more", categoryFilterLabel(setOf(2, ActivityFilters.NO_CATEGORY_ID), categories))
    }
}

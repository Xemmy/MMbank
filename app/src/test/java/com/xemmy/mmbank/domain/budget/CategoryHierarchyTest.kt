package com.xemmy.mmbank.domain.budget

import com.xemmy.mmbank.domain.model.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryHierarchyTest {

    private fun category(id: Long, name: String, parentCategoryId: Long? = null, sortOrder: Int = 0) =
        Category(
            id = id, name = name, icon = "🏷️", colorHex = "#9E9E9E",
            parentCategoryId = parentCategoryId, sortOrder = sortOrder,
        )

    @Test
    fun `empty input yields empty tree`() {
        assertTrue(CategoryHierarchy.buildTree(emptyList()).isEmpty())
    }

    @Test
    fun `top-level categories are sorted by name`() {
        val categories = listOf(category(1, "Zebra"), category(2, "Apple"), category(3, "Mango"))
        val tree = CategoryHierarchy.buildTree(categories)
        assertEquals(listOf("Apple", "Mango", "Zebra"), tree.map { it.category.name })
    }

    @Test
    fun `top-level order follows sortOrder, not the alphabet`() {
        val categories = listOf(
            category(1, "Apple", sortOrder = 2),
            category(2, "Zebra", sortOrder = 0),
            category(3, "Mango", sortOrder = 1),
        )
        val tree = CategoryHierarchy.buildTree(categories)
        assertEquals(listOf("Zebra", "Mango", "Apple"), tree.map { it.category.name })
    }

    @Test
    fun `children order follows sortOrder, not the alphabet`() {
        val categories = listOf(
            category(1, "Food"),
            category(2, "Bakery", parentCategoryId = 1, sortOrder = 5),
            category(3, "Dining", parentCategoryId = 1, sortOrder = 4),
        )
        val tree = CategoryHierarchy.buildTree(categories)
        assertEquals(listOf("Dining", "Bakery"), tree.single().children.map { it.name })
    }

    @Test
    fun `equal sortOrder falls back to name, built-in before custom`() {
        val categories = listOf(
            category(1, "Beta", sortOrder = 3),
            category(2, "alpha", sortOrder = 3),
            category(3, "Aardvark", sortOrder = 3).copy(isCustom = true),
        )
        val tree = CategoryHierarchy.buildTree(categories)
        assertEquals(listOf("alpha", "Beta", "Aardvark"), tree.map { it.category.name })
    }

    @Test
    fun `a swapped pair in the stored order shows swapped, and the shown ids match the stored order`() {
        // What a drag does: setOrder renumbers the full list with two siblings traded.
        val before = listOf(category(1, "A", sortOrder = 0), category(2, "B", sortOrder = 1), category(3, "C", sortOrder = 2))
        val allIds = before.map { it.id }
        val shown = CategoryHierarchy.buildTree(before).map { it.category.id }
        val moved = com.xemmy.mmbank.domain.ReorderList.moveAmongSiblings(allIds, shown, 3, -1)
        val after = before.map { it.copy(sortOrder = moved.indexOf(it.id)) }
        assertEquals(listOf(1L, 3L, 2L), CategoryHierarchy.buildTree(after).map { it.category.id })
    }

    @Test
    fun `children are grouped under their parent and sorted by name`() {
        val categories = listOf(
            category(1, "Food"),
            category(2, "Dining", parentCategoryId = 1),
            category(3, "Bakery", parentCategoryId = 1),
        )
        val tree = CategoryHierarchy.buildTree(categories)
        assertEquals(1, tree.size)
        assertEquals("Food", tree.single().category.name)
        assertEquals(listOf("Bakery", "Dining"), tree.single().children.map { it.name })
    }

    @Test
    fun `a category whose parent id doesn't resolve is treated as top-level`() {
        val categories = listOf(category(1, "Orphan", parentCategoryId = 999))
        val tree = CategoryHierarchy.buildTree(categories)
        assertEquals(listOf("Orphan"), tree.map { it.category.name })
        assertTrue(tree.single().children.isEmpty())
    }

    @Test
    fun `a childless top-level category has an empty children list`() {
        val tree = CategoryHierarchy.buildTree(listOf(category(1, "Solo")))
        assertTrue(tree.single().children.isEmpty())
    }

    // --- descendantIds: what a delete has to warn about ---

    @Test
    fun `descendantIds returns direct children`() {
        val categories = listOf(
            category(1, "Food"),
            category(2, "Dining", parentCategoryId = 1),
            category(3, "Bakery", parentCategoryId = 1),
        )
        assertEquals(setOf(2L, 3L), CategoryHierarchy.descendantIds(categories, 1))
    }

    @Test
    fun `descendantIds reaches grandchildren, not just the level below`() {
        val categories = listOf(
            category(1, "Food"),
            category(2, "Dining", parentCategoryId = 1),
            category(3, "Sushi", parentCategoryId = 2),
        )
        assertEquals(setOf(2L, 3L), CategoryHierarchy.descendantIds(categories, 1))
    }

    @Test
    fun `descendantIds excludes the root and unrelated branches`() {
        val categories = listOf(
            category(1, "Food"),
            category(2, "Dining", parentCategoryId = 1),
            category(3, "Travel"),
            category(4, "Flights", parentCategoryId = 3),
        )
        assertEquals(setOf(2L), CategoryHierarchy.descendantIds(categories, 1))
    }

    @Test
    fun `descendantIds is empty for a leaf and for an unknown id`() {
        val categories = listOf(category(1, "Food"), category(2, "Dining", parentCategoryId = 1))
        assertTrue(CategoryHierarchy.descendantIds(categories, 2).isEmpty())
        assertTrue(CategoryHierarchy.descendantIds(categories, 999).isEmpty())
        assertTrue(CategoryHierarchy.descendantIds(emptyList(), 1).isEmpty())
    }

    @Test
    fun `descendantIds terminates on a parent cycle instead of hanging`() {
        // Corrupt data (a bad restore, a hand-edited DB) must not spin the UI thread.
        val categories = listOf(
            category(1, "A", parentCategoryId = 2),
            category(2, "B", parentCategoryId = 1),
        )
        assertEquals(setOf(2L), CategoryHierarchy.descendantIds(categories, 1))
    }

    @Test
    fun `descendantIds terminates on a self-parented category`() {
        val categories = listOf(category(1, "Loop", parentCategoryId = 1))
        assertTrue(CategoryHierarchy.descendantIds(categories, 1).isEmpty())
    }

    // --- reassignTargets: who a delete is allowed to hand transactions to ---

    @Test
    fun `reassignTargets excludes the root and its direct children`() {
        val categories = listOf(
            category(1, "Food"),
            category(2, "Dining", parentCategoryId = 1),
            category(3, "Bakery", parentCategoryId = 1),
            category(4, "Travel"),
        )
        assertEquals(setOf(4L), CategoryHierarchy.reassignTargets(categories, 1).map { it.id }.toSet())
    }

    @Test
    fun `reassignTargets excludes grandchildren too`() {
        val categories = listOf(
            category(1, "Food"),
            category(2, "Dining", parentCategoryId = 1),
            category(3, "Sushi", parentCategoryId = 2),
            category(4, "Travel"),
        )
        assertEquals(setOf(4L), CategoryHierarchy.reassignTargets(categories, 1).map { it.id }.toSet())
    }

    @Test
    fun `reassignTargets keeps unrelated categories, including children of another branch`() {
        val categories = listOf(
            category(1, "Food"),
            category(2, "Travel"),
            category(3, "Flights", parentCategoryId = 2),
        )
        assertEquals(setOf(2L, 3L), CategoryHierarchy.reassignTargets(categories, 1).map { it.id }.toSet())
    }

    @Test
    fun `reassignTargets for a leaf excludes only itself`() {
        val categories = listOf(category(1, "Food"), category(2, "Dining", parentCategoryId = 1))
        assertEquals(setOf(1L), CategoryHierarchy.reassignTargets(categories, 2).map { it.id }.toSet())
    }

    @Test
    fun `reassignTargets does not hang on a parent cycle`() {
        val categories = listOf(
            category(1, "A", parentCategoryId = 2),
            category(2, "B", parentCategoryId = 1),
            category(3, "C"),
        )
        assertEquals(setOf(3L), CategoryHierarchy.reassignTargets(categories, 1).map { it.id }.toSet())
    }

    @Test
    fun `selfAndAncestorIds walks up from the category to the top`() {
        val categories = listOf(
            category(1, "Food"),
            category(2, "Dining", parentCategoryId = 1),
            category(3, "Cafes", parentCategoryId = 2),
            category(4, "Travel"),
        )
        assertEquals(listOf(3L, 2L, 1L), CategoryHierarchy.selfAndAncestorIds(categories, 3).toList())
        assertEquals(listOf(4L), CategoryHierarchy.selfAndAncestorIds(categories, 4).toList())
    }

    @Test
    fun `selfAndAncestorIds stops at a parent cycle`() {
        val categories = listOf(category(1, "A", parentCategoryId = 2), category(2, "B", parentCategoryId = 1))
        assertEquals(listOf(1L, 2L), CategoryHierarchy.selfAndAncestorIds(categories, 1).toList())
    }

    @Test
    fun `valid parents are top-level categories other than the edited one`() {
        val food = category(1, "Food")
        val groceries = category(2, "Groceries", parentCategoryId = 1)
        val travel = category(3, "Travel")
        val all = listOf(food, groceries, travel)
        // A child can't be a parent: that would be a third level.
        assertEquals(listOf(1L, 3L), CategoryHierarchy.validParents(all, editedId = null).map { it.id })
        assertEquals(listOf(1L), CategoryHierarchy.validParents(all, editedId = 3).map { it.id })
        assertEquals(listOf(1L, 3L), CategoryHierarchy.validParents(all, editedId = 2).map { it.id })
    }

    @Test
    fun `a category with children gets no parent, so no third level and no loop`() {
        val food = category(1, "Food")
        val groceries = category(2, "Groceries", parentCategoryId = 1)
        val travel = category(3, "Travel")
        assertTrue(CategoryHierarchy.validParents(listOf(food, groceries, travel), editedId = 1).isEmpty())
    }

    @Test
    fun `a parent whose own parent is gone counts as top-level, a self-parented row does not`() {
        val orphan = category(4, "Orphan", parentCategoryId = 99)
        val selfParented = category(5, "Loop", parentCategoryId = 5)
        assertEquals(listOf(4L), CategoryHierarchy.validParents(listOf(orphan, selfParented), editedId = null).map { it.id })
    }
}

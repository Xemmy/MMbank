package com.xemmy.mmbank.domain.budget

import com.xemmy.mmbank.domain.model.Category

/** One top-level category plus its children, both in saved (dragged) order, name breaking ties. */
data class CategoryTreeNode(
    val category: Category,
    val children: List<Category>,
)

/**
 * Groups a flat category list into a two-level tree for hierarchy-first
 * rendering (see [com.xemmy.mmbank.ui.screens.budgets.CategoriesTabContent]).
 * Pure and top-level for JVM testing.
 */
object CategoryHierarchy {

    /**
     * A category whose `parentCategoryId` doesn't resolve to another category
     * in this same list (its parent was deleted, or it's simply unset) is
     * treated as top-level rather than silently dropped.
     */
    fun buildTree(categories: List<Category>): List<CategoryTreeNode> {
        val idSet = categories.mapTo(mutableSetOf()) { it.id }
        val childrenByParent = categories
            .filter { it.parentCategoryId != null && it.parentCategoryId in idSet }
            .groupBy { it.parentCategoryId }
        val topLevel = categories.filter { it.parentCategoryId == null || it.parentCategoryId !in idSet }

        return topLevel
            .sortedWith(savedOrder)
            .map { top ->
                CategoryTreeNode(
                    category = top,
                    children = childrenByParent[top.id].orEmpty().sortedWith(savedOrder),
                )
            }
    }

    /**
     * The order the user dragged them into, with the same tie-breaks as
     * `CategoryDao.observeAll` (`sortOrder, isCustom, name`) so what the list
     * shows and what [com.xemmy.mmbank.domain.ReorderList.moveAmongSiblings]
     * moves within the full stored order are the same sequence.
     */
    private val savedOrder: Comparator<Category> =
        compareBy<Category>({ it.sortOrder }, { it.isCustom }, { it.name.lowercase() })

    /**
     * [id] followed by its parent, that parent's parent, and so on: every category
     * whose budget a row filed under [id] counts toward. Stops at a parent cycle.
     */
    fun selfAndAncestorIds(categories: List<Category>, id: Long): Set<Long> {
        val parentOf = categories.associate { it.id to it.parentCategoryId }
        val path = linkedSetOf<Long>()
        var next: Long? = id
        while (next != null && path.add(next)) next = parentOf[next]
        return path
    }

    /**
     * Every category beneath [rootId], at any depth, excluding [rootId] itself.
     * Empty for a leaf or an id that isn't in [categories].
     *
     * Used by the delete flow to ask "does anything under here hold
     * transactions?" -- a parent with no direct transactions can still have
     * children full of them, and deleting it without saying so is the silent
     * loss the reassign prompt exists to prevent.
     *
     * Walks defensively rather than trusting the data: a `parentCategoryId`
     * cycle (corrupt rows, a bad restore) would otherwise hang the UI thread,
     * so a visited set bounds the traversal the same way
     * [CategoryBudgetCalculator.rollUpSpend]'s `path` guard does.
     */
    fun descendantIds(categories: List<Category>, rootId: Long): Set<Long> {
        val childrenByParent = categories
            .filter { it.parentCategoryId != null }
            .groupBy { it.parentCategoryId }

        val found = mutableSetOf<Long>()
        val queue = ArrayDeque(childrenByParent[rootId].orEmpty().map { it.id })
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            // Also covers a self-parented row, and re-entry back onto the root.
            if (id == rootId || !found.add(id)) continue
            childrenByParent[id].orEmpty().forEach { queue.addLast(it.id) }
        }
        return found
    }

    /**
     * Valid reassign targets for [rootId]'s transactions: every other category
     * except [rootId] itself and anything beneath it. A descendant is excluded
     * because it's about to lose its own parent relationship in the same delete
     * -- reassigning onto it would be moving transactions onto a category whose
     * own identity is changing underneath them.
     */
    fun reassignTargets(categories: List<Category>, rootId: Long): List<Category> {
        val excluded = descendantIds(categories, rootId) + rootId
        return categories.filter { it.id !in excluded }
    }

    /**
     * Categories [editedId] may be filed under. The app shows two levels only, so a parent must
     * itself be top-level (as [buildTree] sees it), and a category that already has children
     * can't get a parent at all: either would make a third level, or a loop, and those rows
     * vanish from the Categories screen. Null [editedId] = a new category.
     */
    fun validParents(categories: List<Category>, editedId: Long?): List<Category> {
        if (editedId != null && categories.any { it.id != editedId && it.parentCategoryId == editedId }) {
            return emptyList()
        }
        val idSet = categories.mapTo(mutableSetOf()) { it.id }
        return categories.filter { c ->
            c.id != editedId && (c.parentCategoryId == null || c.parentCategoryId !in idSet)
        }
    }
}

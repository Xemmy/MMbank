package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.CategoryFlow

/** Whether spending in a category is something you must pay (need) or choose to (want). */
enum class SpendKind {
    NEED,
    WANT,
    ;

    companion object {
        /** Lenient: an unknown or missing stored value means "not set". */
        fun fromStored(value: String?): SpendKind? = entries.firstOrNull { it.name == value }
    }
}

/**
 * Works out a category's [SpendKind]. The order, most specific first:
 * 1. the category's own explicit kind (what the user chose);
 * 2. its parent's explicit kind;
 * 3. a default from the category's own name (Groceries is a need, Dining a want);
 * 4. a default from the parent's name.
 *
 * Income categories, transfers and "Uncategorized" have no kind (null): that money is
 * left out of the needs/wants split rather than guessed. Pure and JVM-testable.
 */
object SpendKindResolver {

    private val UNCLASSIFIED = Regex("""uncategori[sz]ed|transfer|\bother\b|\bunknown\b|adjustment""")

    private val NEED = Regex(
        """grocer|transport|utilit|health|fuel|petrol|loan|\bfees?\b|\brent\b|housing|school|educat|tuition|""" +
            """insur|medical|pharmac|childcare|nursery|mortgage|electric|water bill""",
    )

    private val WANT = Regex(
        """dining|restaurant|shopping|entertain|travel|subscription|deliver|coffee|\bgames?\b|gaming|hobby|""" +
            """cinema|streaming|gift""",
    )

    /** [explicit] holds kinds the user set, by category id. */
    fun resolve(
        category: Category?,
        byId: Map<Long, Category>,
        explicit: Map<Long, SpendKind> = emptyMap(),
    ): SpendKind? {
        if (category == null || category.flow == CategoryFlow.INCOME) return null
        val parent = category.parentCategoryId?.let { byId[it] }
        explicit[category.id]?.let { return it }
        parent?.let { p -> explicit[p.id]?.let { return it } }
        return fromName(category.name) ?: parent?.let { fromName(it.name) }
    }

    /** The default for a category [name] alone; null when it is not clearly either. */
    fun fromName(name: String): SpendKind? {
        val n = name.trim().lowercase()
        if (n.isEmpty() || UNCLASSIFIED.containsMatchIn(n)) return null
        return when {
            NEED.containsMatchIn(n) -> SpendKind.NEED
            WANT.containsMatchIn(n) -> SpendKind.WANT
            else -> null
        }
    }

    /** True when the category is the seeded "Uncategorized" bucket (by name), as opposed to a null id. */
    fun isUncategorizedBucket(category: Category?): Boolean =
        category != null && category.name.trim().lowercase().let { it.startsWith("uncategori") }
}

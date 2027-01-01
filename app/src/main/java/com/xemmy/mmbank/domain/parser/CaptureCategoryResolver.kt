package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.model.AssignmentSource

/**
 * Decides a freshly captured transaction's `categoryId`
 * (see [com.xemmy.mmbank.data.repository.TransactionRepositoryImpl.recordParsed]).
 * Order of trust:
 *
 *  1. A confirmed [com.xemmy.mmbank.domain.model.MerchantCategoryMapping] hit always wins
 *     outright (source LEARNED).
 *  2. A pending AI suggestion blocks any auto-assignment -- it must still surface for human
 *     review in the Uncategorized queue rather than being silently applied.
 *  3a. The user's own shop-type rule ([typeRuleCategoryId], "always file cafés under Coffee"),
 *     source DIRECTORY: it replaces the shop list's own category for that type.
 *  3. The bundled shop list ([directoryCategoryId], source DIRECTORY): a known brand or an
 *     unambiguous word like "pharmacy", already bridged onto the user's own category.
 *  4. [bridgedCategoryId] -- [MerchantCategorizer]'s keyword guess bridged onto a same-named
 *     dynamic category via [com.xemmy.mmbank.domain.model.CategoryMigrationMapping] (KEYWORD).
 *
 * Pure and top-level so it's JVM-testable.
 */
object CaptureCategoryResolver {

    class Resolution(val categoryId: Long?, val source: AssignmentSource)

    fun decide(
        confirmedCategoryId: Long?,
        hasPendingSuggestion: Boolean,
        bridgedCategoryId: Long?,
        directoryCategoryId: Long? = null,
        typeRuleCategoryId: Long? = null,
    ): Resolution = when {
        confirmedCategoryId != null -> Resolution(confirmedCategoryId, AssignmentSource.LEARNED)
        hasPendingSuggestion -> Resolution(null, AssignmentSource.DEFAULT)
        typeRuleCategoryId != null -> Resolution(typeRuleCategoryId, AssignmentSource.DIRECTORY)
        directoryCategoryId != null -> Resolution(directoryCategoryId, AssignmentSource.DIRECTORY)
        bridgedCategoryId != null -> Resolution(bridgedCategoryId, AssignmentSource.KEYWORD)
        else -> Resolution(null, AssignmentSource.DEFAULT)
    }

    fun resolve(
        confirmedCategoryId: Long?,
        hasPendingSuggestion: Boolean,
        bridgedCategoryId: Long?,
        directoryCategoryId: Long? = null,
        typeRuleCategoryId: Long? = null,
    ): Long? = decide(confirmedCategoryId, hasPendingSuggestion, bridgedCategoryId, directoryCategoryId, typeRuleCategoryId).categoryId
}

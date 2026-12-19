package com.xemmy.mmbank.domain.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CaptureCategoryResolverTest {

    @Test
    fun `a confirmed mapping wins outright, even over a bridge match`() {
        val result = CaptureCategoryResolver.resolve(
            confirmedCategoryId = 1L,
            hasPendingSuggestion = false,
            bridgedCategoryId = 2L,
        )
        assertEquals(1L, result)
    }

    @Test
    fun `a pending suggestion blocks the bridge, leaving categoryId unset for review`() {
        val result = CaptureCategoryResolver.resolve(
            confirmedCategoryId = null,
            hasPendingSuggestion = true,
            bridgedCategoryId = 2L,
        )
        assertNull(result)
    }

    @Test
    fun `the bridge applies when neither a confirmed match nor a pending suggestion exists`() {
        val result = CaptureCategoryResolver.resolve(
            confirmedCategoryId = null,
            hasPendingSuggestion = false,
            bridgedCategoryId = 2L,
        )
        assertEquals(2L, result)
    }

    @Test
    fun `nothing resolves when there is no signal at all`() {
        val result = CaptureCategoryResolver.resolve(
            confirmedCategoryId = null,
            hasPendingSuggestion = false,
            bridgedCategoryId = null,
        )
        assertNull(result)
    }

    @Test
    fun `a pending suggestion with no bridge match still resolves to null`() {
        val result = CaptureCategoryResolver.resolve(
            confirmedCategoryId = null,
            hasPendingSuggestion = true,
            bridgedCategoryId = null,
        )
        assertNull(result)
    }

    @Test
    fun `a shop list hit beats the keyword guess and is marked DIRECTORY`() {
        val r = CaptureCategoryResolver.decide(
            confirmedCategoryId = null, hasPendingSuggestion = false,
            bridgedCategoryId = 2L, directoryCategoryId = 3L,
        )
        assertEquals(3L, r.categoryId)
        assertEquals(com.xemmy.mmbank.domain.model.AssignmentSource.DIRECTORY, r.source)
    }

    @Test
    fun `a learned rule beats the shop list, and a pending AI suggestion blocks it`() {
        val learned = CaptureCategoryResolver.decide(1L, false, 2L, directoryCategoryId = 3L)
        assertEquals(1L, learned.categoryId)
        assertEquals(com.xemmy.mmbank.domain.model.AssignmentSource.LEARNED, learned.source)
        val pending = CaptureCategoryResolver.decide(null, true, 2L, directoryCategoryId = 3L)
        assertNull(pending.categoryId)
        assertEquals(com.xemmy.mmbank.domain.model.AssignmentSource.DEFAULT, pending.source)
    }

    @Test
    fun `without a shop list hit the keyword guess still applies, and nothing leaves it unset`() {
        val kw = CaptureCategoryResolver.decide(null, false, 2L, directoryCategoryId = null)
        assertEquals(2L, kw.categoryId)
        assertEquals(com.xemmy.mmbank.domain.model.AssignmentSource.KEYWORD, kw.source)
        val none = CaptureCategoryResolver.decide(null, false, null)
        assertNull(none.categoryId)
        assertEquals(com.xemmy.mmbank.domain.model.AssignmentSource.DEFAULT, none.source)
    }

    @Test
    fun `the user's shop-type rule beats the shop list but never a learned rule or a pending suggestion`() {
        val rule = CaptureCategoryResolver.decide(
            null, false, bridgedCategoryId = 2L, directoryCategoryId = 3L, typeRuleCategoryId = 9L,
        )
        assertEquals(9L, rule.categoryId)
        assertEquals(com.xemmy.mmbank.domain.model.AssignmentSource.DIRECTORY, rule.source)

        val learned = CaptureCategoryResolver.decide(1L, false, 2L, directoryCategoryId = 3L, typeRuleCategoryId = 9L)
        assertEquals(1L, learned.categoryId)
        assertEquals(com.xemmy.mmbank.domain.model.AssignmentSource.LEARNED, learned.source)

        val pending = CaptureCategoryResolver.decide(null, true, 2L, directoryCategoryId = 3L, typeRuleCategoryId = 9L)
        assertNull(pending.categoryId)

        // Without a rule nothing changes.
        assertEquals(3L, CaptureCategoryResolver.decide(null, false, 2L, directoryCategoryId = 3L).categoryId)
    }
}

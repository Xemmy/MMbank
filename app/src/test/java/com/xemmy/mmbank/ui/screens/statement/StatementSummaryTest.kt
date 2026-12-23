package com.xemmy.mmbank.ui.screens.statement

import org.junit.Assert.assertEquals
import org.junit.Test

class StatementSummaryTest {

    @Test
    fun `a clean comparison says so`() {
        assertEquals("Everything matches. Statement lines in MMbank: 12", statementSummary(matched = 12, missing = 0, extra = 0))
    }

    @Test
    fun `differences are counted on both sides`() {
        assertEquals("Matched: 10 · Only on the statement: 2 · Only in MMbank: 0", statementSummary(matched = 10, missing = 2, extra = 0))
        assertEquals("Matched: 10 · Only on the statement: 0 · Only in MMbank: 1", statementSummary(matched = 10, missing = 0, extra = 1))
    }
}

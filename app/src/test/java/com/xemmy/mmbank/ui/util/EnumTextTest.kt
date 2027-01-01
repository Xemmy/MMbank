package com.xemmy.mmbank.ui.util

import com.xemmy.mmbank.domain.model.AssignmentSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EnumTextTest {

    @Test
    fun `an automatic choice says where it came from`() {
        assertEquals("Learned from your earlier choices", assignmentReason(AssignmentSource.LEARNED))
        assertEquals("Guessed from the merchant name", assignmentReason(AssignmentSource.KEYWORD))
        assertEquals("From the shop list", assignmentReason(AssignmentSource.DIRECTORY))
        assertEquals("Suggested by AI", assignmentReason(AssignmentSource.AI))
        assertEquals("Follows its Pay Later plan", assignmentReason(AssignmentSource.PLAN))
    }

    @Test
    fun `the user's own choice needs no explanation`() {
        assertNull(assignmentReason(AssignmentSource.USER))
        assertNull(assignmentReason(AssignmentSource.DEFAULT))
    }
}

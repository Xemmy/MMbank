package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.model.Subscription
import com.xemmy.mmbank.domain.model.SubscriptionCadence
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionTwinSplitTest {
    private fun row(lines: Int) = Subscription(
        id = 7, merchant = "Gym", averageAmount = BigDecimal("50"), currencyCode = "AED",
        cadence = SubscriptionCadence.MONTHLY, nextDueDateMillis = 1_000L, lastSeenMillis = 0L,
        occurrenceCount = 6, lines = lines,
    )

    @Test fun singleRowCannotSplit() = assertNull(SubscriptionTwinSplit.plan(row(1)))

    @Test fun twinsBecomeTwoSingleRows() {
        val plan = SubscriptionTwinSplit.plan(row(2))!!
        assertEquals(7L, plan.keep.id)
        assertEquals(0L, plan.added.id)
        assertEquals(1, plan.keep.lines)
        assertEquals(1, plan.added.lines)
        assertTrue(plan.keep.isManual && plan.added.isManual)
        assertEquals(plan.keep.averageAmount, plan.added.averageAmount)
        assertEquals(plan.keep.nextDueDateMillis, plan.added.nextDueDateMillis)
    }

    @Test fun threeLinesSplitTwoAndOne() {
        val plan = SubscriptionTwinSplit.plan(row(3))!!
        assertEquals(2, plan.keep.lines)
        assertEquals(1, plan.added.lines)
    }
}

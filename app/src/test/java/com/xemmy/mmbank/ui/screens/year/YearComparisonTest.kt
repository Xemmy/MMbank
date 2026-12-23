package com.xemmy.mmbank.ui.screens.year

import com.xemmy.mmbank.ui.util.Say
import org.junit.Assert.assertEquals
import org.junit.Test

class YearComparisonTest {
    @Test
    fun `says more, less, or about the same as the year before`() {
        assertEquals("12% more than 2025", yearComparison(12.4, 2025, Say.English))
        assertEquals("8% less than 2025", yearComparison(-7.6, 2025, Say.English))
        assertEquals("About the same as 2025", yearComparison(-0.4, 2025, Say.English))
        assertEquals("About the same as 2025", yearComparison(0.0, 2025, Say.English))
    }
}

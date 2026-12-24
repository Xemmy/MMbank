package com.xemmy.mmbank.ui.screens.settings

import com.xemmy.mmbank.domain.model.BackgroundStyle
import com.xemmy.mmbank.domain.model.ColorPalette
import com.xemmy.mmbank.domain.model.MotionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The texts themselves are checked in both languages by StringResourcesTest.everyNamedChoiceHasItsTextInBothLanguages. */
class AppearanceTextTest {

    private fun distinct(names: List<String>) {
        assertTrue(names.none { it.isBlank() })
        assertEquals("two choices look the same: $names", names.size, names.toSet().size)
    }

    @Test
    fun `every choice has its own name and its own description`() {
        distinct(ColorPalette.entries.map { it.label() })
        distinct(ColorPalette.entries.map { it.about() })
        distinct(MotionLevel.entries.map { it.label() })
        distinct(MotionLevel.entries.map { it.about() })
        distinct(BackgroundStyle.entries.map { it.label() })
        distinct(BackgroundStyle.entries.map { it.about() })
    }
}

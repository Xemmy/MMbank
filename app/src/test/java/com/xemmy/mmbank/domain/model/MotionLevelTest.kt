package com.xemmy.mmbank.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionLevelTest {
    @Test
    fun `stored names round-trip`() {
        MotionLevel.entries.forEach { assertEquals(it, MotionLevel.fromStored(it.name)) }
    }

    @Test
    fun `missing or unknown stored value falls back to Full`() {
        assertEquals(MotionLevel.FULL, MotionLevel.fromStored(null))
        assertEquals(MotionLevel.FULL, MotionLevel.fromStored(""))
        assertEquals(MotionLevel.FULL, MotionLevel.fromStored("WILD"))
    }

    @Test
    fun `the phone's remove animations forces Off whatever the setting`() {
        MotionLevel.entries.forEach { assertEquals(MotionLevel.OFF, MotionLevel.effective(it, systemReduceMotion = true)) }
    }

    @Test
    fun `without the phone setting the user's choice stands`() {
        MotionLevel.entries.forEach { assertEquals(it, MotionLevel.effective(it, systemReduceMotion = false)) }
    }

    @Test
    fun `names and descriptions are distinct and non-blank`() {
        val names = MotionLevel.entries.map { it.displayName }
        assertTrue(names.all { it.isNotBlank() } && names.distinct().size == names.size)
        assertTrue(MotionLevel.entries.all { it.description.isNotBlank() })
    }
}

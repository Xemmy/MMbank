package com.xemmy.mmbank.domain.intelligence.copilot

import com.xemmy.mmbank.ui.util.Say
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CopilotRangeTextTest {

    /** Marks everything that was worded through a key, and names months in Arabic. */
    private val marked = object : Say {
        override fun invoke(key: String, english: String, vararg args: Any?): String =
            if (key == "date_language") "ar" else "<" + String.format(english, *args) + ">"
    }

    private val today = LocalDate.of(2026, 12, 23)

    private val questions = listOf(
        "today", "yesterday", "this week", "last week", "this month", "last month", "this year", "last year",
        "past week", "past month", "past year", "last 30 days", "last 3 weeks", "last 6 months", "in 2024",
        "in October", "October 2025", "since March", "from March to May", "all time",
    )

    @Test fun `every period the parser names reads the same in English and is worded in the app language`() {
        for (q in questions) {
            val range = CopilotQueryParser.parseRange(q, today)!!
            assertEquals(range.label, CopilotRangeText.of(range.label))
            assertEquals("not worded: ${range.label}", '<', CopilotRangeText.of(range.label, marked).first())
        }
    }

    @Test fun `every comparison period is worded too`() {
        for (q in questions) {
            val range = CopilotQueryParser.parseRange(q, today)!!
            val before = CopilotAnswerEngine.previousWindow(range.window, today, range.label).second
            assertEquals(before, CopilotRangeText.of(before))
            assertEquals("not worded: $before", '<', CopilotRangeText.of(before, marked).first())
        }
    }

    @Test fun `month names follow the app language`() {
        val arabic = CopilotRangeText.of("in October 2025", marked)
        assertNotEquals("<in October 2025>", arabic)
        assertEquals(true, arabic.contains("2025"))
    }

    @Test fun `an unknown name is left as it is`() {
        assertEquals("in a while", CopilotRangeText.of("in a while", marked))
    }
}

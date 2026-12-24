package com.xemmy.mmbank.ui.util

import org.junit.Assert.assertEquals
import org.junit.Test

class CountTextTest {
    private val english = Say.English

    @Test fun oneIsSingularAndEverythingElsePlural() {
        assertEquals("1 day", english.days(1))
        assertEquals("2 days", english.days(2))
        assertEquals("0 days", english.days(0L))
        assertEquals("1 week", english.weeks(1))
        assertEquals("13 weeks", english.weeks(13))
        assertEquals("1 month", english.months(1L))
        assertEquals("6 months", english.months(6))
        assertEquals("1 year", english.years(1))
        assertEquals("3 years", english.years(3))
    }

    /** The words are chosen by the count, and a sentence with values of its own gets those. */
    @Test fun aCountedSentenceTakesItsOwnValuesOrElseTheCount() {
        assertEquals("1 goal", english.counted("k", 1, "%1\$d goal", "%1\$d goals"))
        assertEquals("4 goals", english.counted("k", 4, "%1\$d goal", "%1\$d goals"))
        assertEquals("B: 60% of 2 goals", english.counted("k", 2, "%1\$s: %2\$d%% of one goal", "%1\$s: %2\$d%% of %3\$d goals", "B", 60, 2))
    }

    /** The number and its noun go through one key, so Arabic can choose the noun by the number. */
    @Test fun theAppLanguageGetsTheCountItself() {
        val seen = mutableListOf<Pair<String, Int>>()
        val say = object : Say {
            override fun invoke(key: String, english: String, vararg args: Any?) = key
            override fun counted(key: String, count: Int, one: String, other: String, vararg args: Any?): String {
                seen += key to count
                return "x"
            }
        }
        say.days(7L); say.weeks(13); say.months(12); say.years(2); say.payments(4); say.shops(1)
        assertEquals(
            listOf("count_days" to 7, "count_weeks" to 13, "count_months" to 12, "count_years" to 2, "count_payments" to 4, "count_shops" to 1),
            seen,
        )
    }
}

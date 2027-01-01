package com.xemmy.mmbank.ui.util

import com.xemmy.mmbank.util.BidiText
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** One way to write a date on every screen, in the language of the screen's text. */
class DateTextTest {
    private val today = LocalDate.of(2026, 12, 23)
    private val english = DateText.English
    private val arabic = DateText.of("ar")

    private fun millis(date: LocalDate, hour: Int, minute: Int): Long =
        date.atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun `english dates are day first with the month by name`() {
        assertEquals("23 Dec 2026", english.date(today))
        assertEquals("23 Dec 2026, 10:05", english.dateTime(millis(today, 10, 5)))
        assertEquals("Wed, 23 Dec 2026", english.weekdayDate(today))
        assertEquals("09:07", english.time(LocalTime.of(9, 7)))
        assertEquals("December 2026", english.month(YearMonth.of(2026, 12)))
        assertEquals("Dec 2026", english.monthShort(YearMonth.of(2026, 12)))
        assertEquals("December", english.monthName(Month.DECEMBER))
        assertEquals("Dec", english.monthNameShort(Month.DECEMBER))
    }

    @Test
    fun `the short form leaves this year out and keeps any other`() {
        assertEquals("4 Jan", english.short(LocalDate.of(2026, 1, 4), today))
        assertEquals("4 Jan 2027", english.short(LocalDate.of(2027, 1, 4), today))
        assertEquals("4 Jan, 08:30", english.shortDateTime(millis(LocalDate.of(2026, 1, 4), 8, 30), today))
    }

    @Test
    fun `a range says the year once at the end, or on both sides of a new year`() {
        val dec = LocalDate.of(2026, 12, 1)
        assertEquals("1 Dec – 23 Dec", english.range(dec, today, today))
        assertEquals("1 Mar – 5 Mar 2025", english.range(LocalDate.of(2025, 3, 1), LocalDate.of(2025, 3, 5), today))
        assertEquals("1 Dec 2026 – 4 Jan 2027", english.range(dec, LocalDate.of(2027, 1, 4), today))
        assertEquals("23 Dec", english.range(today, today, today))
    }

    @Test
    fun `arabic dates name the month in arabic and keep the digits 0 to 9`() {
        val full = arabic.dateTime(millis(today, 10, 5))
        assertTrue(full, full.startsWith("23 ") && full.endsWith("2026، 10:05"))
        assertTrue(full, BidiText.hasRtl(full))
        assertFalse(full, full.any { it.isDigit() && it !in '0'..'9' })
        assertTrue(BidiText.hasRtl(arabic.month(YearMonth.of(2026, 12))))
        assertTrue(BidiText.hasRtl(arabic.weekdayDate(today)))
    }

    @Test
    fun `one instance per language, and a plain helper reads english`() {
        assertSame(DateText.of("ar"), DateText.of("ar"))
        assertEquals("23 Dec 2026", Say.English.dates().date(today))
    }
}

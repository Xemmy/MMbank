package com.xemmy.mmbank.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.xemmy.mmbank.R
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * The one way a screen writes a date: day first, month by name, 24-hour time, digits 0-9, in the
 * language of the screen's text ("23 Dec 2026, 10:05" / "23 ديسمبر 2026، 10:05").
 *
 * Composables take it from [rememberDateText]; a plain helper that words its text with a [Say]
 * takes it from [Say.dates], so unit tests keep reading English. Never keep a formatter in a
 * top-level `val`: it stays in one language whatever the app is set to.
 */
class DateText private constructor(private val locale: Locale) {
    private val arabic = locale.language == "ar"
    private val comma = if (arabic) "،" else ","

    private fun pattern(pattern: String): DateTimeFormatter =
        DateTimeFormatter.ofPattern(pattern, locale).withDecimalStyle(DecimalStyle.STANDARD)

    private val dayMonth = pattern("d MMM")
    private val dayMonthYear = pattern("d MMM yyyy")
    private val weekdayDate = pattern("EEE$comma d MMM yyyy")
    private val monthYear = pattern("MMMM yyyy")
    private val monthYearShort = pattern("MMM yyyy")
    private val clock = pattern("HH:mm")

    /** "23 Dec 2026". */
    fun date(date: LocalDate): String = date.format(dayMonthYear)
    fun date(millis: Long): String = date(localDate(millis))

    /** "23 Dec", with the year only when it isn't [today]'s: "4 Jan 2027". */
    fun short(date: LocalDate, today: LocalDate = LocalDate.now()): String =
        date.format(if (date.year == today.year) dayMonth else dayMonthYear)
    fun short(millis: Long, today: LocalDate = LocalDate.now()): String = short(localDate(millis), today)

    /** "Wed, 23 Dec 2026", for choosing a day. */
    fun weekdayDate(date: LocalDate): String = date.format(weekdayDate)

    /** "10:05". */
    fun time(time: LocalTime): String = time.format(clock)
    fun time(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(clock)

    /** "23 Dec 2026, 10:05". */
    fun dateTime(millis: Long): String = "${date(millis)}$comma ${time(millis)}"

    /** "23 Dec, 10:05", with the year only when it isn't [today]'s. */
    fun shortDateTime(millis: Long, today: LocalDate = LocalDate.now()): String = "${short(millis, today)}$comma ${time(millis)}"

    /** "23 Dec – 4 Jan 2027": the year once, at the end, unless the years differ or it is [today]'s. */
    fun range(start: LocalDate, end: LocalDate, today: LocalDate = LocalDate.now()): String = when {
        start == end -> short(start, today)
        start.year == end.year -> "${start.format(dayMonth)} – ${short(end, today)}"
        else -> "${date(start)} – ${date(end)}"
    }

    /** "December 2026" and "Dec 2026". */
    fun month(month: YearMonth): String = month.format(monthYear)
    fun monthShort(month: YearMonth): String = month.format(monthYearShort)

    /** "December" and "Dec". */
    fun monthName(month: Month): String = month.getDisplayName(TextStyle.FULL, locale)
    fun monthNameShort(month: Month): String = month.getDisplayName(TextStyle.SHORT, locale)

    /** "Wed". */
    fun weekdayShort(day: DayOfWeek): String = day.getDisplayName(TextStyle.SHORT, locale)

    /** "M", "ن": a calendar's column headings. */
    fun weekdayNarrow(day: DayOfWeek): String = day.getDisplayName(TextStyle.NARROW_STANDALONE, locale)

    private fun localDate(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()

    companion object {
        /** English, day first. */
        val English = DateText(Locale.US)

        private val byLanguage = ConcurrentHashMap<String, DateText>()

        /** For the string `date_language`, which each strings.xml sets to its own language. */
        fun of(languageTag: String): DateText =
            byLanguage.getOrPut(languageTag) { DateText(Locale.forLanguageTag(languageTag)) }
    }
}

/** Dates in the language this [Say] speaks. */
fun Say.dates(): DateText = DateText.of(this("date_language", "en-US"))

/** Dates in the language the screen's text is in, whatever language the phone itself is set to. */
@Composable
fun rememberDateText(): DateText {
    val tag = stringResource(R.string.date_language)
    return remember(tag) { DateText.of(tag) }
}

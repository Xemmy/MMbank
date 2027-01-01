package com.xemmy.mmbank.ui.util

import com.xemmy.mmbank.domain.filter.AccountFilter
import com.xemmy.mmbank.domain.filter.ActivityFilters
import com.xemmy.mmbank.domain.filter.DateRangeFilter
import com.xemmy.mmbank.domain.filter.PeriodUnit
import com.xemmy.mmbank.domain.filter.PeriodWindow
import com.xemmy.mmbank.domain.filter.PersonFilter
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.screens.analytics.AnalyticsDateRange
import com.xemmy.mmbank.ui.screens.copilot.ChatMessage
import com.xemmy.mmbank.ui.screens.rules.RuleDraft
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** What a page keeps while Android has the app closed (0.201.1). */
class KeptTest {

    private fun <T> again(value: T): Any? {
        val bytes = KeptValue.write(value)
        assertNotNull("not written: $value", bytes)
        val read = KeptValue.read(bytes!!)
        assertNotNull("not read back: $value", read)
        return read!!.value
    }

    @Test fun activityFiltersComeBackAsTheyWere() {
        val filters = ActivityFilters(
            dateRange = DateRangeFilter.Custom(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 12, 5)),
            query = "نون noon",
            direction = TransactionDirection.DEBIT,
            account = AccountFilter.Specific(7),
            person = PersonFilter.Specific("Sara"),
        )
        assertEquals(filters, again(filters))
        assertEquals(ActivityFilters(), again(ActivityFilters()))
    }

    /** `when (filter) { All -> … }` compares with `==`: what is read back is a second, equal object, so these must stay `data object`. */
    @Test fun aChoiceWithoutDetailsEqualsTheOneInTheCode() {
        listOf(
            DateRangeFilter.All, DateRangeFilter.Today, DateRangeFilter.Past7Days, DateRangeFilter.Past30Days, DateRangeFilter.ThisMonth,
            DateRangeFilter.LastMonth, DateRangeFilter.YearToDate, DateRangeFilter.StatementCycle,
            AccountFilter.Any, AccountFilter.Unassigned, AccountFilter.HistoryOnly, PersonFilter.Any, PersonFilter.Unassigned,
            AnalyticsDateRange.Daily, AnalyticsDateRange.Weekly, AnalyticsDateRange.Monthly,
        ).forEach { assertEquals(it, again(it)) }
    }

    @Test fun whatWasTypedComesBack() {
        val draft = RuleDraft(
            name = "My bank", pattern = "(?<amount>\\d+)", senderPattern = "BANK", direction = TransactionDirection.CREDIT,
            defaultCurrency = "USD", priorityText = "5", sampleText = "Paid 5\nin two lines", assignAccountId = 3, assignKind = TransactionKind.entries.first(),
        )
        assertEquals(draft, again(draft))
        val chat = listOf(ChatMessage(fromUser = true, text = "how much on food?"), ChatMessage(fromUser = false, text = "120", onDevice = true, drill = "q=food"))
        assertEquals(chat, again(chat))
        assertEquals(chat, again(chat.toMutableList()))
        assertEquals(setOf(4L, 9L), again(setOf(4L, 9L)))
        assertEquals(mapOf(1L to "12.5"), again(mapOf(1L to "12.5")))
        assertEquals(YearMonth.of(2026, 12), again(YearMonth.of(2026, 12)))
        assertEquals(BigDecimal("12.50"), again(BigDecimal("12.50")))
        assertEquals("", again(""))
    }

    /** "No month picked" is an answer; nothing written at all is not. */
    @Test fun nothingPickedIsKeptToo() {
        val read = KeptValue.read(KeptValue.write(null)!!)
        assertNotNull(read)
        assertNull(read!!.value)
    }

    @Test fun whatCannotBeKeptIsLeftOut() {
        assertNull(KeptValue.write(Any()))
        assertNull(KeptValue.write(listOf("a", Any())))
        assertNull(KeptValue.write("x".repeat(KeptValue.MAX_BYTES + 1)))
        assertNotNull(KeptValue.write("x".repeat(KeptValue.MAX_BYTES / 2)))
    }

    @Test fun damagedOrForeignTextOpensThePageAsNew() {
        assertNull(KeptValue.read(ByteArray(0)))
        assertNull(KeptValue.read(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)))
        val whole = KeptValue.write(ActivityFilters(query = "abc"))!!
        assertNull(KeptValue.read(whole.copyOf(whole.size / 2)))
        // A type that is neither the app's nor plain Java or Kotlin is refused before it is loaded.
        assertNull(KeptValue.read(KeptValue.write(org.junit.ComparisonFailure("m", "a", "b"))!!))
        assertNull(KeptValue.read(KeptValue.write(arrayOf(org.junit.ComparisonFailure("m", "a", "b")))!!))
    }

    /** "This month" follows the calendar while the app was closed; a month looked back at stays. */
    @Test fun aPeriodMovesOnOnlyWhenItWasTheRunningOne() {
        val shown = LocalDate.of(2026, 12, 30)
        val later = LocalDate.of(2027, 1, 2)
        val running = ShownPeriod(PeriodWindow(PeriodUnit.MONTH, shown), shown)
        assertEquals(LocalDate.of(2027, 1, 1), running.on(later).range()!!.start)
        val past = ShownPeriod(PeriodWindow(PeriodUnit.MONTH, LocalDate.of(2026, 10, 9)), shown)
        assertEquals(LocalDate.of(2026, 10, 1), past.on(later).range()!!.start)
        val custom = ShownPeriod(PeriodWindow(PeriodUnit.CUSTOM, shown, customStart = LocalDate.of(2026, 12, 1), customEnd = shown), shown)
        assertEquals(custom.window, custom.on(later))
        assertEquals(running, again(running))
        assertEquals(custom, again(custom))
    }

    @Test fun workWaitsForThePageToBeReady() = runBlocking {
        val state = MutableStateFlow(0)
        assertEquals(0, state.awaitReady { it == 0 })
        val scope = CoroutineScope(coroutineContext)
        val feeder = scope.launch { delay(20); state.value = 1; delay(20); state.value = 2 }
        assertEquals(2, state.awaitReady { it == 2 })
        feeder.join()
        // A page that is gone never gets ready: no wait without end.
        assertNull(state.awaitReady(waitMillis = 30) { it == 3 })
    }
}

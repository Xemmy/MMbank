package com.xemmy.mmbank.ui.util

import java.time.LocalDate
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EachDayTest {

    @Test fun theSameValueComesAgainOnANewDayOnly() = runBlocking {
        withTimeout(5_000) {
            val rows = MutableStateFlow("rows")
            val today = MutableStateFlow(LocalDate.of(2026, 12, 31))
            val received = Channel<String>(Channel.UNLIMITED)
            val reader = launch { rows.eachDay(today).collect { received.send(it) } }

            assertEquals("rows", received.receive())
            // The app came to the front again on the same day: nothing to work out again.
            today.value = LocalDate.of(2026, 12, 31)
            assertNull(received.tryReceive().getOrNull())

            today.value = LocalDate.of(2027, 1, 1)
            assertEquals("rows", received.receive())

            rows.value = "more rows"
            assertEquals("more rows", received.receive())
            reader.cancel()
        }
    }
}

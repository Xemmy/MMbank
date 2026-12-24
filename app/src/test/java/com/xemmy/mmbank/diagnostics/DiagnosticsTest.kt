package com.xemmy.mmbank.diagnostics

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsTest {

    @Test
    fun `leaving a screen while it works is not an error`() {
        assertFalse(Diagnostics.isWorthRecording(CancellationException("Job was cancelled")))
        assertTrue(Diagnostics.isWorthRecording(IOException("disk full")))
        assertTrue(Diagnostics.isWorthRecording(IllegalStateException()))
    }

    @Test
    fun `a time limit that ran out is one`() {
        val timedOut = runCatching { runBlocking { withTimeout(1) { delay(10_000) } } }.exceptionOrNull()
        assertTrue("$timedOut", timedOut is TimeoutCancellationException)
        assertTrue(Diagnostics.isWorthRecording(timedOut!!))
    }
}

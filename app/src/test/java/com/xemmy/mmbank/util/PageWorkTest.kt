package com.xemmy.mmbank.util

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageWorkTest {

    private val logged = mutableListOf<String>()
    private val shown = mutableListOf<String>()
    private val elsewhere = mutableListOf<String>()
    private val page = CoroutineScope(Job() + Dispatchers.Unconfined)
    private val app = CoroutineScope(Job() + Dispatchers.Unconfined)
    private val works = PageWork(app, { what, e -> logged += "$what: ${e.message}" }, Dispatchers.Unconfined) { elsewhere += it }

    private fun restore(work: suspend () -> String): Boolean =
        works.start("restore", page, { shown += it }, saying = "Restoring…", failed = { "Not restored" }, work = work)

    @Test
    fun `the page says what is happening and how it went`() {
        val gate = CompletableDeferred<Unit>()
        assertTrue(restore { gate.await(); "Restored" })
        assertTrue(works.running.value)
        assertEquals(listOf("Restoring…"), shown)
        gate.complete(Unit)
        assertFalse(works.running.value)
        assertEquals(listOf("Restoring…", "Restored"), shown)
        assertEquals(emptyList<String>(), elsewhere)
    }

    @Test
    fun `a page that was left doesn't stop it, and the end is said elsewhere`() {
        val gate = CompletableDeferred<Unit>()
        val steps = mutableListOf("tables")
        restore { gate.await(); steps += "settings"; "Restored" }
        page.cancel()
        gate.complete(Unit)
        assertEquals(listOf("tables", "settings"), steps)
        assertEquals(listOf("Restoring…"), shown)
        assertEquals(listOf("Restored"), elsewhere)
    }

    @Test
    fun `one at a time, whichever page asks`() {
        val gate = CompletableDeferred<Unit>()
        var twice = false
        restore { gate.await(); "Restored" }
        assertFalse(restore { twice = true; "Restored again" })
        assertFalse(twice)
        gate.complete(Unit)
        assertEquals(listOf("Restoring…", "Restored"), shown)
        assertTrue("free again", restore { "Restored again" })
    }

    @Test
    fun `a failure is logged, worded by the page and leaves it free again`() {
        restore { throw IOException("disk full") }
        assertEquals(listOf("restore: disk full"), logged)
        assertEquals(listOf("Restoring…", "Not restored"), shown)
        assertFalse(works.running.value)
    }
}

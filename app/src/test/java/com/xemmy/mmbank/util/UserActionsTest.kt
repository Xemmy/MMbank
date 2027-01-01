package com.xemmy.mmbank.util

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserActionsTest {

    private val logged = mutableListOf<String>()
    private var told = 0
    private val app = CoroutineScope(Job() + Dispatchers.Unconfined)
    private val actions = UserActions(app, { what, e -> logged += "$what: ${e.message}" }, Dispatchers.Unconfined) { told++ }

    @Test
    fun `what worked hands back its result and says nothing`() = runBlocking {
        assertEquals(7L, actions.run("Goals.save") { 7L }.await().getOrNull())
        assertEquals(emptyList<String>(), logged)
        assertEquals(0, told)
    }

    @Test
    fun `a failure is logged, told once and never thrown at the page`() = runBlocking {
        val result = actions.run("Goals.save") { throw IOException("disk full") }.await()
        assertTrue(result.isFailure)
        assertNull(result.getOrNull())
        assertEquals(listOf("Goals.save: disk full"), logged)
        assertEquals(1, told)
        assertTrue("the next action still runs", actions.run("Goals.save") { }.await().isSuccess)
    }

    @Test
    fun `leaving the page does not stop it halfway`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val done = mutableListOf<Int>()
        var closed = false
        val page = CoroutineScope(Job() + Dispatchers.Unconfined)
        page.launch {
            actions.run("Review.acceptAll") {
                done += 1
                gate.await()
                done += 2
            }.await()
            closed = true
        }
        page.cancel()
        gate.complete(Unit)
        assertEquals(listOf(1, 2), done)
        assertFalse("the page that is gone must not close another one", closed)
        assertEquals(0, told)
    }

    @Test
    fun `a time limit that runs out is a failure, the app being closed is not`() = runBlocking {
        val never = CompletableDeferred<Unit>()
        assertTrue(actions.run("Rates.refresh") { withTimeout(1) { never.await() } }.await().isFailure)
        assertEquals(1, told)

        val stopped = actions.run("Bills.save") { never.await() }
        app.cancel()
        stopped.join()
        assertEquals("nobody is left to tell", 1, told)
        assertEquals(1, logged.size)
    }

    @Test
    fun `one item that fails does not stop the others`() {
        val done = mutableListOf<Int>()
        val error = runCatching {
            runBlocking {
                listOf(1, 2, 3, 4).forEachThenFail { if (it % 2 == 0) throw IOException("no $it") else done += it }
            }
        }.exceptionOrNull()
        assertEquals(listOf(1, 3), done)
        assertEquals("no 2", error?.message)
    }
}

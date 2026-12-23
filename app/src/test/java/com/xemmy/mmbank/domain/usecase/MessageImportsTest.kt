package com.xemmy.mmbank.domain.usecase

import com.xemmy.mmbank.domain.usecase.ImportPastedMessagesUseCase.Summary
import com.xemmy.mmbank.domain.usecase.MessageImports.State
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageImportsTest {

    private val errors = mutableListOf<String>()
    private val unseen = mutableListOf<State>()
    private val job = Job()
    private val imports = MessageImports(CoroutineScope(job + Dispatchers.Unconfined), { tag, _ -> errors += tag }, { unseen += it })

    @Test
    fun `it tells how far it is, then how it went`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        assertTrue(imports.start("paste") { onProgress -> onProgress(0, 3); onProgress(2, 3); gate.await(); Summary(imported = 3) })
        assertEquals(State.Running(2, 3), imports.state.value)
        gate.complete(Unit)
        assertEquals(State.Done(Summary(imported = 3)), imports.state.first { it !is State.Running })
    }

    @Test
    fun `a second import waits for the first to end`() {
        val gate = CompletableDeferred<Unit>()
        var second = 0
        assertTrue(imports.start("first") { gate.await(); Summary(imported = 1) })
        assertFalse(imports.start("second") { second++; Summary() })
        gate.complete(Unit)
        assertTrue(imports.start("third") { second++; Summary(imported = 2) })
        assertEquals(1, second)
        assertEquals(State.Done(Summary(imported = 2)), imports.state.value)
    }

    @Test
    fun `the result is announced only when the page was left`() = runBlocking {
        val left = CompletableDeferred<Unit>()
        imports.start("left") { left.await(); Summary(imported = 5) }
        left.complete(Unit)
        assertEquals(listOf<State>(State.Done(Summary(imported = 5))), unseen)

        val watched = CompletableDeferred<Unit>()
        val page = launch(Dispatchers.Unconfined) { imports.state.collect { } }
        imports.start("watched") { watched.await(); Summary(imported = 6) }
        watched.complete(Unit)
        page.cancel()
        assertEquals("a page that is open shows the result itself", 1, unseen.size)
    }

    @Test
    fun `a failure ends it, is recorded, and another can start`() {
        imports.start("broken") { error("no more room") }
        assertEquals(State.Failed("no more room"), imports.state.value)
        assertEquals(listOf("broken"), errors)
        assertTrue(imports.start("again") { Summary() })
    }
}

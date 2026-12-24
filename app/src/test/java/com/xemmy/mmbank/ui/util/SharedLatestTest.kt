package com.xemmy.mmbank.ui.util

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedLatestTest {

    /** A cold source that counts how often it is started, like a Room query. */
    private class Source(initial: Int) {
        val starts = AtomicInteger(0)
        val state = MutableStateFlow(initial)
        val flow = flow {
            starts.incrementAndGet()
            emitAll(state)
        }
    }

    /** Runs [block] with a sharing scope that is cancelled afterwards, so runBlocking can return. */
    private fun withSharingScope(block: suspend CoroutineScope.(CoroutineScope) -> Unit): Unit = runBlocking {
        val sharing = CoroutineScope(coroutineContext + Job(coroutineContext[Job]))
        try {
            withTimeout(5_000) { block(this, sharing) }
        } finally {
            sharing.cancel()
        }
    }

    @Test fun manyCollectorsShareOneUpstream() = withSharingScope { sharing ->
        val source = Source(1)
        val shared = source.flow.sharedLatest(sharing)

        val firsts = List(3) { async { shared.first() } }.awaitAll()

        assertEquals(listOf(1, 1, 1), firsts)
        assertEquals(1, source.starts.get())
    }

    @Test fun aChangeReachesEveryCollector() = withSharingScope { sharing ->
        val source = Source(1)
        val shared = source.flow.sharedLatest(sharing)
        val received = Channel<Int>(Channel.UNLIMITED)

        val a = async { shared.onEach { received.send(it) }.take(2).toList() }
        val b = async { shared.onEach { received.send(it) }.take(2).toList() }
        repeat(2) { assertEquals(1, received.receive()) }
        source.state.value = 2

        assertEquals(listOf(1, 2), a.await())
        assertEquals(listOf(1, 2), b.await())
        assertEquals(1, source.starts.get())
    }

    @Test fun aLateCollectorGetsTheLatestValueWithoutANewQuery() = withSharingScope { sharing ->
        val source = Source(1)
        val shared = source.flow.sharedLatest(sharing)
        val received = Channel<Int>(Channel.UNLIMITED)

        val first = async { shared.onEach { received.send(it) }.take(2).toList() }
        assertEquals(1, received.receive())
        source.state.value = 2
        assertEquals(listOf(1, 2), first.await())

        // Within the stop timeout the upstream is still running: the replay answers at once.
        assertEquals(2, shared.first())
        assertEquals(1, source.starts.get())
    }

    @Test fun afterTheUpstreamStopsTheCachedValueIsDropped() = withSharingScope { sharing ->
        val source = Source(1)
        val shared = source.flow.sharedLatest(sharing, stopTimeoutMillis = 0)

        assertEquals(1, shared.first())
        // No collector left: the upstream stops and forgets its last value.
        while (shared.replayCache.isNotEmpty()) yield()
        assertTrue(shared.replayCache.isEmpty())

        source.state.value = 3
        assertEquals(3, shared.first())
        assertEquals(2, source.starts.get())
    }
}

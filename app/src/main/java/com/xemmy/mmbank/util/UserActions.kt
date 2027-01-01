package com.xemmy.mmbank.util

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive

/**
 * Runs what the user asked for: a save, a delete, "Accept all" (0.196.0). Two promises:
 * - It is finished even if its page is left meanwhile. In a page's own scope, Back stopped it halfway.
 * - It never fails in silence. The failure goes to the log and [tellFailed] says so over whatever is open.
 *
 * A page that acts on the outcome (closing the editor) awaits it: on a failure it stays open, so nothing
 * typed is lost.
 */
class UserActions(
    private val scope: CoroutineScope,
    private val log: (String, Throwable) -> Unit,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
    private val tellFailed: () -> Unit,
) {
    fun <T> run(what: String, block: suspend () -> T): Deferred<Result<T>> = scope.async(context) {
        try {
            Result.success(block())
        } catch (e: Throwable) {
            // Stopped with the app itself: nobody is left to tell. A time limit that ran out inside [block]
            // looks the same but leaves this job active, and is a failure like any other.
            ensureActive()
            log(what, e)
            tellFailed()
            Result.failure(e)
        }
    }
}

/** Does [action] for every item even if one of them fails, then fails with the first error: the rest is still done. */
suspend fun <T> Iterable<T>.forEachThenFail(action: suspend (T) -> Unit) {
    var first: Throwable? = null
    for (item in this) {
        try {
            action(item)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (first == null) first = e
        }
    }
    first?.let { throw it }
}

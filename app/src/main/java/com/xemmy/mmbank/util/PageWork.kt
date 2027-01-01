package com.xemmy.mmbank.util

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Work on all of the user's data that takes a moment and says how it went in its own words: restoring or
 * exporting a backup, switching Demo mode (0.196.0). It runs one at a time over the whole app and is finished
 * even if its page is left; the page hears how it went, or [tellElsewhere] says it when the page has gone.
 */
class PageWork(
    private val scope: CoroutineScope,
    private val log: (String, Throwable) -> Unit,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
    private val tellElsewhere: (String) -> Unit,
) {
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    /**
     * Shows [saying], then does [work] and shows the sentence it returns, or [failed]'s for what went wrong.
     * False, and nothing is started or shown, while other work is still going.
     */
    fun start(
        what: String,
        page: CoroutineScope,
        show: (String) -> Unit,
        saying: String? = null,
        failed: (Throwable) -> String,
        work: suspend () -> String,
    ): Boolean {
        if (!_running.compareAndSet(expect = false, update = true)) return false
        saying?.let(show)
        scope.launch(context) {
            val message = try {
                work()
            } catch (e: Throwable) {
                // Stopped with the app itself: nobody is left to tell.
                ensureActive()
                log(what, e)
                failed(e)
            }
            _running.value = false
            if (page.isActive) show(message) else tellElsewhere(message)
        }
        return true
    }
}

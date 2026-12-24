package com.xemmy.mmbank.domain.usecase

import com.xemmy.mmbank.domain.usecase.ImportPastedMessagesUseCase.Summary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Runs one import of bank messages at a time, in the app's own [scope]: a few hundred messages take a
 * while, and leaving the page must not stop them half-way. The page follows [state]; when it has been
 * left by the time the import ends, [onEndUnseen] says how it went.
 */
class MessageImports(
    private val scope: CoroutineScope,
    private val recordError: (tag: String, error: Throwable) -> Unit,
    private val onEndUnseen: (State) -> Unit,
) {
    sealed interface State {
        /** Nothing was imported since the app started. */
        data object None : State

        /** [total] is 0 while the messages are still being collected. */
        data class Running(val done: Int = 0, val total: Int = 0) : State
        data class Done(val summary: Summary) : State
        
        /** It stopped before the end; what was added until then stays. The error itself is in the log. */
        data object Failed : State
    }

    private val _state = MutableStateFlow<State>(State.None)
    val state: StateFlow<State> = _state

    /** Starts [work], which reports how many messages are done, out of how many. Does nothing while one runs. */
    fun start(tag: String, work: suspend (onProgress: (done: Int, total: Int) -> Unit) -> Summary): Boolean {
        val before = _state.value
        if (before is State.Running || !_state.compareAndSet(before, State.Running())) return false
        scope.launch {
            val end = runCatching { work { done, total -> _state.value = State.Running(done, total) } }.fold(
                onSuccess = { State.Done(it) },
                onFailure = {
                    recordError(tag, it)
                    State.Failed
                },
            )
            val unseen = _state.subscriptionCount.value == 0
            _state.value = end
            if (unseen) onEndUnseen(end)
        }
        return true
    }
}

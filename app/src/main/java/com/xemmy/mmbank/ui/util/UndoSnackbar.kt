package com.xemmy.mmbank.ui.util

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import com.xemmy.mmbank.R
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

/** What just happened, with the way back when there is one. A view model emits it; [rememberUndoSnackbar] shows it. */
class UndoEvent(val message: String, val undo: (() -> Unit)? = null)

/**
 * The snackbar for a screen's [events]. A newer message replaces the one on screen; one with Undo stays
 * long enough to read and can be closed (Material 3 would otherwise keep it up for ever).
 */
@Composable
fun rememberUndoSnackbar(events: Flow<UndoEvent>): SnackbarHostState {
    val host = remember { SnackbarHostState() }
    ShowUndoEvents(host, events)
    return host
}

/** Shows [events] with their Undo in [host], for a screen that already has a snackbar of its own. */
@Composable
fun ShowUndoEvents(host: SnackbarHostState, events: Flow<UndoEvent>) {
    val undoLabel by rememberUpdatedState(stringResource(R.string.transaction_detail_undo))
    LaunchedEffect(events) {
        events.collectLatest { event ->
            val result = host.showSnackbar(
                message = event.message,
                actionLabel = undoLabel.takeIf { event.undo != null },
                withDismissAction = event.undo != null,
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) event.undo?.invoke()
        }
    }
}

package com.xemmy.mmbank.ui.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Goes over the ledger on a background thread. A view model's scope runs on the thread that draws,
 * and with years of history a single pass over every payment is enough to make the screen stutter.
 * A flow does the same with `.flowOn(Dispatchers.Default)` before its `stateIn`
 * (`BackgroundWorkTest` checks that one).
 */
suspend fun <T> offMain(work: suspend () -> T): T = withContext(Dispatchers.Default) { work() }

package com.xemmy.mmbank.ui.util

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.shareIn

/**
 * One collection of this flow shared by every collector in [scope] (J3, 0.158.1): Home combines
 * the ledger into a dozen cards, and each card used to open its own Room query and map the whole
 * table again on every change.
 *
 * - New collectors get the latest value straight away (replay 1).
 * - The upstream stops [stopTimeoutMillis] after the last collector leaves (a rotation or a quick
 *   trip to another screen keeps it), and its cached value is dropped then, so a collector that
 *   comes back later waits for a fresh read instead of computing on a stale list.
 * - An exception in the upstream is not delivered to the collectors (shareIn hands it to [scope]),
 *   so callers retry before sharing, e.g. `recoverAndRetry(...) { null }.sharedLatest(scope)`.
 *
 * Meant for live screens. One-off snapshots (`observeTransactions().first()` after a write) should
 * keep reading the repository's own cold flow, which always queries afresh.
 */
fun <T> Flow<T>.sharedLatest(scope: CoroutineScope, stopTimeoutMillis: Long = 5_000): SharedFlow<T> =
    shareIn(
        scope,
        SharingStarted.WhileSubscribed(stopTimeoutMillis = stopTimeoutMillis, replayExpirationMillis = 0),
        replay = 1,
    )

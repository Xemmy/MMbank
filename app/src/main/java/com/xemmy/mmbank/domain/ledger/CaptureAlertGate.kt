package com.xemmy.mmbank.domain.ledger

import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionSource

/**
 * Which captured rows may raise a budget alert. An alert is about money that just went out,
 * so only a live capture (SMS or a notification, not a pasted backlog, a manual entry or a
 * sync) from the last day qualifies: pasting last month's messages must not announce last
 * month's overspend, nor reset this month's "already alerted" keys.
 *
 * Pure and JVM-testable.
 */
object CaptureAlertGate {

    const val FRESH_MILLIS: Long = 24L * 60 * 60 * 1000

    /** A notification's post time can run slightly ahead of this device's clock. */
    const val CLOCK_SKEW_MILLIS: Long = 5L * 60 * 1000

    private val LIVE_SOURCES = setOf(TransactionSource.SMS, TransactionSource.PUSH_NOTIFICATION)

    fun isLiveAndFresh(tx: Transaction, nowMillis: Long): Boolean = isLiveAndFresh(tx.source, tx.timestampMillis, nowMillis)

    fun isLiveAndFresh(source: TransactionSource, timestampMillis: Long, nowMillis: Long): Boolean =
        source in LIVE_SOURCES && nowMillis - timestampMillis in -CLOCK_SKEW_MILLIS..FRESH_MILLIS

    /** The daily-budget pacing check applies to this row. */
    fun pacesDailyBudget(tx: Transaction, nowMillis: Long): Boolean =
        LedgerMath.isSpend(tx) && isLiveAndFresh(tx, nowMillis)

    /** The per-category monthly cap check applies to this row. */
    fun checksCategoryCap(tx: Transaction, nowMillis: Long): Boolean =
        LedgerMath.isSpend(tx) && tx.categoryId != null && isLiveAndFresh(tx, nowMillis)
}

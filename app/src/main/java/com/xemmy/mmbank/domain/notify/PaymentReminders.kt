package com.xemmy.mmbank.domain.notify

import com.xemmy.mmbank.domain.intelligence.UpcomingPayments
import com.xemmy.mmbank.domain.intelligence.UpcomingPayments.Kind

/**
 * Which payments to remind about this morning (0.201.0), read from the one list of what is about
 * to be paid ([UpcomingPayments]). So a payment tracked in two places reminds once, a subscription
 * that probably stopped never does, and every kind the Upcoming page lists is covered.
 *
 * A payment reminds twice at most: once when it comes within [AHEAD_DAYS] days, and again on its
 * day if it is still unpaid (or on the next morning the phone is on). What was already said is
 * remembered by [Reminder.key], which holds the due date, so next month's payment starts afresh.
 *
 * Pure and JVM-testable.
 */
object PaymentReminders {

    /** How many days before its date a payment is first mentioned. */
    const val AHEAD_DAYS = 3L

    enum class Stage { AHEAD, DUE }

    /** The two switches in Settings → Notifications, and what each one speaks for. */
    enum class Stream(val kinds: Set<Kind>) {
        SUBSCRIPTIONS(setOf(Kind.SUBSCRIPTION)),
        PAYMENTS(setOf(Kind.BILL, Kind.CARD, Kind.PAY_LATER, Kind.LOAN)),
    }

    /** The alert that stands for [item]: one per payment, so "due today" replaces its "due in 3 days". */
    fun tagOf(item: UpcomingPayments.Item) = AlertTag(alertKind(item.kind), item.key)

    private fun alertKind(kind: Kind): AlertKind = when (kind) {
        Kind.BILL -> AlertKind.BILL
        Kind.SUBSCRIPTION -> AlertKind.SUBSCRIPTION
        Kind.CARD -> AlertKind.CARD_DUE
        Kind.PAY_LATER -> AlertKind.PAY_LATER_DUE
        Kind.LOAN -> AlertKind.LOAN_DUE
    }

    /** The kinds of alert that stand for a payment still to be made. */
    val ALERT_KINDS: Set<AlertKind> = Kind.entries.mapTo(mutableSetOf(), ::alertKind)

    data class Reminder(val item: UpcomingPayments.Item, val stage: Stage) {
        val key: String get() = "${item.key}#$stage"
    }

    /**
     * What is worth saying about [item] today; null for nothing yet, or nothing any more. A
     * subscription charges itself, so one mention before it renews is enough. A loan payment leaves
     * by itself too and its message can be missed, so it is never called late.
     */
    fun stageOf(item: UpcomingPayments.Item): Stage? = when {
        item.daysUntil > AHEAD_DAYS -> null
        item.kind == Kind.SUBSCRIPTION -> Stage.AHEAD.takeIf { item.daysUntil >= 0 }
        item.daysUntil > 0 -> Stage.AHEAD
        item.kind == Kind.LOAN -> Stage.DUE.takeIf { item.daysUntil == 0L }
        else -> Stage.DUE
    }

    /** The reminders of [stream] still to be sent, soonest first; [sent] holds the keys of earlier ones. */
    fun pending(items: List<UpcomingPayments.Item>, stream: Stream, sent: Set<String>): List<Reminder> = items
        .filter { it.kind in stream.kinds }
        .mapNotNull { item -> stageOf(item)?.let { Reminder(item, it) } }
        .filter { it.key !in sent }
        .sortedBy { it.item.dueDate }

    /** Only the keys of payments still to come, so what is remembered never grows for good. */
    fun prune(sent: Set<String>, items: List<UpcomingPayments.Item>): Set<String> {
        val live = items.flatMapTo(mutableSetOf()) { item -> Stage.entries.map { Reminder(item, it).key } }
        return sent.intersect(live)
    }
}

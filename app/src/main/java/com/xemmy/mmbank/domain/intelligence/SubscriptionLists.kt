package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.model.Subscription

/**
 * Every row of the Subscriptions page, each in exactly one list. They come out of one reading of the table on
 * purpose: read one by one, a row that moves (tracked, ended, restored) is in two lists for an instant, and a
 * lazy list that gets the same row twice closes the app.
 */
data class SubscriptionLists(
    /** Counted: found with confidence, or the user's own. Soonest renewal first. */
    val active: List<Subscription> = emptyList(),
    /** Found, but not sure enough to count. Surest first. */
    val possible: List<Subscription> = emptyList(),
    /** The user said they ended, latest first. */
    val ended: List<Subscription> = emptyList(),
    /** Off the list, by name. */
    val removed: List<Subscription> = emptyList(),
) {
    companion object {
        private val byName = compareBy<Subscription, String>(String.CASE_INSENSITIVE_ORDER) { it.merchant }

        fun of(rows: List<Subscription>): SubscriptionLists {
            val (removed, kept) = rows.partition { it.dismissed }
            val (ended, open) = kept.partition { it.endedAtMillis != null }
            val (active, possible) = open.partition { it.confidence >= SubscriptionRadarEngine.CONFIDENT }
            return SubscriptionLists(
                active = active.sortedBy { it.nextDueDateMillis },
                possible = possible.sortedWith(compareByDescending<Subscription> { it.confidence }.then(byName)),
                ended = ended.sortedByDescending { it.endedAtMillis },
                removed = removed.sortedWith(byName),
            )
        }
    }
}

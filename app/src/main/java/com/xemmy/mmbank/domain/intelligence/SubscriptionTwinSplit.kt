package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.model.Subscription

/**
 * "Split into 2" for a row that holds identical twins (`lines` > 1): one line leaves it as a row of its own,
 * so each can be renamed, linked to its own charges or removed. Both rows become the user's (a rescan keeps
 * them), the per-line price and cadence stay, and the cost per cycle is unchanged.
 */
object SubscriptionTwinSplit {
    class Plan(val keep: Subscription, val added: Subscription)

    fun plan(row: Subscription): Plan? {
        if (row.lines < 2) return null
        val keep = row.copy(lines = row.lines - 1, isManual = true)
        val added = row.copy(id = 0, lines = 1, isManual = true, dismissed = false, previousAmount = null, endedAtMillis = null)
        return Plan(keep, added)
    }
}

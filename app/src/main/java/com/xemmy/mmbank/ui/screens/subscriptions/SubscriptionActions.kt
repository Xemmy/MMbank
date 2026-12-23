package com.xemmy.mmbank.ui.screens.subscriptions

import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.intelligence.SubscriptionLinks
import com.xemmy.mmbank.domain.intelligence.SubscriptionRescan
import com.xemmy.mmbank.domain.intelligence.SubscriptionSnapshot
import com.xemmy.mmbank.domain.intelligence.SubscriptionTwinSplit
import com.xemmy.mmbank.domain.model.Subscription
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.ui.util.UndoEvent
import com.xemmy.mmbank.ui.util.offMain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

/** A merchant being renamed, and how many payments carry its name. */
data class MerchantRename(val merchant: String, val count: Int)

/**
 * Everything the user can do to a subscription, shared by the list and the subscription's own page.
 * Each answer that takes something away says so and can be undone ([events]). A view model owns one.
 */
class SubscriptionActions(private val container: AppContainer, private val scope: CoroutineScope) {

    private val repository get() = container.subscriptionRepository

    private val _events = MutableSharedFlow<UndoEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<UndoEvent> = _events

    /** Merchants the user marked "never a subscription", as brand keys. */
    val neverKeys = MutableStateFlow(container.preferences.neverSubscriptionKeys)

    /** The rename being asked about, or null. */
    val renaming = MutableStateFlow<MerchantRename?>(null)

    fun say(message: String) {
        _events.tryEmit(UndoEvent(message))
    }

    /** A possible one is real: it becomes the user's own. */
    fun track(row: Subscription) = run("track") {
        withUndo(row, container.say("subscriptions_tracked", "%1\$s is on your list", row.merchant)) {
            repository.track(row.id, repository.chargesOf(row, ledger()))
        }
    }

    /** The user cancelled it. The row keeps its history and leaves the totals. */
    fun end(row: Subscription) = run("end") {
        withUndo(row, container.say("subscriptions_ended_message", "%1\$s has ended. It is out of your totals.", row.merchant)) {
            repository.end(row.id, System.currentTimeMillis(), repository.chargesOf(row, ledger()))
        }
    }

    /** Brings an ended or removed row back to the list. */
    fun restore(row: Subscription) = run("restore") {
        repository.restore(row.id)
        repository.rescan(ledger())
        // Also takes the place of the message that offered Undo.
        say(container.say("subscriptions_tracked", "%1\$s is on your list", row.merchant))
    }

    /** "Not a subscription", this one only: the row stays among the removed ones, so a scan does not find it again. */
    fun hide(row: Subscription) = run("hide") {
        withUndo(row, removedMessage(row)) { repository.dismiss(row.id) }
    }

    /**
     * Takes one of the user's own rows off the list. If a scan would find its charges again, it is kept among
     * the removed ones instead of deleted, or it returned minutes later ([SubscriptionRescan.wouldComeBack]).
     */
    fun remove(row: Subscription) = run("remove") {
        withUndo(row, removedMessage(row)) {
            val comesBack = offMain { SubscriptionRescan.wouldComeBack(row, repository.links(), ledger()) }
            if (comesBack) repository.dismiss(row.id) else repository.delete(row.id)
        }
    }

    /** "Not a subscription", for good: nothing at this merchant is detected again. */
    fun never(row: Subscription) = run("never") {
        val key = SubscriptionRescan.keyOf(row.merchant)
        val before = SubscriptionSnapshot.of(row, repository.links())
        setNever(key, true)
        repository.rescan(ledger())
        _events.tryEmit(
            UndoEvent(container.say("subscriptions_never_message", "%1\$s will never be found as a subscription", row.merchant)) {
                run("undo") {
                    setNever(key, false)
                    repository.restoreRow(before)
                    repository.rescan(ledger())
                }
            },
        )
    }

    /** Lets a merchant be detected again. */
    fun allow(key: String) = run("allow") {
        setNever(key, false)
        repository.rescan(ledger())
    }

    fun link(row: Subscription, charges: List<Transaction>) = run("link") {
        own(row)
        charges.forEach { repository.link(it.id, row.id) }
        repository.rescan(ledger())
    }

    fun unlink(charge: Transaction) = run("unlink") {
        repository.unlink(charge.id)
        repository.rescan(ledger())
    }

    /** Saves [edited] over [row], keeping its id. */
    fun saveEdit(row: Subscription, edited: Subscription) = run("saveEdit") {
        own(row)
        repository.saveManual(edited)
        repository.rescan(ledger())
    }

    /** Moves one identical twin into a row of its own ([SubscriptionTwinSplit]). */
    fun splitTwin(row: Subscription) = run("splitTwin") {
        val plan = SubscriptionTwinSplit.plan(row) ?: return@run
        repository.saveManual(plan.keep)
        repository.saveManual(plan.added)
        say(container.say("subscriptions_split_message", "%1\$s is now two rows on your list", row.merchant))
    }

    /** Starts a subscription from [charge], which counts as its first. */
    fun createFrom(charge: Transaction) = run("createFrom") {
        val id = repository.saveManual(SubscriptionLinks.manualFrom(charge))
        repository.link(charge.id, id)
        repository.rescan(ledger())
    }

    fun add(subscription: Subscription) = run("add") { repository.saveManual(subscription) }

    fun startRename(merchant: String) = run("startRename") {
        renaming.value = MerchantRename(merchant, container.merchantAliasRepository.countMerchant(merchant))
    }

    fun rename(to: String, alsoFuture: Boolean) {
        val from = renaming.value?.merchant ?: return
        renaming.value = null
        run("rename") { container.merchantAliasRepository.renameMerchant(from, to, alsoFuture) }
    }

    /** A detected row about to be changed becomes the user's, with the charges it was found from. */
    private suspend fun own(row: Subscription) {
        if (!row.isManual) repository.track(row.id, repository.chargesOf(row, ledger()))
    }

    private suspend fun withUndo(row: Subscription, message: String, change: suspend () -> Unit) {
        val before = SubscriptionSnapshot.of(row, repository.links())
        change()
        _events.tryEmit(UndoEvent(message) { run("undo") { repository.restoreRow(before) } })
    }

    private fun removedMessage(row: Subscription) = container.say("subscriptions_removed_message", "%1\$s is off your list", row.merchant)

    private suspend fun ledger(): List<Transaction> = container.transactionRepository.getAllReal()

    private fun setNever(key: String, never: Boolean) {
        val next = container.preferences.neverSubscriptionKeys.let { if (never) it + key else it - key }
        container.preferences.neverSubscriptionKeys = next
        neverKeys.value = next
    }

    private fun run(what: String, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                container.recordError("SubscriptionActions.$what", e)
                say(container.say("paid_failed", "That didn't work. Please try again."))
            }
        }
    }
}

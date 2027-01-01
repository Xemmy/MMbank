package com.xemmy.mmbank.domain.onboarding

import com.xemmy.mmbank.ui.util.Say

/**
 * The "Get started" checklist on Home (Phase 3 / onboarding): four things that
 * make the difference between an app that quietly fills itself in and an empty
 * one. Every step is derived from real state, never from a "mark done" tap, so
 * it can't be wrong and it ticks itself off as the user does things.
 *
 * The card shows until every step is done or the user dismisses it; once
 * dismissed it stays away. Pure and JVM-testable.
 */
object OnboardingChecklist {

    enum class StepId { ALLOW_CAPTURE, ADD_ACCOUNT, FIRST_TRANSACTION, BACK_UP }

    data class Step(val id: StepId, val done: Boolean)

    data class Inputs(
        /** Notification access or SMS permission granted -- either lets MMbank see bank messages. */
        val captureAllowed: Boolean,
        val accountCount: Int,
        val transactionCount: Int,
        /** An encrypted backup was exported at some point (see `AppPreferences.lastBackupAt`). */
        val hasBackedUp: Boolean,
    )

    data class Checklist(val steps: List<Step>) {
        val doneCount: Int get() = steps.count { it.done }
        val complete: Boolean get() = steps.all { it.done }

        /** The first step still to do, which the card highlights. */
        val next: Step? get() = steps.firstOrNull { !it.done }
    }

    fun build(inputs: Inputs): Checklist = Checklist(
        listOf(
            Step(StepId.ALLOW_CAPTURE, inputs.captureAllowed),
            Step(StepId.ADD_ACCOUNT, inputs.accountCount > 0),
            Step(StepId.FIRST_TRANSACTION, inputs.transactionCount > 0),
            Step(StepId.BACK_UP, inputs.hasBackedUp),
        ),
    )

    fun title(id: StepId, say: Say = Say.English): String = when (id) {
        StepId.ALLOW_CAPTURE -> say("onboarding_allow_capture", "Let MMbank read your bank messages")
        StepId.ADD_ACCOUNT -> say("onboarding_add_account", "Add your first account")
        StepId.FIRST_TRANSACTION -> say("onboarding_first_transaction", "See your first transaction")
        StepId.BACK_UP -> say("onboarding_back_up", "Make a backup")
    }

    fun detail(id: StepId, say: Say = Say.English): String = when (id) {
        StepId.ALLOW_CAPTURE -> say("onboarding_allow_capture_about", "Allow notification access or SMS so transactions appear on their own.")
        StepId.ADD_ACCOUNT -> say("onboarding_add_account_about", "Accounts keep balances right and let captured messages find their home.")
        StepId.FIRST_TRANSACTION ->
            say("onboarding_first_transaction_about", "It shows up here once a bank message arrives, or add a cash spend yourself.")
        StepId.BACK_UP -> say("onboarding_back_up_about", "An encrypted copy you can restore from. Also what lets old history be pruned safely.")
    }

    /** Show the card only while there is something left to do and the user hasn't waved it away. */
    fun shouldShow(dismissed: Boolean, checklist: Checklist): Boolean = !dismissed && !checklist.complete
}

package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.days

/** One check on the Data-health page. */
enum class HealthKind {
    CAPTURE,
    NO_ACCOUNT,
    TO_REVIEW,
    CAPTURE_DUPLICATES,
    BILL_DUPLICATES,
    INTEGRITY,
    UNCONVERTED,
    BACKUP,
}

/**
 * One row: [count] is rows (or pairs, or issues) still to fix; for [HealthKind.BACKUP] it is the days
 * since the last backup (-1 = never), and for [HealthKind.CAPTURE] it is 0.
 */
data class HealthItem(val kind: HealthKind, val count: Int, val ok: Boolean, val action: AdviceAction)

/**
 * The one place that says whether the data under the app can be trusted (Money coach H4). It joins
 * checks that live on separate screens (capture, Activity's "in no account" and duplicate cards,
 * the To-review queue, Bills' merge card, the Integrity check, missing exchange rates, backups) into
 * one ordered list: capture first (nothing else matters if messages stop arriving), then correcting
 * what was captured, then safety.
 */
object DataHealth {

    data class Inputs(
        val captureHealthy: Boolean,
        val rowsNeedingAccount: Int,
        val toReview: Int,
        val captureDuplicates: Int,
        val billDuplicates: Int,
        /** Integrity issues worth interrupting for ([com.xemmy.mmbank.domain.ledger.IntegrityChecker.Report.actionableCount]). */
        val integrityIssues: Int,
        val unconvertedRows: Int,
        /** Days since the last encrypted backup; null = never. */
        val daysSinceBackup: Long?,
    )

    data class Report(
        val items: List<HealthItem>,
        val level: Confidence,
        val learning: LearningAccuracy? = null,
    ) {
        val problems: Int get() = items.count { !it.ok }
    }

    fun items(i: Inputs): List<HealthItem> {
        val backupOk = i.daysSinceBackup != null && i.daysSinceBackup <= DataConfidence.STALE_BACKUP_DAYS
        return listOf(
            HealthItem(HealthKind.CAPTURE, 0, i.captureHealthy, AdviceAction.CAPTURE_SETTINGS),
            HealthItem(HealthKind.NO_ACCOUNT, i.rowsNeedingAccount, i.rowsNeedingAccount == 0, AdviceAction.UNASSIGNED_ACTIVITY),
            HealthItem(HealthKind.TO_REVIEW, i.toReview, i.toReview == 0, AdviceAction.REVIEW_TRANSACTIONS),
            HealthItem(HealthKind.CAPTURE_DUPLICATES, i.captureDuplicates, i.captureDuplicates == 0, AdviceAction.DUPLICATES),
            HealthItem(HealthKind.BILL_DUPLICATES, i.billDuplicates, i.billDuplicates == 0, AdviceAction.BILLS),
            HealthItem(HealthKind.INTEGRITY, i.integrityIssues, i.integrityIssues == 0, AdviceAction.INTEGRITY),
            HealthItem(HealthKind.UNCONVERTED, i.unconvertedRows, i.unconvertedRows == 0, AdviceAction.NONE),
            HealthItem(HealthKind.BACKUP, i.daysSinceBackup?.toInt() ?: -1, backupOk, AdviceAction.BACKUP),
        )
    }

    /**
     * The advice's own confidence level, lowered to MEDIUM when a check other than the backup fails
     * (a stale backup is advice, never a doubt about the numbers, as in [DataConfidence]).
     */
    fun level(adviceLevel: Confidence, items: List<HealthItem>): Confidence {
        val doubt = items.any { !it.ok && it.kind != HealthKind.BACKUP }
        return if (adviceLevel == Confidence.HIGH && doubt) Confidence.MEDIUM else adviceLevel
    }

    fun build(i: Inputs, adviceLevel: Confidence, learning: LearningAccuracy?): Report {
        val items = items(i)
        return Report(items, level(adviceLevel, items), learning)
    }

    /**
     * Rows still missing a category or waiting for a category suggestion to be approved: the same rows
     * as the Review screen (`TransactionDao.observeUncategorized`). Moves between the user's own
     * accounts and adjustments never need a category.
     */
    fun needsReview(tx: Transaction): Boolean =
        (tx.needsCategoryApproval || tx.categoryId == null) &&
            tx.kind != TransactionKind.TRANSFER &&
            tx.kind != TransactionKind.CARD_PAYMENT &&
            tx.kind != TransactionKind.ADJUSTMENT

    fun toReviewCount(transactions: List<Transaction>): Int = transactions.count { !it.isDemo && needsReview(it) }
}

/** The words on the Data-health page and the monthly close checklist. Plain, so they are JVM-tested. */
object DataHealthText {

    data class Line(val title: String, val body: String)

    fun item(item: HealthItem, say: Say = Say.English): Line {
        val one = item.count == 1
        val n = item.count.toString()
        return when (item.kind) {
            HealthKind.CAPTURE -> if (item.ok) {
                Line(say("dhealth_capture_ok", "Bank messages are arriving"), say("dhealth_capture_ok_body", "Notification access, SMS and battery settings look right."))
            } else {
                Line(say("dhealth_capture", "Bank messages may have stopped arriving"), say("dhealth_capture_body", "Check notification access, SMS permission and battery settings, or new spending will be missed."))
            }
            HealthKind.NO_ACCOUNT -> if (item.ok) {
                Line(say("dhealth_account_ok", "Every transaction has an account"), say("dhealth_account_ok_body", "All balances include everything captured."))
            } else {
                Line(
                    if (one) say("dhealth_account_one", "1 transaction in no account") else say("dhealth_account_many", "%1\$s transactions in no account", n),
                    say("dhealth_account_body", "Money in no account is in no balance. Pick the account each one came from."),
                )
            }
            HealthKind.TO_REVIEW -> if (item.ok) {
                Line(say("dhealth_review_ok", "Nothing waiting for a category"), say("dhealth_review_ok_body", "Every spending row is filed."))
            } else {
                Line(
                    if (one) say("dhealth_review_one", "1 transaction to review") else say("dhealth_review_many", "%1\$s transactions to review", n),
                    say("dhealth_review_body", "Rows with no category, or a suggestion waiting for your yes, skew needs, wants and budgets."),
                )
            }
            HealthKind.CAPTURE_DUPLICATES -> if (item.ok) {
                Line(say("dhealth_twice_ok", "No payments recorded twice"), say("dhealth_twice_ok_body", "Each payment was saved once."))
            } else {
                Line(
                    if (one) say("dhealth_twice_one", "1 payment may be recorded twice") else say("dhealth_twice_many", "%1\$s payments may be recorded twice", n),
                    say("dhealth_twice_body", "The same payment arrived by SMS and by notification. Merge each pair on Activity."),
                )
            }
            HealthKind.BILL_DUPLICATES -> if (item.ok) {
                Line(say("dhealth_bills_ok", "No doubled bill payments"), say("dhealth_bills_ok_body", "Bank deductions and provider receipts are merged."))
            } else {
                Line(
                    if (one) say("dhealth_bills_one", "1 payment to bills recorded twice") else say("dhealth_bills_many", "%1\$s payments to bills recorded twice", n),
                    say("dhealth_bills_body", "The bank's message and the provider's receipt were saved separately. Merge them on Bills."),
                )
            }
            HealthKind.INTEGRITY -> if (item.ok) {
                Line(say("dhealth_balance_ok", "Balances match your bank"), say("dhealth_balance_ok_body", "The integrity check found nothing to fix."))
            } else {
                Line(
                    if (one) say("dhealth_balance_one", "1 balance issue") else say("dhealth_balance_many", "%1\$s balance issues", n),
                    say("dhealth_balance_body", "Your books differ from what the bank last reported, or a transfer is missing its other half."),
                )
            }
            HealthKind.UNCONVERTED -> if (item.ok) {
                Line(say("dhealth_rates_ok", "Every amount converts to your currency"), say("dhealth_rates_ok_body", "Exchange rates are available for every currency you use."))
            } else {
                Line(
                    if (one) say("dhealth_rates_one", "1 transaction with no exchange rate") else say("dhealth_rates_many", "%1\$s transactions with no exchange rate", n),
                    say("dhealth_rates_body", "They are left out of totals until a rate is available. Update the exchange rates in Currency & preferences."),
                )
            }
            HealthKind.BACKUP -> when {
                item.ok -> Line(
                    when (item.count) {
                        0 -> say("dhealth_backed_up_today", "Backed up today")
                        1 -> say("dhealth_backed_up_yesterday", "Backed up yesterday")
                        else -> say("dhealth_backed_up_days", "Backed up %1\$s ago", say.days(item.count))
                    },
                    say("dhealth_backed_up_body", "Your history is safe in an encrypted backup."),
                )
                item.count < 0 -> Line(say("dhealth_never_backed_up", "Never backed up"), say("dhealth_never_backed_up_body", "An encrypted backup protects your history if the phone is lost or reset."))
                else -> Line(
                    when (item.count) {
                        0 -> say("dhealth_last_backup_today", "Last backup today")
                        1 -> say("dhealth_last_backup_yesterday", "Last backup yesterday")
                        else -> say("dhealth_last_backup_days", "Last backup %1\$s ago", say.days(item.count))
                    },
                    say("dhealth_last_backup_body", "Back up again; a backup older than %1\$s misses a month of history.", say.days(DataConfidence.STALE_BACKUP_DAYS)),
                )
            }
        }
    }

    fun level(level: Confidence, say: Say = Say.English): String = when (level) {
        Confidence.HIGH -> say("dhealth_level_high", "Your data looks solid")
        Confidence.MEDIUM -> say("dhealth_level_medium", "A few things to fix")
        Confidence.LOW -> say("dhealth_level_low", "Too thin for confident advice yet")
    }

    fun step(step: MonthlyClose.Step, say: Say = Say.English): Line {
        val n = step.count.toString()
        return when (step.kind) {
            MonthlyClose.StepKind.REVIEW -> Line(
                say("mclose_review", "Review the month's transactions"),
                when {
                    step.done -> say("mclose_review_done", "Every row is filed.")
                    step.count == 1 -> say("mclose_review_one", "1 transaction still needs a category.")
                    else -> say("mclose_review_many", "%1\$s transactions still need a category.", n)
                },
            )
            MonthlyClose.StepKind.RECONCILE -> Line(
                say("mclose_balances", "Check your balances"),
                when {
                    step.done -> say("mclose_balances_done", "Every account matches what the bank reported.")
                    step.count == 1 -> say("mclose_balances_one", "1 account needs a look.")
                    else -> say("mclose_balances_many", "%1\$s accounts need a look.", n)
                },
            )
            MonthlyClose.StepKind.RECURRING -> Line(
                say("mclose_recurring", "Confirm bills and subscriptions"),
                if (step.done) say("mclose_recurring_done", "Everything due that month is paid or confirmed.") else say("mclose_recurring_left", "%1\$s still unpaid or not seen that month: mark it paid, match the charge, or dismiss it.", n),
            )
            MonthlyClose.StepKind.REPORT -> Line(
                say("mclose_report", "Read the monthly report"),
                if (step.done) say("mclose_report_done", "Done.") else say("mclose_report_left", "Where the money went, against the month before."),
            )
        }
    }
}

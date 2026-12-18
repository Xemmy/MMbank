package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionKind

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

    private fun rows(n: Int) = if (n == 1) "1 transaction" else "$n transactions"
    private fun pairs(n: Int) = if (n == 1) "1 payment" else "$n payments"

    fun item(item: HealthItem): Line = when (item.kind) {
        HealthKind.CAPTURE -> if (item.ok) {
            Line("Bank messages are arriving", "Notification access, SMS and battery settings look right.")
        } else {
            Line("Bank messages may have stopped arriving", "Check notification access, SMS permission and battery settings, or new spending will be missed.")
        }
        HealthKind.NO_ACCOUNT -> if (item.ok) {
            Line("Every transaction has an account", "All balances include everything captured.")
        } else {
            Line("${rows(item.count)} in no account", "Money in no account is in no balance. Pick the account each one came from.")
        }
        HealthKind.TO_REVIEW -> if (item.ok) {
            Line("Nothing waiting for a category", "Every spending row is filed.")
        } else {
            Line("${rows(item.count)} to review", "Rows with no category, or a suggestion waiting for your yes, skew needs, wants and budgets.")
        }
        HealthKind.CAPTURE_DUPLICATES -> if (item.ok) {
            Line("No payments recorded twice", "Each payment was saved once.")
        } else {
            Line("${pairs(item.count)} may be recorded twice", "The same payment arrived by SMS and by notification. Merge each pair on Activity.")
        }
        HealthKind.BILL_DUPLICATES -> if (item.ok) {
            Line("No doubled bill payments", "Bank deductions and provider receipts are merged.")
        } else {
            Line("${pairs(item.count)} to bills recorded twice", "The bank's message and the provider's receipt were saved separately. Merge them on Bills.")
        }
        HealthKind.INTEGRITY -> if (item.ok) {
            Line("Balances match your bank", "The integrity check found nothing to fix.")
        } else {
            Line(if (item.count == 1) "1 balance issue" else "${item.count} balance issues", "Your books differ from what the bank last reported, or a transfer is missing its other half.")
        }
        HealthKind.UNCONVERTED -> if (item.ok) {
            Line("Every amount converts to your currency", "Exchange rates are available for every currency you use.")
        } else {
            Line("${rows(item.count)} with no exchange rate", "They are left out of totals until a rate is available. Refresh rates in Currency & preferences.")
        }
        HealthKind.BACKUP -> when {
            item.ok -> Line("Backed up ${days(item.count)}", "Your history is safe in an encrypted backup.")
            item.count < 0 -> Line("Never backed up", "An encrypted backup protects your history if the phone is lost or reset.")
            else -> Line("Last backup ${days(item.count)}", "Back up again; a backup older than ${DataConfidence.STALE_BACKUP_DAYS} days misses a month of history.")
        }
    }

    fun level(level: Confidence): String = when (level) {
        Confidence.HIGH -> "Your data looks solid"
        Confidence.MEDIUM -> "Mostly reliable, a few things to fix"
        Confidence.LOW -> "Too thin for confident advice yet"
    }

    fun step(step: MonthlyClose.Step): Line = when (step.kind) {
        MonthlyClose.StepKind.REVIEW -> Line(
            "Review the month's transactions",
            if (step.done) "Every row is filed." else if (step.count == 1) "1 transaction still needs a category." else "${step.count} transactions still need a category.",
        )
        MonthlyClose.StepKind.RECONCILE -> Line(
            "Check your balances",
            if (step.done) "Every account matches what the bank reported." else
                if (step.count == 1) "1 account needs a look." else "${step.count} accounts need a look.",
        )
        MonthlyClose.StepKind.RECURRING -> Line(
            "Confirm bills and subscriptions",
            if (step.done) "Everything due this month is paid or confirmed." else
                "${step.count} still unpaid or not seen this month: mark it paid, match the charge, or dismiss it.",
        )
        MonthlyClose.StepKind.REPORT -> Line(
            "Read the monthly report",
            if (step.done) "Done." else "Where the money went, against the month before.",
        )
    }

    private fun days(d: Int): String = when (d) {
        0 -> "today"
        1 -> "yesterday"
        else -> "$d days ago"
    }
}

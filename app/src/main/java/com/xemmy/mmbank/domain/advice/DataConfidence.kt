package com.xemmy.mmbank.domain.advice

/**
 * Where an advice card sends the user. The UI maps each to a screen, so the domain stays free
 * of navigation types.
 */
enum class AdviceAction {
    REVIEW_TRANSACTIONS,
    CATEGORIES,
    UNASSIGNED_ACTIVITY,
    CAPTURE_SETTINGS,
    BACKUP,
    UPCOMING_PAYMENTS,
    ACCOUNTS,
    DEBT_PLANNER,
    GOALS,
    CREATE_EMERGENCY_GOAL,
    BUDGETS,
    PAY_LATER,
    MONEY_PROFILE,
    /** Activity's "payments recorded twice" cards. */
    DUPLICATES,
    BILLS,
    SUBSCRIPTIONS,
    INTEGRITY,
    MONTHLY_REPORT,
    MONTHLY_CLOSE,
    DATA_HEALTH,
    NONE,
}

enum class Confidence { HIGH, MEDIUM, LOW }

enum class FixKind {
    HISTORY,
    NO_INCOME,
    UNCATEGORISED,
    NO_ACCOUNT,
    CAPTURE,
    UNCLASSIFIED_KIND,
    UNCONVERTED,
    BACKUP,
}

/** One thing to fix to make the advice more reliable. [count] depends on the kind (see [DataConfidence]). */
data class DataFix(val kind: FixKind, val action: AdviceAction, val count: Int)

/**
 * How far the numbers behind the advice can be trusted, and what would improve them. Advice built
 * on two months of history, or on a ledger where a third of the spending is uncategorised, is
 * guessing; this says so instead of letting a confident-sounding card mislead.
 *
 * LOW: fewer than 2 complete months, no income in the window, or more than 25% of recent spending
 * uncategorised. MEDIUM: fewer than 3 months, more than 10% uncategorised, more than 20% of spending
 * in categories with no need/want kind, rows in no account, capture not healthy, or amounts that
 * could not be converted. Otherwise HIGH. A stale backup is advice, but never lowers the level.
 */
object DataConfidence {

    const val LOW_UNCATEGORISED = 0.25
    const val MEDIUM_UNCATEGORISED = 0.10
    const val MEDIUM_UNCLASSIFIED_KIND = 0.20
    const val STALE_BACKUP_DAYS = 30L

    data class Inputs(
        val monthsOfHistory: Int,
        val hasIncome: Boolean,
        /** Share (0..1) of the last 90 days' spending with no category (both stored forms of "Uncategorized"). */
        val uncategorisedShare: Double,
        /** Share (0..1) of spending in categories with no need/want kind. */
        val unclassifiedKindShare: Double,
        /** Rows that belong to no account. */
        val rowsNeedingAccount: Int,
        val captureHealthy: Boolean,
        /** Rows left out because their currency has no rate. */
        val unconvertedRows: Int,
        /** Days since the last encrypted backup; null = never backed up. */
        val daysSinceBackup: Long?,
    )

    data class Result(val level: Confidence, val fixes: List<DataFix>)

    fun evaluate(i: Inputs): Result {
        val fixes = buildList {
            if (i.monthsOfHistory < 3) add(DataFix(FixKind.HISTORY, AdviceAction.NONE, i.monthsOfHistory))
            if (!i.hasIncome) add(DataFix(FixKind.NO_INCOME, AdviceAction.UNASSIGNED_ACTIVITY, 0))
            if (i.uncategorisedShare > MEDIUM_UNCATEGORISED) {
                add(DataFix(FixKind.UNCATEGORISED, AdviceAction.REVIEW_TRANSACTIONS, percent(i.uncategorisedShare)))
            }
            if (i.rowsNeedingAccount > 0) {
                add(DataFix(FixKind.NO_ACCOUNT, AdviceAction.UNASSIGNED_ACTIVITY, i.rowsNeedingAccount))
            }
            if (!i.captureHealthy) add(DataFix(FixKind.CAPTURE, AdviceAction.CAPTURE_SETTINGS, 0))
            if (i.unclassifiedKindShare > MEDIUM_UNCLASSIFIED_KIND) {
                add(DataFix(FixKind.UNCLASSIFIED_KIND, AdviceAction.CATEGORIES, percent(i.unclassifiedKindShare)))
            }
            if (i.unconvertedRows > 0) add(DataFix(FixKind.UNCONVERTED, AdviceAction.NONE, i.unconvertedRows))
            val backupAge = i.daysSinceBackup
            if (backupAge == null || backupAge > STALE_BACKUP_DAYS) {
                add(DataFix(FixKind.BACKUP, AdviceAction.BACKUP, backupAge?.toInt() ?: -1))
            }
        }
        val low = i.monthsOfHistory < 2 || !i.hasIncome || i.uncategorisedShare > LOW_UNCATEGORISED
        val medium = i.monthsOfHistory < 3 ||
            i.uncategorisedShare > MEDIUM_UNCATEGORISED ||
            i.unclassifiedKindShare > MEDIUM_UNCLASSIFIED_KIND ||
            i.rowsNeedingAccount > 0 ||
            !i.captureHealthy ||
            i.unconvertedRows > 0
        val level = when {
            low -> Confidence.LOW
            medium -> Confidence.MEDIUM
            else -> Confidence.HIGH
        }
        return Result(level, fixes)
    }

    private fun percent(share: Double): Int = Math.round(share * 100.0).toInt()
}

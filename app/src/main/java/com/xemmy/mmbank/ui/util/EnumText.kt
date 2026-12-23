package com.xemmy.mmbank.ui.util

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import com.xemmy.mmbank.R
import com.xemmy.mmbank.domain.model.BillRecurrence
import com.xemmy.mmbank.domain.model.SubscriptionCadence
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource

/*
 * On-screen names of the ledger enums in the app language. The enums' own English labels stay
 * for export files, stored names and tests; screens use these. StringResourcesTest checks that
 * each English string still says what the enum's label says.
 */

@StringRes
fun kindLabelRes(kind: TransactionKind): Int = when (kind) {
    TransactionKind.SPEND -> R.string.kind_spend
    TransactionKind.INCOME -> R.string.kind_income
    TransactionKind.REFUND -> R.string.kind_refund
    TransactionKind.ATM -> R.string.kind_atm
    TransactionKind.TRANSFER -> R.string.kind_transfer
    TransactionKind.CARD_PAYMENT -> R.string.kind_card_payment
    TransactionKind.CASHBACK -> R.string.kind_cashback
    TransactionKind.ADJUSTMENT -> R.string.kind_adjustment
}

/** [kind]'s name on screen, e.g. "Card payment". */
@Composable
fun kindLabel(kind: TransactionKind): String = stringResource(kindLabelRes(kind))

@StringRes
fun sourceLabelRes(source: TransactionSource): Int = when (source) {
    TransactionSource.MANUAL -> R.string.source_manual
    TransactionSource.SMS -> R.string.source_sms
    TransactionSource.PUSH_NOTIFICATION -> R.string.source_push_notification
    TransactionSource.BINANCE_SYNC -> R.string.source_binance_sync
    TransactionSource.PASTED -> R.string.source_pasted
}

/** How often a bill comes back, e.g. "Monthly"; no recurrence is a one-off. */
@StringRes
fun recurrenceLabelRes(recurrence: BillRecurrence?): Int = when (recurrence) {
    null -> R.string.recurrence_one_off
    BillRecurrence.WEEKLY -> R.string.recurrence_weekly
    BillRecurrence.MONTHLY -> R.string.recurrence_monthly
    BillRecurrence.YEARLY -> R.string.recurrence_yearly
}

@StringRes
fun cadenceLabelRes(cadence: SubscriptionCadence): Int = when (cadence) {
    SubscriptionCadence.WEEKLY -> R.string.recurrence_weekly
    SubscriptionCadence.BIWEEKLY -> R.string.recurrence_biweekly
    SubscriptionCadence.MONTHLY -> R.string.recurrence_monthly
    SubscriptionCadence.QUARTERLY -> R.string.recurrence_quarterly
    SubscriptionCadence.SEMI_ANNUAL -> R.string.recurrence_semi_annual
    SubscriptionCadence.YEARLY -> R.string.recurrence_yearly
}

/** How often a subscription is charged, e.g. "Every 3 months". */
@Composable
fun cadenceLabel(cadence: SubscriptionCadence): String = stringResource(cadenceLabelRes(cadence))

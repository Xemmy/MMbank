package com.xemmy.mmbank.util

import android.content.Context
import com.xemmy.mmbank.R

/** Localised "due today / in 3d" wording for card payments (the English original is `CardPaymentReminders.whenText`). */
fun Context.cardDueWhen(daysUntilDue: Long): String = when {
    daysUntilDue < 0L -> getString(R.string.due_when_overdue, -daysUntilDue)
    daysUntilDue == 0L -> getString(R.string.due_when_today)
    daysUntilDue == 1L -> getString(R.string.due_when_tomorrow)
    else -> getString(R.string.due_when_in_days, daysUntilDue)
}

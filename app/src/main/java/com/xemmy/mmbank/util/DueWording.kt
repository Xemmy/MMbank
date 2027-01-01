package com.xemmy.mmbank.util

import android.content.Context
import com.xemmy.mmbank.domain.account.CardPaymentReminders
import com.xemmy.mmbank.ui.util.Say

/** "due today", "due in 3 days" for a card payment, in the app language. */
fun Context.cardDueWhen(daysUntilDue: Long): String = CardPaymentReminders.whenText(daysUntilDue, Say.of(this))

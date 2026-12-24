package com.xemmy.mmbank.util

import android.content.Context
import com.xemmy.mmbank.data.prefs.AppPreferences
import com.xemmy.mmbank.ui.util.asMoneyOrMask
import java.math.BigDecimal

/**
 * The amounts an alert names (0.203.4): masked while Hide balances is on. Every alert words its
 * figures with this, never with `asMoney`, so a new one can't forget (`AlertMoneyTest`).
 */
class AlertMoney(private val hidden: Boolean) {

    /** A figure in an alert's sentence. */
    fun of(amount: Double, currencyCode: String): String = amount.asMoneyOrMask(currencyCode, hidden)

    fun of(amount: BigDecimal, currencyCode: String): String = amount.asMoneyOrMask(currencyCode, hidden)

    /** Whether figures are masked, for a sentence that reads better without any. */
    val hides: Boolean get() = hidden

    companion object {
        /** Read when the alert is posted, like whether it is private (`AlertNotifications`). */
        fun now(context: Context): AlertMoney = AlertMoney(
            runCatching { AppPreferences(context.applicationContext).hideBalances }.getOrDefault(true),
        )
    }
}

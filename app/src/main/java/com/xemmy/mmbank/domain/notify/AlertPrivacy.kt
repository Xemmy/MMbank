package com.xemmy.mmbank.domain.notify

/**
 * Whether MMbank's alerts are kept off a secure lock screen (J2, 0.158.0).
 *
 * Private while App lock or Hide balances is on: the app keeps its figures behind the lock or
 * the eye toggle, and an alert naming the merchant and the amount would show them to anyone
 * holding the locked phone. Android shows an alert's short "public" version only when the phone
 * itself is set to hide sensitive content (most phones show everything by default), so a private
 * alert is posted as secret: it stays off the secure lock screen and appears in the notification
 * shade once the phone is unlocked. With both off, alerts behave as before.
 *
 * Privacy of the lock screen is one thing; the figures are another: while Hide balances is on no
 * alert names an amount at all, shade included (`util/AlertMoney`, 0.203.4).
 */
object AlertPrivacy {
    fun isPrivate(appLockEnabled: Boolean, hideBalances: Boolean): Boolean = appLockEnabled || hideBalances
}

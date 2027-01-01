package com.xemmy.mmbank.domain.paylater

import com.xemmy.mmbank.domain.ledger.CaptureAlertGate
import com.xemmy.mmbank.domain.model.TransactionSource

/**
 * How capture files Tabby's own two messages (0.203.7). Pure.
 *
 * - The **purchase** ("Your AED 936.00 purchase at Homely is confirmed") is the price of something
 *   paid for later: each payment counts when it is made, so the purchase stays in the list, counts as
 *   nothing and belongs to no account.
 * - A **payment** Tabby reports (its receipt) names no card. When the bank's message of the same charge
 *   arrives too, the payment takes that card; with no bank message it was paid from the Tabby balance,
 *   which is no account either.
 *
 * Neither ever takes the card the user once chose for "Tabby".
 */
object PayLaterCapture {

    enum class Message { PURCHASE, PAYMENT }

    /**
     * Which of Tabby's messages [body] is, or null for any other. [title] is a notification's heading:
     * the SMS app's copy of a Tabby text is posted under the SMS app's own package.
     */
    fun of(body: String?, sender: String?, title: String? = null): Message? {
        if (body == null) return null
        val fromTabby = PayLaterProviders.namesTabby(sender) || PayLaterProviders.namesTabby(title)
        if (fromTabby && PayLaterProviders.hasReceiptWording(body)) return Message.PAYMENT
        val shop = PayLaterProviders.splitPurchaseMerchant(body) ?: return null
        // A bank may word an ordinary card purchase the same way: only Tabby's own counts, and never
        // one that paid Tabby itself.
        if (PayLaterProviders.providerOf(shop, null, null) != null) return null
        return Message.PURCHASE.takeIf { fromTabby || PayLaterProviders.namesTabby(body) }
    }

    /**
     * Whether a purchase captured from [source] at [atMillis] still counts. A live one doesn't: its
     * payments do. One read later (pasted, or from an old inbox) counts until the user reviews the
     * split, because its payments may never have been captured.
     */
    fun purchaseCounts(source: TransactionSource, atMillis: Long, nowMillis: Long): Boolean =
        !CaptureAlertGate.isLiveAndFresh(source, atMillis, nowMillis)

    /** A bank's message of a card charge that paid Tabby, and not another copy of Tabby's own. */
    fun isBankCharge(merchant: String?, body: String, sender: String?, title: String?): Boolean =
        !PayLaterProviders.namesTabby(sender) && !PayLaterProviders.namesTabby(title) &&
            !PayLaterProviders.hasReceiptWording(body) && of(body, sender, title) == null &&
            PayLaterProviders.providerOf(merchant, body, sender) != null
}

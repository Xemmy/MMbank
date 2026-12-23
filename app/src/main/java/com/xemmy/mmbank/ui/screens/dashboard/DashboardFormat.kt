package com.xemmy.mmbank.ui.screens.dashboard

import com.xemmy.mmbank.ui.util.Say

import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.util.AMOUNT_MASK
import java.math.BigDecimal

/** Net worth headline: the mask when hidden, otherwise the amount, prefixed "≈ " when some balances lack a rate. */
internal fun netWorthDisplay(netWorth: Double, currency: String, approximate: Boolean, hidden: Boolean): String =
    if (hidden) AMOUNT_MASK else (if (approximate) "≈ " else "") + moneyLabel(netWorth, currency, hidden)

/** One short line under the net worth saying what the total leaves out; null when nothing is excluded. */
internal fun netWorthExclusionNote(cryptoExcluded: Boolean, creditCardExcluded: Boolean, say: Say = Say.English): String? = when {
    cryptoExcluded && creditCardExcluded -> say("home_net_worth_excludes_both", "Crypto and credit cards excluded · change in Settings")
    cryptoExcluded -> say("home_net_worth_excludes_crypto", "Crypto excluded · change in Settings")
    creditCardExcluded -> say("home_net_worth_excludes_cards", "Credit cards excluded · change in Settings")
    else -> null
}

/**
 * How a short payment row reads its amount: by the payment's own kind, so a transfer between your accounts is
 * neither income nor spending. A kind that contradicts the direction falls back to the direction's plain kind.
 */
internal fun homeRowKind(kind: TransactionKind, direction: TransactionDirection): TransactionKind =
    if (kind.fixedDirection == null || kind.fixedDirection == direction) kind else TransactionKind.defaultFor(direction)

/** The amount to show for that row: a correction takes its sign from the direction, everything else is a plain size. */
internal fun homeRowAmount(amount: BigDecimal, kind: TransactionKind, direction: TransactionDirection): Double =
    if (kind == TransactionKind.ADJUSTMENT && direction == TransactionDirection.DEBIT) -amount.abs().toDouble() else amount.toDouble()

/** A Binance USD value: the mask when hidden, an em dash when the asset has no USD price. */
internal fun usdValueLabel(valueUsd: BigDecimal?, hidden: Boolean): String =
    if (hidden) AMOUNT_MASK else valueUsd?.toDouble()?.let { moneyLabel(it, "USD", hidden) } ?: "—"

/** One entry per currency of money that sits in no account, e.g. "10.00 AED  5.00 USD". */
internal fun unassignedTotalsLabel(totals: Map<String, BigDecimal>, hidden: Boolean): String =
    totals.entries.joinToString("  ") { (code, total) -> moneyLabel(total, code, hidden) }

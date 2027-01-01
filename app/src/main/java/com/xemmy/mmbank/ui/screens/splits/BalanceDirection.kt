package com.xemmy.mmbank.ui.screens.splits

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import com.xemmy.mmbank.ui.designsystem.MoneySentenceText
import com.xemmy.mmbank.ui.designsystem.money
import com.xemmy.mmbank.ui.designsystem.withMoney
import com.xemmy.mmbank.ui.theme.MMTheme
import java.math.BigDecimal

/** Which way a split balance points: positive is owed to the user, negative is owed by them. */
enum class BalanceDirection { OWED, OWES, SETTLED }

fun balanceDirection(balance: BigDecimal): BalanceDirection = when {
    balance.signum() > 0 -> BalanceDirection.OWED
    balance.signum() < 0 -> BalanceDirection.OWES
    else -> BalanceDirection.SETTLED
}

/**
 * One-line balance sentence tinted by direction: [owed] or [owes] with the amount in its `moneySlot`,
 * or [settled] when nothing is owed. The amount honours hide-balances and draws the Dirham symbol.
 */
@Composable
fun BalanceSentence(
    balance: BigDecimal,
    currency: String,
    owed: String,
    owes: String,
    settled: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val colors = MMTheme.colors
    val direction = balanceDirection(balance)
    val color = when (direction) {
        BalanceDirection.OWED -> colors.accent
        BalanceDirection.OWES -> colors.danger
        BalanceDirection.SETTLED -> colors.textSecondary
    }
    if (direction == BalanceDirection.SETTLED) {
        Text(settled, style = style, color = color, modifier = modifier)
    } else {
        MoneySentenceText(
            withMoney(if (direction == BalanceDirection.OWED) owed else owes, money(balance.abs().toDouble(), currency)),
            modifier = modifier,
            style = style,
            color = color,
        )
    }
}

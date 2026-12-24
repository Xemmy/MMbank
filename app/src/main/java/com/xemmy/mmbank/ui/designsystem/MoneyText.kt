package com.xemmy.mmbank.ui.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.AmountText
import com.xemmy.mmbank.ui.motion.rememberCountUp
import com.xemmy.mmbank.ui.util.fractionDigitsFor
import com.xemmy.mmbank.ui.util.rememberSay
import kotlin.math.abs

/** The semantic colour for [tone] from the current theme (calm money colours, Improvement Plan §1.1). */
@Composable
fun moneyColor(tone: MoneyTone): Color = when (tone) {
    MoneyTone.IN -> MMTheme.colors.moneyIn
    MoneyTone.OUT -> MMTheme.colors.moneyOut
    MoneyTone.NEUTRAL -> MMTheme.colors.moneyNeutral
}

/**
 * The one way to show an amount: sign, Dirham glyph / currency code, tabular
 * figures, semantic colour by [kind], masking via [LocalHideBalances], and a
 * spoken description for TalkBack that never leaks a hidden figure.
 *
 * Renders through AmountText, so the AED glyph and code styling stay in one
 * place. [amount] is the magnitude; the sign comes from [kind].
 */
@Composable
fun MoneyText(
    amount: Double,
    currencyCode: String,
    kind: TransactionKind,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleMedium,
    hidden: Boolean = LocalHideBalances.current,
    /** Overrides the tone colour, e.g. for "owes" / "is owed" sentences. */
    color: Color? = null,
    /** Shrink to fit instead of truncating (stat tiles). */
    fitWidth: Boolean = false,
    /** Whole-unit / K-M-B display for tight tiles; TalkBack still reads the exact amount. */
    compact: Boolean = false,
    /** Count up to [amount] when it first shows or changes (Motion Full); TalkBack reads only the final amount. */
    countUp: Boolean = false,
    /** A balance, a price or a total, not a movement: read out as "101 dirhams", never "transferred 101 dirhams". */
    figure: Boolean = false,
) {
    val say = rememberSay()
    val description = if (figure) {
        val signed = if (moneySignFor(kind, amount) == MINUS) -abs(amount) else abs(amount)
        moneyFigureDescription(signed, currencyCode, hidden, say)
    } else {
        moneyContentDescription(amount, currencyCode, kind, hidden, say)
    }
    val shown = if (countUp) {
        rememberCountUp(amount, enabled = !hidden, fractionDigits = fractionDigitsFor(currencyCode)).value
    } else {
        amount
    }
    AmountText(
        display = if (compact) moneyDisplayStringCompact(shown, currencyCode, kind, hidden) else moneyDisplayString(shown, currencyCode, kind, hidden),
        color = color ?: moneyColor(moneyToneFor(kind)),
        modifier = modifier.semantics { contentDescription = description },
        style = style,
        fitWidth = fitWidth,
    )
}

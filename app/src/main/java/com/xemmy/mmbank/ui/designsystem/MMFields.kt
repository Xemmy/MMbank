package com.xemmy.mmbank.ui.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import com.xemmy.mmbank.R
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.util.fractionDigitsFor
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource

/**
 * Amount entry: decimal keypad, Next on the keyboard, live input filtering and
 * an inline error ("Enter an amount like 125.50"). The error is hidden for a
 * blank field until [showRequiredError] (set it after the first save attempt).
 */
@Composable
fun MoneyField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = stringResource(R.string.subscription_manual_ui_amount),
    currencyCode: String? = null,
    /** As many as [currencyCode] is written with, and at least cents: 1.250 is an amount in Kuwaiti dinars. */
    maxFractionDigits: Int = maxOf(2, currencyCode?.let(::fractionDigitsFor) ?: 2),
    required: Boolean = false,
    showRequiredError: Boolean = false,
    /** Whether 0 is an answer (a person who owes nothing) rather than a mistake. */
    allowZero: Boolean = false,
    /** Explains the field while nothing is wrong with it. */
    supporting: String? = null,
    imeAction: ImeAction = ImeAction.Next,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val error = if (value.isBlank() && !showRequiredError) {
        null
    } else {
        moneyFieldError(value, maxFractionDigits, required, allowZero, rememberSay())
    }
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(sanitizeMoneyInput(it)) },
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        suffix = if (currencyCode != null) {
            { Text(currencyCode) }
        } else {
            null
        },
        isError = error != null,
        supportingText = (error ?: supporting)?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
        keyboardActions = keyboardActions,
        shape = MaterialTheme.shapes.small,
    )
}

/**
 * A balance: like [MoneyField], but it can be below zero (a card or a loan). Many number pads have no
 * minus key, so the ± button changes the sign.
 */
@Composable
fun SignedMoneyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    currencyCode: String? = null,
    supporting: String? = null,
    isError: Boolean = false,
    imeAction: ImeAction = ImeAction.Next,
    colors: TextFieldColors = OutlinedTextFieldDefaults.colors(),
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(sanitizeSignedMoneyInput(it)) },
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        suffix = currencyCode?.let { { Text(it) } },
        trailingIcon = {
            val change = stringResource(R.string.cd_change_sign)
            TextButton(
                onClick = { onValueChange(flipSign(value)) },
                modifier = Modifier.semantics { contentDescription = change },
            ) { Text("±", style = MaterialTheme.typography.titleMedium) }
        },
        isError = isError,
        supportingText = supporting?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
        colors = colors,
        shape = MaterialTheme.shapes.small,
    )
}

/**
 * Which keyboard a field opens. A field for a number never opens the letters, nor the other way round,
 * and the key at the bottom right always does something: Next, or Done on a form's [last] field. Left
 * unset, that key is drawn but does nothing (DesignLintTest).
 */
object MMKeyboard {
    /** A name: a person, a category, a goal. */
    val Name = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next)

    /** A note or a phrase. */
    val Sentence = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)

    /** An amount, a rate or a percentage. */
    val Decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next)

    /** A count or a day of the month. */
    val Whole = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next)

    /** A currency code, an IBAN: capitals, and no "corrections". */
    val Code = KeyboardOptions(
        capitalization = KeyboardCapitalization.Characters,
        autoCorrectEnabled = false,
        imeAction = ImeAction.Next,
    )

    /** Text kept exactly as typed: a pattern, a phrase from a message, a model's name. */
    val Exact = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next)

    /** A web address. */
    val Address = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next)

    /** A password or a key: the keyboard neither suggests it nor learns it. */
    val Secret = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Next)
}

/** The last field of a form: the keyboard's key says Done and puts the keyboard away. */
fun KeyboardOptions.last(): KeyboardOptions = copy(imeAction = ImeAction.Done)

/**
 * Two short fields side by side, or one under the other where half the width would cut their labels:
 * on a narrow phone, or with large text.
 */
@Composable
fun MMFieldPair(
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    firstWeight: Float = 0.5f,
) {
    if (fitsSideBySide(LocalConfiguration.current.screenWidthDp, LocalDensity.current.fontScale)) {
        Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
            first(Modifier.weight(firstWeight))
            second(Modifier.weight(1f - firstWeight))
        }
    } else {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
            first(Modifier)
            second(Modifier)
        }
    }
}

/** Whether two things still have room next to each other on a screen this wide with text this large. */
internal fun fitsSideBySide(widthDp: Int, fontScale: Float): Boolean = widthDp / fontScale >= MIN_SIDE_BY_SIDE_DP

private const val MIN_SIDE_BY_SIDE_DP = 340f

/**
 * Search box: a clear button once there is text. The list below follows every letter, so the
 * keyboard's Search key only puts the keyboard away.
 */
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = stringResource(R.string.cd_search),
) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        placeholder = {
            Text(
                placeholder,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = if (value.isNotEmpty()) {
            {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_clear_search))
                }
            }
        } else {
            null
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        shape = MaterialTheme.shapes.small,
    )
}

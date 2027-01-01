package com.xemmy.mmbank.ui.screens.accounts

import androidx.annotation.StringRes
import androidx.compose.foundation.text.KeyboardOptions
import com.xemmy.mmbank.ui.components.ColourSwatches
import com.xemmy.mmbank.ui.components.categoryColor
import com.xemmy.mmbank.ui.designsystem.MMAlertDialog
import com.xemmy.mmbank.ui.designsystem.MMButtonRow
import com.xemmy.mmbank.ui.designsystem.MMCheckRow
import com.xemmy.mmbank.ui.designsystem.MMFieldPair
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.MMKeyboard
import com.xemmy.mmbank.ui.designsystem.SignedMoneyField
import com.xemmy.mmbank.ui.designsystem.sanitizeMoneyInput
import com.xemmy.mmbank.ui.screens.paylater.DatePickField
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.AmountInput
import com.xemmy.mmbank.util.Digits
import com.xemmy.mmbank.R
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.parser.BankDetailsParser
import com.xemmy.mmbank.ui.components.CurrencyField
import com.xemmy.mmbank.ui.theme.MMShapes
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountDialog(
    existing: Account,
    onDismiss: () -> Unit,
    onSave: (Account) -> Unit,
) {
    val isNew = existing.id == 0L
    var name by rememberSaveable { mutableStateOf(existing.name) }
    var type by rememberSaveable { mutableStateOf(existing.type) }
    var currency by rememberSaveable { mutableStateOf(existing.currencyCode) }
    var openingBalance by rememberSaveable { mutableStateOf(if (isNew && existing.openingBalance.signum() == 0) "" else AmountInput.fieldText(existing.openingBalance)) }
    var accountNumber by rememberSaveable { mutableStateOf(existing.accountNumber.orEmpty()) }
    var cardEndings by rememberSaveable { mutableStateOf(existing.cardEndings.orEmpty()) }
    var accentColor by rememberSaveable { mutableStateOf(existing.accentColor) }
    var bankName by rememberSaveable { mutableStateOf(existing.bankName.orEmpty()) }
    var accountTitle by rememberSaveable { mutableStateOf(existing.accountTitle.orEmpty()) }
    var iban by rememberSaveable { mutableStateOf(existing.iban.orEmpty()) }
    var swift by rememberSaveable { mutableStateOf(existing.swift.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(existing.notes.orEmpty()) }
    var creditLimit by rememberSaveable { mutableStateOf(existing.creditLimit?.let(AmountInput::fieldText).orEmpty()) }
    var statementDay by rememberSaveable { mutableStateOf(existing.statementCycleDay?.toString().orEmpty()) }
    var outstanding by rememberSaveable { mutableStateOf(existing.outstandingBalance?.let(AmountInput::fieldText).orEmpty()) }
    var nextInstallment by rememberSaveable { mutableStateOf(existing.nextInstallmentAmount?.let(AmountInput::fieldText).orEmpty()) }
    var dueDay by rememberSaveable { mutableStateOf(existing.dueDayOfMonth?.toString().orEmpty()) }
    var profitRate by rememberSaveable { mutableStateOf(existing.profitRatePa?.let { AmountInput.fieldText(BigDecimal.valueOf(it)) }.orEmpty()) }
    var maturity by rememberSaveable { mutableStateOf(existing.maturityDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }) }
    var loanNotes by rememberSaveable { mutableStateOf(existing.loanNotes.orEmpty()) }
    var fxTolerance by rememberSaveable { mutableStateOf(existing.fxTolerancePercent?.let { AmountInput.fieldText(BigDecimal.valueOf(it)) }.orEmpty()) }
    var typeMenuOpen by remember { mutableStateOf(false) }
    var showPaste by rememberSaveable { mutableStateOf(false) }
    var showCopy by remember { mutableStateOf(false) }

    val input = AccountFormInput(
        name = name, type = type, currency = currency, openingBalance = openingBalance,
        accountNumber = accountNumber, cardEndings = cardEndings, bankName = bankName,
        accountTitle = accountTitle, iban = iban, swift = swift, notes = notes,
        creditLimit = creditLimit, statementDay = statementDay, dueDay = dueDay,
        outstanding = outstanding, nextInstallment = nextInstallment, profitRate = profitRate,
        maturity = maturity?.toString().orEmpty(), loanNotes = loanNotes, fxTolerance = fxTolerance,
    )
    val say = rememberSay()
    val errors = AccountFormValidator.errors(input, say)
    // Name/currency only nag once something's been typed, so a fresh form
    // doesn't open covered in red.
    fun errorFor(field: AccountField, typed: String): String? = errors[field]?.takeIf { typed.isNotBlank() || field !in setOf(AccountField.NAME, AccountField.CURRENCY) }
    val valid = errors.isEmpty()

    // Live field list for "Copy details" — reflects whatever is currently
    // typed/pasted in this dialog, not just the last-saved account.
    val copyFields: List<Pair<String, String>> = buildList {
        if (name.isNotBlank()) add(stringResource(R.string.categories_and_people_name) to name)
        add(stringResource(R.string.accounts_type) to accountTypeLabel(type, say))
        if (currency.isNotBlank()) add(stringResource(R.string.subscription_manual_ui_currency) to currency)
        if (openingBalance.isNotBlank()) add(stringResource(R.string.accounts_opening_balance) to openingBalance)
        if (accountNumber.isNotBlank()) add(stringResource(R.string.accounts_account_card_number) to accountNumber)
        if (type.hasCards() && cardEndings.isNotBlank()) add(stringResource(R.string.accounts_other_card_numbers) to cardEndings)
        if (bankName.isNotBlank()) add(stringResource(R.string.accounts_bank_name) to bankName)
        if (accountTitle.isNotBlank()) add(stringResource(R.string.accounts_account_title) to accountTitle)
        if (iban.isNotBlank()) add(stringResource(R.string.accounts_iban) to iban)
        if (swift.isNotBlank()) add("SWIFT/BIC" to swift)
        if (type.isCreditCard()) {
            if (creditLimit.isNotBlank()) add(stringResource(R.string.accounts_credit_limit) to creditLimit)
            if (statementDay.isNotBlank()) add(stringResource(R.string.accounts_statement_day) to statementDay)
            if (dueDay.isNotBlank()) add(stringResource(R.string.accounts_payment_due_day) to dueDay)
        }
        if (type.isLoan()) {
            if (outstanding.isNotBlank()) add(stringResource(R.string.accounts_outstanding_balance) to outstanding)
            if (nextInstallment.isNotBlank()) add(stringResource(R.string.accounts_next_installment_amount) to nextInstallment)
            if (dueDay.isNotBlank()) add(stringResource(R.string.accounts_installment_due_day) to dueDay)
            if (profitRate.isNotBlank()) add(stringResource(R.string.accounts_profit_rate) to profitRate)
            maturity?.let { add(stringResource(R.string.accounts_maturity_date) to it.toString()) }
            if (loanNotes.isNotBlank()) add(stringResource(R.string.accounts_loan_notes) to loanNotes)
        }
    }

    MMAlertDialog(
        onDismissRequest = onDismiss,
        form = true,
        title = {
            Text(
                if (isNew) stringResource(R.string.accounts_new_account) else stringResource(R.string.integrity_edit_account),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MMButtonRow {
                    CompactActionButton(
                        label = stringResource(if (isNew) R.string.quick_add_account_sheet_paste_bank_details else R.string.accounts_paste),
                        icon = { Icon(Icons.Filled.ContentPaste, contentDescription = null, Modifier.size(16.dp)) },
                        onClick = { showPaste = true },
                    )
                    // A new account has nothing to copy yet.
                    if (!isNew) {
                        CompactActionButton(
                            label = stringResource(R.string.account_form_copy_details),
                            icon = { Icon(Icons.Filled.ContentCopy, contentDescription = null, Modifier.size(16.dp)) },
                            onClick = { showCopy = true },
                        )
                    }
                }

                EditorSectionHeader(stringResource(R.string.accounts_essentials))
                CompactField(
                    value = name,
                    onValueChange = { name = it },
                    label = stringResource(R.string.categories_and_people_name),
                    keyboard = MMKeyboard.Name,
                    error = errorFor(AccountField.NAME, name),
                )
                ExposedDropdownMenuBox(expanded = typeMenuOpen, onExpandedChange = { typeMenuOpen = it }) {
                    CompactField(
                        value = accountTypeLabel(type, say),
                        onValueChange = {},
                        label = stringResource(R.string.accounts_type),
                        readOnly = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeMenuOpen) },
                        modifier = Modifier.menuAnchor(),
                    )
                    ExposedDropdownMenu(expanded = typeMenuOpen, onDismissRequest = { typeMenuOpen = false }) {
                        AccountType.entries.forEach { entry ->
                            DropdownMenuItem(
                                text = { Text(accountTypeLabel(entry, say), style = MaterialTheme.typography.bodyMedium) },
                                onClick = {
                                    type = entry
                                    typeMenuOpen = false
                                },
                            )
                        }
                    }
                }
                SignedMoneyField(
                    value = openingBalance,
                    onValueChange = { openingBalance = it },
                    label = stringResource(R.string.accounts_opening_balance),
                    currencyCode = currency.trim().ifEmpty { null },
                    supporting = errorFor(AccountField.OPENING, openingBalance)
                        ?: if (type.isCreditCard() || type.isLoan()) stringResource(R.string.accounts_negative_what_you_owe) else null,
                    isError = errorFor(AccountField.OPENING, openingBalance) != null,
                )
                CurrencyField(currency, onPick = { currency = it }, named = true, error = errorFor(AccountField.CURRENCY, currency))

                if (type.isCreditCard()) {
                    EditorSectionHeader(stringResource(R.string.accounts_card))
                    AmountRow(creditLimit, { creditLimit = it }, R.string.accounts_credit_limit, currency, errorFor(AccountField.CREDIT_LIMIT, creditLimit), stringResource(R.string.accounts_shows_available_credit_and_how_much_you))
                    MMFieldPair(
                        first = { half -> DayField(statementDay, { statementDay = it }, R.string.accounts_statement_day, errorFor(AccountField.STATEMENT_DAY, statementDay), half) },
                        second = { half -> DayField(dueDay, { dueDay = it }, R.string.accounts_due_day, errorFor(AccountField.DUE_DAY, dueDay), half) },
                    )
                }

                if (type.isLoan()) {
                    EditorSectionHeader(stringResource(R.string.accounts_loan_financing))
                    AmountRow(outstanding, { outstanding = it }, R.string.accounts_outstanding, currency, errorFor(AccountField.OUTSTANDING, outstanding))
                    AmountRow(nextInstallment, { nextInstallment = it }, R.string.accounts_next_installment, currency, errorFor(AccountField.INSTALLMENT, nextInstallment))
                    DayField(dueDay, { dueDay = it }, R.string.accounts_due_day_1_31, errorFor(AccountField.DUE_DAY, dueDay))
                    CompactField(
                        value = profitRate,
                        onValueChange = { profitRate = sanitizeMoneyInput(it) },
                        label = stringResource(R.string.accounts_profit_rate_pa_label, "%"),
                        keyboard = MMKeyboard.Decimal,
                        error = errorFor(AccountField.PROFIT_RATE, profitRate),
                    )
                    DatePickField(
                        stringResource(R.string.accounts_maturity_date),
                        maturity,
                        onPick = { maturity = it },
                        opensAt = LocalDate.now().plusYears(1),
                        onClear = { maturity = null },
                    )
                    CompactField(
                        value = loanNotes,
                        onValueChange = { loanNotes = it },
                        label = stringResource(R.string.accounts_add_ons_early_settlement_notes),
                        keyboard = MMKeyboard.Sentence,
                        singleLine = false,
                    )
                }

                EditorSectionHeader(stringResource(R.string.accounts_matching))
                CompactField(
                    value = accountNumber,
                    onValueChange = { accountNumber = it },
                    label = if (type.isCreditCard()) stringResource(R.string.accounts_card_number_last_digits) else stringResource(R.string.accounts_account_number),
                    supporting = stringResource(R.string.accounts_bank_messages_quoting_it_are_filed_here),
                    keyboard = if (type.isCreditCard()) MMKeyboard.Whole else MMKeyboard.Code,
                )
                if (type.hasCards()) {
                    CompactField(
                        value = cardEndings,
                        onValueChange = { cardEndings = it },
                        label = if (type.isCreditCard()) stringResource(R.string.accounts_supplementary_card_numbers) else stringResource(R.string.accounts_debit_card_numbers),
                        supporting = stringResource(R.string.accounts_last_4_digits_comma_separated_e_g_4321_8),
                        keyboard = MMKeyboard.Code,
                    )
                }
                CompactField(
                    value = fxTolerance,
                    onValueChange = { fxTolerance = sanitizeMoneyInput(it) },
                    label = stringResource(R.string.accounts_fx_tolerance_label, "%"),
                    supporting = stringResource(R.string.accounts_fx_tolerance_about, "12%"),
                    keyboard = MMKeyboard.Decimal,
                    error = errorFor(AccountField.FX_TOLERANCE, fxTolerance),
                )

                EditorSectionHeader(stringResource(R.string.accounts_colour))
                ColourSwatches(
                    isSelected = { accentColor == categoryColor(it).toArgb() },
                    onSelect = { accentColor = categoryColor(it).toArgb() },
                    leading = {
                        MMFilterChip(
                            label = stringResource(R.string.pay_later_fields_none),
                            selected = accentColor == null,
                            onClick = { accentColor = null },
                        )
                    },
                )

                EditorSectionHeader(stringResource(R.string.accounts_bank_details))
                CompactField(bankName, { bankName = it }, stringResource(R.string.accounts_bank_name), keyboard = MMKeyboard.Name)
                CompactField(accountTitle, { accountTitle = it }, stringResource(R.string.accounts_account_title_holder), keyboard = MMKeyboard.Name)
                CompactField(iban, { iban = it }, stringResource(R.string.accounts_iban), keyboard = MMKeyboard.Code)
                CompactField(swift, { swift = it }, stringResource(R.string.accounts_swift_bic), keyboard = MMKeyboard.Code)
                CompactField(value = notes, onValueChange = { notes = it }, label = stringResource(R.string.accounts_notes), keyboard = MMKeyboard.Sentence, singleLine = false)
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = { onSave(AccountFormValidator.apply(existing, input).copy(accentColor = accentColor)) },
            ) { Text(stringResource(R.string.preferences_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )

    if (showPaste) {
        PasteDetailsDialog(
            onDismiss = { showPaste = false },
            onParsed = { d ->
                d.bankName?.let { bankName = it }
                d.accountTitle?.let { accountTitle = it }
                d.accountNumber?.let { accountNumber = it }
                d.iban?.let { iban = it }
                d.swift?.let { swift = it }
                d.currencyCode?.let { currency = it }
                if (name.isBlank()) name = d.bankName ?: name
                showPaste = false
            },
        )
    }

    if (showCopy) {
        CopyDetailsDialog(fields = copyFields, onDismiss = { showCopy = false })
    }
}

/** One line of the form that holds text; amounts are [AmountRow] and days of the month [DayField]. */
@Composable
private fun CompactField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    singleLine: Boolean = true,
    readOnly: Boolean = false,
    trailingIcon: @Composable (() -> Unit)? = null,
    keyboard: KeyboardOptions = MMKeyboard.Name,
    /** Shown in place of [supporting], in the error colour, when set. */
    error: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        isError = error != null,
        supportingText = (error ?: supporting)?.let { { Text(it) } },
        singleLine = singleLine,
        readOnly = readOnly,
        trailingIcon = trailingIcon,
        keyboardOptions = keyboard,
        shape = MMShapes.small,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun AmountRow(value: String, onChange: (String) -> Unit, @StringRes label: Int, currency: String, error: String?, supporting: String? = null) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(sanitizeMoneyInput(it)) },
        label = { Text(stringResource(label)) },
        suffix = { Text(currency) },
        isError = error != null,
        supportingText = (error ?: supporting)?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = MMKeyboard.Decimal,
        shape = MMShapes.small,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun DayField(value: String, onChange: (String) -> Unit, @StringRes label: Int, error: String?, modifier: Modifier = Modifier) {
    CompactField(
        value = value,
        onValueChange = { onChange(Digits.only(it).take(2)) },
        label = stringResource(label),
        modifier = modifier,
        keyboard = MMKeyboard.Whole,
        error = error,
    )
}

/** Small uppercase section label with a hairline rule, to group the form. */
@Composable
private fun EditorSectionHeader(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
    ) {
        Text(
            text.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(8.dp))
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** Low-height tonal button so the paste/copy row doesn't dominate the dialog. */
@Composable
private fun CompactActionButton(
    label: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    FilledTonalButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        icon()
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
internal fun PasteDetailsDialog(
    onDismiss: () -> Unit,
    onParsed: (com.xemmy.mmbank.domain.model.ParsedBankDetails) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    MMAlertDialog(
        onDismissRequest = onDismiss,
        form = true,
        title = { Text(stringResource(R.string.quick_add_account_sheet_paste_bank_details), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    // Fictional example values — never real account details.
                    stringResource(R.string.accounts_paste_a_block_like_nbank_name_adib_nacco),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.account_form_pasted_text)) },
                    shape = MMShapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank(),
                onClick = { onParsed(BankDetailsParser.parse(text)) },
            ) { Text(stringResource(R.string.account_form_fill_fields)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

@Composable
private fun CopyDetailsDialog(
    fields: List<Pair<String, String>>,
    onDismiss: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    // Default: everything checked, so "copy all" is the zero-tap path;
    // unchecking individual rows is how you copy just a subset.
    val checked = remember(fields) {
        mutableStateMapOf<String, Boolean>().apply { fields.forEach { (label, _) -> put(label, true) } }
    }
    val allChecked = fields.isNotEmpty() && fields.all { checked[it.first] == true }

    MMAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.account_form_copy_details), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MMCheckRow(
                    stringResource(R.string.account_form_select_all),
                    checked = allChecked,
                    onCheckedChange = { v -> fields.forEach { (label, _) -> checked[label] = v } },
                )
                HorizontalDivider()
                fields.forEach { (label, value) ->
                    MMCheckRow(value, checked = checked[label] ?: false, onCheckedChange = { checked[label] = it }, supporting = label)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = fields.any { checked[it.first] == true },
                onClick = {
                    val text = fields.filter { checked[it.first] == true }
                        .joinToString("\n") { (label, value) -> "$label: $value" }
                    clipboard.setText(AnnotatedString(text))
                    onDismiss()
                },
            ) { Text(stringResource(R.string.account_form_copy)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

package com.xemmy.mmbank.ui.screens.accounts

import com.xemmy.mmbank.ui.designsystem.MMAlertDialog
import com.xemmy.mmbank.ui.designsystem.MMButtonRow
import com.xemmy.mmbank.ui.designsystem.MMKeyboard
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.designsystem.MoneyField
import com.xemmy.mmbank.ui.designsystem.SignedMoneyField
import com.xemmy.mmbank.ui.designsystem.last
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.Digits
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.domain.account.AccountUpsertResolver
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.designsystem.sanitizeMoneyInput
import com.xemmy.mmbank.ui.theme.MMTheme
import java.math.BigDecimal

/**
 * The short way to add anything that holds money: a type, a name, today's
 * balance and, if you have it, the last digits. Adding something that already
 * exists never makes a copy -- [plan] finds it and the prompt offers to update
 * it instead (see [QuickAddPlanner]). "More details" hands whatever is typed to
 * the full form.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickAddAccountDialog(
    defaultCurrency: String,
    hidden: Boolean,
    plan: (QuickAddInput) -> QuickAddPlan,
    onCreate: (Account) -> Unit,
    onUpdate: (QuickAddPlan.Update, updateBalance: Boolean) -> Unit,
    planUpdateOf: (QuickAddPlan.Choose, Account, BigDecimal?) -> QuickAddPlan.Update,
    onMoreDetails: (Account) -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember { mutableStateOf(QuickAddInput(currency = defaultCurrency)) }
    var showErrors by remember { mutableStateOf(false) }
    var showPaste by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<QuickAddPlan?>(null) }
    val say = rememberSay()
    val errors = AccountFormValidator.errors(AccountFormInput(input.name, input.type, input.currency, input.balance), say)

    MMAlertDialog(
        onDismissRequest = onDismiss,
        form = true,
        title = { Text(stringResource(R.string.quick_add_account_sheet_add_an_account)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.accounts_add_it_again_later_and_it_updates_what_y),
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    com.xemmy.mmbank.domain.model.AccountType.entries.forEach { type ->
                        MMFilterChip(
                            label = accountTypeLabel(type, say),
                            selected = type == input.type,
                            onClick = {
                                // What is owed has no minus, so one typed for a balance goes.
                                val typed = if (type.isOwed()) sanitizeMoneyInput(input.balance) else input.balance
                                input = input.copy(type = type, balance = typed)
                            },
                        )
                    }
                }
                OutlinedTextField(
                    value = input.name,
                    onValueChange = { input = input.copy(name = it) },
                    label = { Text(stringResource(R.string.categories_and_people_name)) },
                    isError = showErrors && errors.containsKey(AccountField.NAME),
                    supportingText = (if (showErrors) errors[AccountField.NAME] else null)?.let { { Text(it) } },
                    singleLine = true,
                    keyboardOptions = MMKeyboard.Name,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (input.type.isOwed()) {
                    MoneyField(
                        value = input.balance,
                        onValueChange = { input = input.copy(balance = it) },
                        label = stringResource(R.string.accounts_quick_owed),
                        currencyCode = input.currency.trim().ifEmpty { null },
                        allowZero = true,
                        supporting = stringResource(R.string.accounts_quick_owed_about),
                    )
                } else {
                    SignedMoneyField(
                        value = input.balance,
                        onValueChange = { input = input.copy(balance = it) },
                        label = stringResource(R.string.quick_add_account_sheet_current_balance),
                        currencyCode = input.currency.trim().ifEmpty { null },
                        supporting = stringResource(R.string.accounts_what_it_shows_right_now),
                        isError = showErrors && errors.containsKey(AccountField.OPENING),
                    )
                }
                OutlinedTextField(
                    value = input.currency,
                    onValueChange = { input = input.copy(currency = it.uppercase().take(3)) },
                    label = { Text(stringResource(R.string.subscription_manual_ui_currency)) },
                    isError = showErrors && errors.containsKey(AccountField.CURRENCY),
                    supportingText = (if (showErrors) errors[AccountField.CURRENCY] else null)?.let { { Text(it) } },
                    singleLine = true,
                    keyboardOptions = MMKeyboard.Code,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = input.lastDigits,
                    onValueChange = { input = input.copy(lastDigits = Digits.only(it).take(24)) },
                    label = { Text(stringResource(R.string.quick_add_account_sheet_last_digits_optional)) },
                    supportingText = { Text(stringResource(R.string.quick_add_account_sheet_lets_the_app_recognise_it)) },
                    singleLine = true,
                    keyboardOptions = MMKeyboard.Whole.last(),
                    modifier = Modifier.fillMaxWidth(),
                )
                MMButtonRow {
                    MMOutlinedButton(onClick = { showPaste = true }) { Text(stringResource(R.string.quick_add_account_sheet_paste_bank_details)) }
                    MMOutlinedButton(onClick = { onMoreDetails(QuickAddPlanner.draftForFullForm(input, defaultCurrency)) }) {
                        Text(stringResource(R.string.quick_add_account_sheet_more_details))
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
        confirmButton = {
            TextButton(
                onClick = {
                    when (val result = plan(input)) {
                        is QuickAddPlan.Invalid -> showErrors = true
                        is QuickAddPlan.Create -> {
                            onCreate(result.account)
                            onDismiss()
                        }
                        else -> pending = result
                    }
                },
            ) { Text(stringResource(R.string.preferences_save)) }
        },
    )

    if (showPaste) {
        PasteDetailsDialog(
            onDismiss = { showPaste = false },
            onParsed = { d ->
                input = input.copy(
                    bankName = d.bankName ?: input.bankName,
                    accountTitle = d.accountTitle ?: input.accountTitle,
                    accountNumber = d.accountNumber ?: input.accountNumber,
                    iban = d.iban ?: input.iban,
                    swift = d.swift ?: input.swift,
                    currency = d.currencyCode ?: input.currency,
                    name = input.name.ifBlank { d.bankName.orEmpty() },
                )
                showPaste = false
            },
        )
    }

    when (val p = pending) {
        is QuickAddPlan.Update -> UpdatePrompt(
            plan = p,
            hidden = hidden,
            onUpdate = {
                onUpdate(p, true)
                pending = null
                onDismiss()
            },
            onCreateSeparate = {
                onCreate(p.draft)
                pending = null
                onDismiss()
            },
            onCancel = { pending = null },
        )
        is QuickAddPlan.Choose -> DuplicateAccountDialog(
            title = stringResource(R.string.accounts_which_one_is_it),
            lines = listOf(stringResource(R.string.accounts_several_accounts_match_the_you_typed, p.matchedOn.label(rememberSay()))),
            actions = p.accounts.map { account ->
                DuplicateAction(stringResource(R.string.accounts_update, account.name), primary = true) {
                    onUpdate(planUpdateOf(p, account, QuickAddPlanner.entered(input)), true)
                    pending = null
                    onDismiss()
                }
            } + DuplicateAction(stringResource(R.string.accounts_none_of_these_create_new)) {
                onCreate(p.draft)
                pending = null
                onDismiss()
            },
            onCancel = { pending = null },
        )
        else -> Unit
    }
}

@Composable
private fun UpdatePrompt(
    plan: QuickAddPlan.Update,
    hidden: Boolean,
    onUpdate: () -> Unit,
    onCreateSeparate: () -> Unit,
    onCancel: () -> Unit,
) {
    val account = plan.existing
    val weak = plan.strength == AccountUpsertResolver.Strength.WEAK
    DuplicateAccountDialog(
        title = if (weak) stringResource(R.string.accounts_same_as, account.name) else stringResource(R.string.accounts_you_already_have, account.name),
        lines = QuickAddPlanner.summary(plan, rememberSay()) { moneyLabel(it, account.currencyCode, hidden) },
        actions = buildList {
            add(DuplicateAction(QuickAddPlanner.primaryLabel(plan, rememberSay()), primary = true, onClick = onUpdate))
            if (weak) add(DuplicateAction(stringResource(R.string.accounts_no_create_a_separate_one), onClick = onCreateSeparate))
        },
        onCancel = onCancel,
    )
}

internal data class DuplicateAction(val label: String, val primary: Boolean = false, val onClick: () -> Unit)

/** "That already exists" prompt shared by quick add and the full form: a message, a stack of choices, Cancel. */
@Composable
internal fun DuplicateAccountDialog(
    title: String,
    lines: List<String>,
    actions: List<DuplicateAction>,
    onCancel: () -> Unit,
) {
    MMAlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                lines.forEach {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MMTheme.colors.textSecondary)
                }
                actions.forEach { action ->
                    if (action.primary) {
                        FilledTonalButton(onClick = action.onClick, modifier = Modifier.fillMaxWidth()) { Text(action.label) }
                    } else {
                        MMOutlinedButton(onClick = action.onClick, modifier = Modifier.fillMaxWidth()) { Text(action.label) }
                    }
                }
                TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.backup_diagnostics_cancel)) }
            }
        },
        confirmButton = {},
    )
}

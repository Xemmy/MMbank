package com.xemmy.mmbank.ui.screens.accounts

import androidx.compose.ui.text.input.ImeAction
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.domain.account.UnknownAccountSuggestions
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.ReportedBalanceKind
import com.xemmy.mmbank.ui.designsystem.MMAlertDialog
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.MMKeyboard
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.designsystem.MoneyField
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource
import java.math.BigDecimal

/**
 * "5 messages from card ••4543 -- add it?" for an ending that matches none of
 * the user's accounts. Two ways out, both of which file the messages away.
 */
@Composable
internal fun UnknownAccountSuggestionCard(
    suggestion: UnknownAccountSuggestions.Suggestion,
    hidden: Boolean,
    onAddNew: () -> Unit,
    onLinkExisting: () -> Unit,
) {
    MMCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                suggestion.label(rememberSay()).let { what ->
                    pluralStringResource(R.plurals.accounts_messages_from, suggestion.count, suggestion.count, what)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MMTheme.colors.textPrimary,
            )
            val sender = suggestion.senders.firstOrNull()
            Text(
                joinText(listOfNotNull(stringResource(R.string.accounts_not_matched_to_any), sender, suggestion.currencyCode)),
                style = MaterialTheme.typography.bodySmall,
                color = MMTheme.colors.textSecondary,
            )
            suggestion.latestReportedBalance?.let { printed ->
                val what = if (suggestion.latestReportedKind == ReportedBalanceKind.AVAILABLE_CREDIT) stringResource(R.string.accounts_available_credit) else stringResource(R.string.accounts_balance)
                Text(
                    stringResource(R.string.accounts_bank_last_printed, what, moneyLabel(printed, suggestion.currencyCode, hidden)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
            }
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAddNew) { Text(stringResource(R.string.unknown_account_suggestion_card_add_it)) }
                MMOutlinedButton(onClick = onLinkExisting) { Text(stringResource(R.string.unknown_account_suggestion_card_it_s_an_account_i)) }
            }
        }
    }
}

/** Names the new account; the opening balance is worked out so it starts matching the bank. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun AddFromSuggestionDialog(
    suggestion: UnknownAccountSuggestions.Suggestion,
    onDismiss: () -> Unit,
    onConfirm: (name: String, type: AccountType, creditLimit: BigDecimal?) -> Unit,
) {
    var type by rememberSaveable { mutableStateOf(suggestion.suggestedType) }
    var name by rememberSaveable { mutableStateOf(suggestion.suggestedName()) }
    var limit by rememberSaveable { mutableStateOf("") }
    val creditLimit = parseMoneyInput(limit)?.takeIf { it.signum() > 0 }
    val isCard = type == AccountType.CREDIT_CARD
    MMAlertDialog(
        onDismissRequest = onDismiss,
        form = true,
        title = { Text(stringResource(R.string.unknown_account_suggestion_card_add, suggestion.label(rememberSay()))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(AccountType.CHECKING, AccountType.SAVINGS, AccountType.CREDIT_CARD).forEach { entry ->
                        MMFilterChip(selected = type == entry, onClick = { type = entry }, label = accountTypeLabel(entry, rememberSay()))
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.categories_and_people_name)) },
                    singleLine = true,
                    keyboardOptions = MMKeyboard.Name,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (isCard) {
                    MoneyField(
                        value = limit,
                        onValueChange = { limit = it },
                        label = stringResource(R.string.accounts_credit_limit),
                        currencyCode = suggestion.currencyCode,
                        supporting = stringResource(R.string.accounts_limit_starts_matching),
                        imeAction = ImeAction.Done,
                    )
                }
                Text(
                    if (suggestion.count == 1) stringResource(R.string.accounts_the_message_will_be_filed)
                    else stringResource(R.string.accounts_the_messages_will_be_filed, suggestion.count),
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && (!isCard || limit.isBlank() || creditLimit != null),
                onClick = { onConfirm(name.trim(), type, if (isCard) creditLimit else null) },
            ) { Text(stringResource(R.string.categories_and_people_add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

/** Picks which existing account the ending belongs to; only accounts in the same currency are offered. */
@Composable
internal fun LinkToExistingDialog(
    suggestion: UnknownAccountSuggestions.Suggestion,
    accounts: List<Account>,
    onDismiss: () -> Unit,
    onPick: (Account) -> Unit,
) {
    val candidates = accounts.filter { it.currencyCode.equals(suggestion.currencyCode, ignoreCase = true) }
    MMAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.unknown_account_suggestion_card_which_account_is, suggestion.label(rememberSay()))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (candidates.isEmpty()) {
                    Text(
                        stringResource(R.string.accounts_you_have_no_account_to_add_it_to_add_it, suggestion.currencyCode),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Text(
                        stringResource(R.string.accounts_the_ending_is_remembered_on_it_so_future, suggestion.digits),
                        style = MaterialTheme.typography.bodySmall,
                        color = MMTheme.colors.textSecondary,
                    )
                    candidates.forEach { account ->
                        MMOutlinedButton(onClick = { onPick(account) }, modifier = Modifier.fillMaxWidth()) {
                            Text(account.name)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

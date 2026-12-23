package com.xemmy.mmbank.ui.screens.settings

import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.designsystem.sanitizeMoneyInput
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.util.stringResource

// ---------------------------------------------------------------------------
// Subpage: Preferences (currency, default person, Forex)
// ---------------------------------------------------------------------------

@Composable
fun PreferencesSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    SettingsSubpage(title = "Preferences", onBack = onBack) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = viewModel.defaultCurrency,
                onValueChange = { viewModel.defaultCurrency = it.uppercase().take(3) },
                label = { Text(stringResource(R.string.preferences_default_currency)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = viewModel::saveDefaultCurrency) { Text(stringResource(R.string.preferences_save)) }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = viewModel.monthlySpendBudgetInput,
                onValueChange = { viewModel.monthlySpendBudgetInput = sanitizeMoneyInput(it) },
                label = { Text(stringResource(R.string.preferences_monthly_spend_budget)) },
                supportingText = { Text(stringResource(R.string.preferences_drives_the_activity_tab_s)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            Button(onClick = viewModel::saveMonthlySpendBudget) { Text(stringResource(R.string.preferences_save)) }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = viewModel.defaultPerson,
                onValueChange = { viewModel.defaultPerson = it },
                label = { Text(stringResource(R.string.preferences_default_person_for_new_transactions)) },
                supportingText = { Text(stringResource(R.string.preferences_leave_empty_for_unassigned_change)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = viewModel::saveDefaultPerson) { Text(stringResource(R.string.preferences_save)) }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.preferences_carry_unspent_budget_forward), style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Envelope budgets: what a category's monthly cap didn't use is added to next month's cap " +
                        "(up to 6 months back). Overspending never carries over.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = viewModel.budgetRollover,
                onCheckedChange = viewModel::updateBudgetRollover,
            )
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.preferences_hide_zero_value_coins_tokens), style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Dust and unpriced crypto holdings are left off the Dashboard. Turn off to show every holding.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = viewModel.hideZeroBalances,
                onCheckedChange = viewModel::updateHideZeroBalances,
            )
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.preferences_hide_crypto_balance), style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Removes the Crypto (Binance) section from the Dashboard entirely.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = viewModel.hideCryptoBalance,
                onCheckedChange = viewModel::updateHideCryptoBalance,
            )
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.preferences_exclude_crypto_from_total_balance), style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Net worth on the Dashboard and Insights won't count crypto's value. " +
                        "Independent of the toggle above — crypto can stay visible while excluded, or vice versa.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = viewModel.excludeCryptoFromTotal,
                onCheckedChange = viewModel::updateExcludeCryptoFromTotal,
            )
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.preferences_hide_credit_card_balance), style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Removes credit card accounts from the Dashboard's Accounts list entirely.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = viewModel.hideCreditCardBalance,
                onCheckedChange = viewModel::updateHideCreditCardBalance,
            )
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.preferences_exclude_credit_card_from_total), style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Net worth on the Dashboard and Insights won't count credit card balances. " +
                        "Independent of the toggle above — credit cards can stay visible while excluded, or vice versa.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = viewModel.excludeCreditCardFromTotal,
                onCheckedChange = viewModel::updateExcludeCreditCardFromTotal,
            )
        }

        MMOutlinedButton(onClick = viewModel::refreshRates, enabled = !viewModel.busy) {
            Text(stringResource(R.string.preferences_refresh_forex_rates_now))
        }

        viewModel.statusMessage?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary)
        }
    }
}

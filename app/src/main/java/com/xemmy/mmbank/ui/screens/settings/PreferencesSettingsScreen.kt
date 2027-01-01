package com.xemmy.mmbank.ui.screens.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.R
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.components.CurrencyField
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.designsystem.sanitizeMoneyInput
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.stringResource

/** Settings > Currency & preferences: currency and rates, the budget, the default person, what Home shows. */
@Composable
fun PreferencesSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    SettingsSubpage(
        SettingsEntry.PREFERENCES,
        onBack = onBack,
        message = viewModel.statusMessage,
        onMessageShown = viewModel::clearStatus,
    ) {
        SettingsSection(stringResource(R.string.settings_prefs_currency)) {
            val currency by viewModel.defaultCurrency.collectAsStateWithLifecycle()
            val ratesFetchedAt by viewModel.ratesFetchedAt.collectAsStateWithLifecycle()
            val dates = rememberDateText()
            CurrencyField(
                code = currency,
                onPick = viewModel::chooseDefaultCurrency,
                label = stringResource(R.string.preferences_default_currency),
                named = true,
                moneyOnly = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Text(
                ratesFetchedAt?.let { stringResource(R.string.settings_prefs_rates_from, dates.shortDateTime(it)) }
                    ?: stringResource(R.string.settings_prefs_rates_none),
                style = MaterialTheme.typography.bodySmall,
                color = MMTheme.colors.textSecondary,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            MMOutlinedButton(
                onClick = viewModel::refreshRates,
                enabled = !viewModel.busy,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            ) { Text(stringResource(R.string.settings_prefs_rates_update)) }
        }

        SettingsSection(stringResource(R.string.settings_prefs_budget)) {
            PreferenceField(
                value = viewModel.monthlySpendBudgetInput,
                onValueChange = { viewModel.monthlySpendBudgetInput = sanitizeMoneyInput(it) },
                label = stringResource(R.string.preferences_monthly_spend_budget),
                about = stringResource(R.string.settings_prefs_budget_about),
                changed = viewModel.monthlySpendBudgetInput != viewModel.savedBudgetInput,
                onSave = viewModel::saveMonthlySpendBudget,
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            )
            SettingsSwitchRow(
                title = stringResource(R.string.preferences_carry_unspent_budget_forward),
                description = stringResource(R.string.settings_prefs_carry_about),
                checked = viewModel.budgetRollover,
                onCheckedChange = viewModel::updateBudgetRollover,
            )
        }

        SettingsSection(stringResource(R.string.settings_prefs_person)) {
            PreferenceField(
                value = viewModel.defaultPerson,
                onValueChange = { viewModel.defaultPerson = it },
                label = stringResource(R.string.settings_prefs_person_label),
                about = stringResource(R.string.settings_prefs_person_about),
                changed = viewModel.defaultPerson.trim() != viewModel.savedPerson,
                onSave = viewModel::saveDefaultPerson,
                keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            )
        }

        SettingsSection(stringResource(R.string.settings_prefs_home)) {
            SettingsSwitchRow(
                title = stringResource(R.string.settings_prefs_hide_cards),
                description = null,
                checked = viewModel.hideCreditCardBalance,
                onCheckedChange = viewModel::updateHideCreditCardBalance,
            )
            SettingsSwitchRow(
                title = stringResource(R.string.settings_prefs_hide_crypto),
                description = null,
                checked = viewModel.hideCryptoBalance,
                onCheckedChange = viewModel::updateHideCryptoBalance,
            )
            SettingsSwitchRow(
                title = stringResource(R.string.settings_prefs_hide_zero),
                description = stringResource(R.string.settings_prefs_hide_zero_about),
                checked = viewModel.hideZeroBalances,
                onCheckedChange = viewModel::updateHideZeroBalances,
            )
        }

        SettingsSection(stringResource(R.string.insights_net_worth)) {
            SettingsSwitchRow(
                title = stringResource(R.string.settings_prefs_leave_out_cards),
                description = stringResource(R.string.settings_prefs_leave_out_cards_about),
                checked = viewModel.excludeCreditCardFromTotal,
                onCheckedChange = viewModel::updateExcludeCreditCardFromTotal,
            )
            SettingsSwitchRow(
                title = stringResource(R.string.settings_prefs_leave_out_crypto),
                description = null,
                checked = viewModel.excludeCryptoFromTotal,
                onCheckedChange = viewModel::updateExcludeCryptoFromTotal,
            )
        }
    }
}

/** A typed setting: Save appears inside the field only while it says something new, and the keyboard's Done saves too. */
@Composable
private fun PreferenceField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    about: String,
    changed: Boolean,
    onSave: () -> Unit,
    keyboard: KeyboardOptions,
) {
    val focus = LocalFocusManager.current
    fun save() {
        focus.clearFocus()
        if (changed) onSave()
    }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        supportingText = { Text(about) },
        singleLine = true,
        keyboardOptions = keyboard,
        keyboardActions = KeyboardActions(onDone = { save() }),
        trailingIcon = if (changed) {
            { TextButton(onClick = { save() }) { Text(stringResource(R.string.preferences_save)) } }
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

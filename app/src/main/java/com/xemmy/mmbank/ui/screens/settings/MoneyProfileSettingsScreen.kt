package com.xemmy.mmbank.ui.screens.settings

import com.xemmy.mmbank.ui.designsystem.MMKeyboard
import com.xemmy.mmbank.ui.designsystem.last
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.Digits
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.advice.AdviceProfile
import com.xemmy.mmbank.domain.advice.Household
import com.xemmy.mmbank.domain.advice.IncomeType
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.screens.advice.AdviceViewModel
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme
import kotlinx.coroutines.flow.StateFlow

/** The optional answers the Money coach cannot read from bank messages, and the payday. */
class MoneyProfileViewModel(private val container: AppContainer) : ViewModel() {
    val profile: StateFlow<AdviceProfile> = container.adviceProfile
    val payday: StateFlow<Int> = container.paydayOfMonth

    fun update(profile: AdviceProfile) = container.setAdviceProfile(profile)

    fun setPayday(day: Int) = container.setPaydayOfMonth(day)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoneyProfileSettingsScreen(
    onBack: () -> Unit,
    onOpenCoach: () -> Unit = {},
    viewModel: MoneyProfileViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val payday by viewModel.payday.collectAsStateWithLifecycle()
    val adviceViewModel: AdviceViewModel = viewModel(factory = AppViewModelProvider.Factory)
    val advice by adviceViewModel.uiState.collectAsStateWithLifecycle()
    val hidden by adviceViewModel.hideBalances.collectAsStateWithLifecycle()
    var paydayText by rememberSaveable { mutableStateOf(if (payday in 1..31) payday.toString() else "") }
    val colors = MMTheme.colors

    MMScaffold(title = SettingsEntry.MONEY_PROFILE.title(rememberSay()), onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(MMSpacing.gutter),
            verticalArrangement = Arrangement.spacedBy(MMSpacing.md),
        ) {
            Text(
                stringResource(R.string.money_profile_about),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )

            // What the answers change, live, so setting them is never a silent action.
            MMCard {
                Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                    Text(stringResource(R.string.money_profile_what_this_changes), style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                    val need = advice.baselines?.medianNeed ?: 0.0
                    val target = profile.targetAmount(need)
                    Text(
                        if (target != null) {
                            pluralStringResource(
                                R.plurals.money_profile_target_known,
                                profile.targetMonths(),
                                profile.targetMonths().toString(),
                                moneyLabel(target, advice.currency, hidden),
                                moneyLabel(need, advice.currency, hidden),
                            )
                        } else {
                            pluralStringResource(R.plurals.money_profile_target_unknown, profile.targetMonths(), profile.targetMonths().toString())
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                    )
                    Text(
                        if (payday in 1..31) {
                            stringResource(R.string.money_profile_payday_set, payday.toString())
                        } else {
                            stringResource(R.string.money_profile_payday_auto)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                    )
                    Button(
                        onClick = onOpenCoach,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                    ) { Text(stringResource(R.string.money_profile_open_money_coach)) }
                }
            }

            Question(stringResource(R.string.money_profile_household)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                    MMFilterChip(stringResource(R.string.money_profile_solo), profile.household == Household.SOLO, {
                        viewModel.update(profile.copy(household = if (profile.household == Household.SOLO) null else Household.SOLO))
                    })
                    MMFilterChip(stringResource(R.string.money_profile_dependents), profile.household == Household.DEPENDENTS, {
                        viewModel.update(profile.copy(household = if (profile.household == Household.DEPENDENTS) null else Household.DEPENDENTS))
                    })
                }
            }

            Question(stringResource(R.string.money_profile_visa)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                    MMFilterChip(stringResource(R.string.money_profile_yes), profile.visaTiedToJob == true, {
                        viewModel.update(profile.copy(visaTiedToJob = if (profile.visaTiedToJob == true) null else true))
                    })
                    MMFilterChip(stringResource(R.string.money_profile_no), profile.visaTiedToJob == false, {
                        viewModel.update(profile.copy(visaTiedToJob = if (profile.visaTiedToJob == false) null else false))
                    })
                }
                Hint(stringResource(R.string.money_profile_visa_hint))
            }

            Question(stringResource(R.string.money_profile_income)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                    MMFilterChip(stringResource(R.string.money_profile_fixed), profile.incomeType == IncomeType.FIXED, {
                        viewModel.update(profile.copy(incomeType = if (profile.incomeType == IncomeType.FIXED) null else IncomeType.FIXED))
                    })
                    MMFilterChip(stringResource(R.string.money_profile_varies), profile.incomeType == IncomeType.VARIABLE, {
                        viewModel.update(profile.copy(incomeType = if (profile.incomeType == IncomeType.VARIABLE) null else IncomeType.VARIABLE))
                    })
                }
            }

            Question(stringResource(R.string.money_profile_fund)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                    MMFilterChip(pluralStringResource(R.plurals.money_profile_suggested, profile.suggestedMonths(), profile.suggestedMonths().toString()), profile.emergencyMonthsTarget == null, {
                        viewModel.update(profile.copy(emergencyMonthsTarget = null))
                    })
                    listOf(3, 6, 9, 12).forEach { months ->
                        MMFilterChip(pluralStringResource(R.plurals.money_profile_months, months, months.toString()), profile.emergencyMonthsTarget == months, {
                            viewModel.update(profile.copy(emergencyMonthsTarget = months))
                        })
                    }
                }
                Hint(stringResource(R.string.money_profile_fund_hint))
            }

            Question(stringResource(R.string.money_profile_payday)) {
                OutlinedTextField(
                    value = paydayText,
                    onValueChange = { input ->
                        val digits = Digits.only(input).take(2)
                        paydayText = digits
                        val day = digits.toIntOrNull() ?: 0
                        viewModel.setPayday(if (day in 1..31) day else 0)
                    },
                    label = { Text(stringResource(R.string.money_profile_day_of_the_month_1)) },
                    supportingText = { Text(stringResource(R.string.money_profile_payday_hint)) },
                    singleLine = true,
                    keyboardOptions = MMKeyboard.Whole.last(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun Question(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MMTheme.colors.textPrimary)
        content()
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.textTertiary)
}

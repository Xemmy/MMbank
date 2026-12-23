package com.xemmy.mmbank.ui.screens.settings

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
                "Optional. These answers stay on this phone (and in your encrypted backup) and only tune the Money coach, " +
                    "mainly how many months of savings it suggests. Skipping any of them is fine.",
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
                            "Emergency target: ${profile.targetMonths()} months of needs, about ${moneyLabel(target, advice.currency, hidden)} " +
                                "(a typical month of needs is ${moneyLabel(need, advice.currency, hidden)})."
                        } else {
                            "Emergency target: ${profile.targetMonths()} months of needs. MMbank needs a couple of months of " +
                                "categorised spending to turn that into an amount."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                    )
                    Text(
                        if (payday in 1..31) {
                            "Payday: day $payday of the month. Home's \"safe to spend\" counts down to it."
                        } else {
                            "Payday: detected from your salary. Home's \"safe to spend\" counts down to it."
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

            Question("Who relies on your income?") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                    MMFilterChip("Just me", profile.household == Household.SOLO, {
                        viewModel.update(profile.copy(household = if (profile.household == Household.SOLO) null else Household.SOLO))
                    })
                    MMFilterChip("Family or dependents", profile.household == Household.DEPENDENTS, {
                        viewModel.update(profile.copy(household = if (profile.household == Household.DEPENDENTS) null else Household.DEPENDENTS))
                    })
                }
            }

            Question("Is your residence visa tied to your job?") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                    MMFilterChip("Yes", profile.visaTiedToJob == true, {
                        viewModel.update(profile.copy(visaTiedToJob = if (profile.visaTiedToJob == true) null else true))
                    })
                    MMFilterChip("No", profile.visaTiedToJob == false, {
                        viewModel.update(profile.copy(visaTiedToJob = if (profile.visaTiedToJob == false) null else false))
                    })
                }
                Hint("If you lose the job you may also lose the visa, so a bigger cushion is suggested. Not answering counts as yes.")
            }

            Question("How does your income arrive?") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                    MMFilterChip("Fixed salary", profile.incomeType == IncomeType.FIXED, {
                        viewModel.update(profile.copy(incomeType = if (profile.incomeType == IncomeType.FIXED) null else IncomeType.FIXED))
                    })
                    MMFilterChip("It varies", profile.incomeType == IncomeType.VARIABLE, {
                        viewModel.update(profile.copy(incomeType = if (profile.incomeType == IncomeType.VARIABLE) null else IncomeType.VARIABLE))
                    })
                }
            }

            Question("Emergency fund target") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                    MMFilterChip("Suggested (${profile.suggestedMonths()} months)", profile.emergencyMonthsTarget == null, {
                        viewModel.update(profile.copy(emergencyMonthsTarget = null))
                    })
                    listOf(3, 6, 9, 12).forEach { months ->
                        MMFilterChip("$months months", profile.emergencyMonthsTarget == months, {
                            viewModel.update(profile.copy(emergencyMonthsTarget = months))
                        })
                    }
                }
                Hint("Months of essential spending (rent, groceries, bills, transport, health) you want in cash and savings.")
            }

            Question("Payday") {
                OutlinedTextField(
                    value = paydayText,
                    onValueChange = { input ->
                        val digits = Digits.only(input).take(2)
                        paydayText = digits
                        val day = digits.toIntOrNull() ?: 0
                        viewModel.setPayday(if (day in 1..31) day else 0)
                    },
                    label = { Text(stringResource(R.string.money_profile_day_of_the_month_1)) },
                    supportingText = { Text("Leave blank to detect it from your salary. Used for \"safe to spend until payday\".") },
                    singleLine = true,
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

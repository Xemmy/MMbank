package com.xemmy.mmbank.ui.screens.advice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.advice.Advice
import com.xemmy.mmbank.domain.advice.AdviceDismissals
import com.xemmy.mmbank.domain.advice.AdviceEngine
import com.xemmy.mmbank.domain.advice.AdviceProfile
import com.xemmy.mmbank.domain.advice.DataConfidence
import com.xemmy.mmbank.domain.advice.HealthCheck
import com.xemmy.mmbank.domain.advice.LearningAccuracy
import com.xemmy.mmbank.domain.advice.MoneyBaselines
import com.xemmy.mmbank.domain.model.SavingsGoal
import com.xemmy.mmbank.ui.util.recoverAndRetry
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AdviceUiState(
    val loaded: Boolean = false,
    val currency: String = "AED",
    val advice: List<Advice> = emptyList(),
    val health: HealthCheck? = null,
    val confidence: DataConfidence.Result? = null,
    val baselines: MoneyBaselines? = null,
    val learning: LearningAccuracy? = null,
    val profile: AdviceProfile = AdviceProfile(),
)

/**
 * The Money coach: rebuilds the advice whenever the ledger, the accounts, goals, anything that is due,
 * the money profile or a dismissal changes (see [AppContainer.buildAdviceSnapshot] and [AdviceEngine]).
 * Shared by the Advice screen, the Home card and the Insights box.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdviceViewModel(private val container: AppContainer) : ViewModel() {

    val hideBalances: StateFlow<Boolean> = container.hideBalances

    private val dueSources = combine(
        container.billRepository.observeAll(),
        container.subscriptionRepository.observeActive(),
        container.payLaterRepository.observeInstallmentsReal(),
    ) { bills, subscriptions, installments -> bills.size + subscriptions.size + installments.size }

    // Closed months are part of the snapshot (the "Close November" card), so closing one refreshes the coach.
    private val settings = combine(container.adviceProfile, container.adviceDismissals, container.closedMonths) { profile, dismissals, _ ->
        profile to dismissals
    }

    val uiState: StateFlow<AdviceUiState> = combine(
        container.transactionRepository.observeLedgerEntries(),
        container.accountRepository.observeActive(),
        container.savingsGoalRepository.observeActive(),
        dueSources,
        settings,
    ) { _, _, _, _, s -> s }
        .mapLatest { (profile, dismissals) ->
            val snapshot = container.buildAdviceSnapshot(profile)
            AdviceUiState(
                loaded = true,
                currency = container.preferences.defaultCurrency,
                advice = AdviceEngine.build(snapshot, dismissals, System.currentTimeMillis()),
                health = snapshot.health,
                confidence = snapshot.confidence,
                baselines = snapshot.baselines,
                learning = snapshot.learning,
                profile = profile,
            )
        }
        .flowOn(Dispatchers.Default)
        .recoverAndRetry("AdviceViewModel", container) { AdviceUiState(loaded = true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AdviceUiState())

    /** "Not now": hides the card for 30 days. */
    fun snooze(key: String) {
        container.setAdviceDismissals(
            AdviceDismissals.snooze(
                AdviceDismissals.prune(container.adviceDismissals.value, System.currentTimeMillis()),
                key, System.currentTimeMillis(),
            ),
        )
    }

    /** "Not for me": hides the card for good. */
    fun dismiss(key: String) {
        container.setAdviceDismissals(AdviceDismissals.dismiss(container.adviceDismissals.value, key))
    }

    /** One tap from the emergency-fund card: a goal for [target] (whole units of the base currency), then [onDone]. */
    fun createEmergencyGoal(target: Double, onDone: () -> Unit) {
        viewModelScope.launch {
            val result = container.userAction("AdviceViewModel.createEmergencyGoal") {
                container.savingsGoalRepository.save(
                    SavingsGoal(
                        title = "Emergency fund",
                        targetAmount = BigDecimal.valueOf(target).setScale(0, RoundingMode.CEILING),
                        icon = "🛟",
                    ),
                )
            }.await()
            if (result.isSuccess) onDone()
        }
    }
}

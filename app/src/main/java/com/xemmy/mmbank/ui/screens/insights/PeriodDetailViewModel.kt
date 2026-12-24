package com.xemmy.mmbank.ui.screens.insights

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.filter.PeriodUnit
import com.xemmy.mmbank.domain.filter.PeriodWindow
import com.xemmy.mmbank.domain.report.PeriodBreakdown
import com.xemmy.mmbank.domain.report.PeriodBreakdownBuilder
import com.xemmy.mmbank.ui.util.CurrencyMath
import com.xemmy.mmbank.ui.util.keptPeriod
import com.xemmy.mmbank.ui.util.recoverAndRetry
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Shared by the Spending and Cash-flow pages: one [PeriodWindow] and the [PeriodBreakdown] for it. */
class PeriodDetailViewModel(savedState: SavedStateHandle, private val container: AppContainer) : ViewModel() {

    private val weekStart: DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    val today: StateFlow<LocalDate> = container.today
    val baseCurrency: String = container.preferences.defaultCurrency
    val hideBalances: StateFlow<Boolean> = container.hideBalances

    private val _period = savedState.keptPeriod("period", PeriodWindow.of(container.preferences.periodUnit, today.value, weekStart), today)
    val period: StateFlow<PeriodWindow> = _period.asStateFlow()

    init {
        // "This month" becomes the new month when one starts while the page stays open.
        viewModelScope.launch {
            var shownOn = today.value
            today.collect { day ->
                _period.value = _period.value.movedOn(shownOn, day)
                shownOn = day
            }
        }
    }

    fun setPeriod(window: PeriodWindow) {
        _period.value = window
        if (window.unit != PeriodUnit.CUSTOM && window.unit != PeriodUnit.ALL) {
            container.preferences.periodUnit = window.unit
        }
    }

    fun setUnit(unit: PeriodUnit) = setPeriod(PeriodWindow.of(unit, today.value, weekStart))

    val weekStartDay: DayOfWeek get() = weekStart

    val breakdown: StateFlow<PeriodBreakdown?> = combine(
        container.transactionRepository.observeTransactions(),
        container.ratesRepository.observeRates(),
        combine(
            container.categoryRepository.observeAll(),
            container.labelRepository.observeAll(),
            container.labelRepository.observeLinks(),
        ) { c, l, k -> Triple(c, l, k) },
        _period,
        today,
    ) { transactions, rates, catsLabelsLinks, period, today ->
        val (categories, labels, links) = catsLabelsLinks
        val labelsByTx = com.xemmy.mmbank.domain.label.LabelRules.byTransaction(links)
        val ratesFromBase = rates
            .filter { it.baseCode.equals(baseCurrency, ignoreCase = true) }
            .associate { it.quoteCode.uppercase() to it.rate.toDouble() }
        PeriodBreakdownBuilder.build(
            transactions = transactions,
            categories = categories,
            period = period,
            today = today,
            zone = ZoneId.systemDefault(),
            labels = labels,
            labelsOf = { id -> labelsByTx[id].orEmpty() },
        ) { tx -> CurrencyMath.toBase(tx.amount.toDouble(), tx.currencyCode, baseCurrency, ratesFromBase) }
    }.flowOn(Dispatchers.Default)
        .recoverAndRetry("PeriodDetailViewModel.breakdown", container) { null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

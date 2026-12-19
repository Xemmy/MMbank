package com.xemmy.mmbank.ui.screens.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.categorize.CategoryCoverage
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class CoverageUiState(
    val report: CategoryCoverage.Report = CategoryCoverage.report(emptyList()),
    val defaultCurrency: String = "USD",
    val loaded: Boolean = false,
)

/** Backs "How well is sorting working": which step sorted each payment, and the shops nobody knew. */
class CoverageViewModel(private val container: AppContainer) : ViewModel() {

    val uiState: StateFlow<CoverageUiState> = container.transactionRepository.observeTransactions()
        .map { rows ->
            CoverageUiState(CategoryCoverage.report(rows), container.preferences.defaultCurrency, loaded = true)
        }
        .catch { e ->
            container.recordError("CoverageViewModel", e)
            emit(CoverageUiState(loaded = true))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CoverageUiState())
}

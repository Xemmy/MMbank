package com.xemmy.mmbank.ui.screens.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.categorize.BacklogSorter
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.paylater.PayLaterProviders
import java.math.BigDecimal
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SortBacklogUiState(
    val plan: BacklogSorter.Plan = BacklogSorter.Plan(emptyList(), 0, 0),
    val categories: List<Category> = emptyList(),
    val defaultCurrency: String = "USD",
    val loaded: Boolean = false,
)

/**
 * Backs "Sort with the shop list": the waiting payments grouped by shop, each with the category
 * the shop list gives it. Accepting a group files its rows and teaches the shop as the user's own
 * rule (so the next payment there is filed the same way); nothing is filed until the user accepts.
 */
class SortBacklogViewModel(private val container: AppContainer) : ViewModel() {

    val uiState: StateFlow<SortBacklogUiState> = combine(
        backlogPlanFlow(container),
        container.categoryRepository.observeAll(),
    ) { plan, categories ->
        SortBacklogUiState(plan, categories, container.preferences.defaultCurrency, loaded = true)
    }
        .catch { e ->
            container.recordError("SortBacklogViewModel", e)
            emit(SortBacklogUiState(loaded = true))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SortBacklogUiState())

    /** Files one group under its suggested category. */
    fun accept(group: BacklogSorter.Group) = accept(group, group.categoryId)

    /** Files one group under [categoryId] (the user changed the suggestion). */
    fun accept(group: BacklogSorter.Group, categoryId: Long) {
        viewModelScope.launch {
            runCatching { file(group, categoryId) }
                .onFailure { container.recordError("SortBacklogViewModel.accept", it) }
        }
    }

    fun acceptAll() {
        val groups = uiState.value.plan.groups
        viewModelScope.launch {
            runCatching { groups.forEach { file(it, it.categoryId) } }
                .onFailure { container.recordError("SortBacklogViewModel.acceptAll", it) }
        }
    }

    fun createAndAccept(
        group: BacklogSorter.Group,
        name: String,
        colorHex: String,
        icon: String,
        monthlyCap: BigDecimal?,
        parentCategoryId: Long?,
    ) {
        viewModelScope.launch {
            runCatching {
                val id = container.categoryRepository.save(
                    Category(
                        name = name,
                        icon = icon,
                        colorHex = colorHex,
                        isCustom = true,
                        monthlyCap = monthlyCap,
                        parentCategoryId = parentCategoryId,
                    ),
                )
                file(group, id)
            }.onFailure { container.recordError("SortBacklogViewModel.createAndAccept", it) }
        }
    }

    private suspend fun file(group: BacklogSorter.Group, categoryId: Long) {
        container.transactionRepository.bulkSetCategoryId(group.transactionIds, categoryId)
        // A provider name ("Tabby") names the collector, not what was bought: never learn it.
        if (PayLaterProviders.providerOf(group.merchant, null, null) == null) {
            container.categoryRepository.learnMapping(group.merchant, categoryId)
        }
    }
}

package com.xemmy.mmbank.ui.screens.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.categorize.CategoryCoverage
import com.xemmy.mmbank.domain.categorize.MerchantType
import com.xemmy.mmbank.domain.categorize.MerchantTypeRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/** One line of the "shop-type rules" card: the type, the user's category and, for an offer, how often it was corrected. */
data class TypeRuleRow(val type: MerchantType, val categoryId: Long, val categoryName: String, val count: Int = 0)

data class CoverageUiState(
    val report: CategoryCoverage.Report = CategoryCoverage.report(emptyList()),
    val defaultCurrency: String = "USD",
    val loaded: Boolean = false,
    /** Rules the user's own corrections suggest ("Always file cafes there?"). */
    val offers: List<TypeRuleRow> = emptyList(),
    /** Rules in force, each removable. */
    val rules: List<TypeRuleRow> = emptyList(),
)

/** Backs "How well is sorting working": which step sorted each payment, and the shops nobody knew. */
class CoverageViewModel(private val container: AppContainer) : ViewModel() {

    /** Bumped after a rule changes: the rules live in preferences, which are not observable. */
    private val rulesTick = MutableStateFlow(0)

    val uiState: StateFlow<CoverageUiState> = combine(
        container.transactionRepository.observeTransactions(),
        container.categoryRepository.observeAll(),
        rulesTick,
    ) { rows, categories, _ ->
        val names = categories.associate { it.id to it.name }
        val prefs = container.shownPreferences
        val offers = MerchantTypeRules.suggestions(prefs.merchantTypeCorrections, prefs.merchantTypeRules) { it in names }
            .map { TypeRuleRow(it.type, it.categoryId, names.getValue(it.categoryId), it.count) }
        val rules = MerchantTypeRules.parseRules(prefs.merchantTypeRules)
            .filterValues { it in names }
            .map { (type, id) -> TypeRuleRow(type, id, names.getValue(id)) }
        CoverageUiState(CategoryCoverage.report(rows), container.preferences.defaultCurrency, loaded = true, offers = offers, rules = rules)
    }
        .flowOn(Dispatchers.Default)
        .catch { e ->
            container.recordError("CoverageViewModel", e)
            emit(CoverageUiState(loaded = true))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CoverageUiState())

    /** Take the offer: from now on this kind of shop is filed under [row]'s category. */
    fun acceptOffer(row: TypeRuleRow) {
        val prefs = container.shownPreferences
        prefs.merchantTypeRules = MerchantTypeRules.withRule(prefs.merchantTypeRules, row.type, row.categoryId)
        prefs.merchantTypeCorrections = MerchantTypeRules.clearCorrections(prefs.merchantTypeCorrections, row.type)
        rulesTick.value++
    }

    /** Decline: forget the counts so the same offer does not come straight back. */
    fun dismissOffer(row: TypeRuleRow) {
        val prefs = container.shownPreferences
        prefs.merchantTypeCorrections = MerchantTypeRules.clearCorrections(prefs.merchantTypeCorrections, row.type)
        rulesTick.value++
    }

    fun removeRule(row: TypeRuleRow) {
        val prefs = container.shownPreferences
        prefs.merchantTypeRules = MerchantTypeRules.withoutRule(prefs.merchantTypeRules, row.type)
        rulesTick.value++
    }
}

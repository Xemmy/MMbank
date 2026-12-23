package com.xemmy.mmbank.ui.screens.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.paylater.PayLaterAttribution
import com.xemmy.mmbank.domain.parser.CategorySuggestion
import com.xemmy.mmbank.domain.parser.CategorySuggestionEngine
import com.xemmy.mmbank.util.forEachThenFail
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Color bucket for the Review card's confidence chip: Green/Yellow/Red at 80/50. */
enum class ConfidenceLevel { HIGH, MEDIUM, LOW }

/** One queue row: the transaction, its ranked one-tap category picks, and its confidence bucket. */
data class ReviewQueueItem(
    val transaction: Transaction,
    val suggestions: List<CategorySuggestion>,
    val confidenceLevel: ConfidenceLevel,
)

data class ReviewUiState(
    /** False until the queue was read once, so "nothing to review" isn't said before that. */
    val loaded: Boolean = false,
    val items: List<ReviewQueueItem> = emptyList(),
    val categories: List<Category> = emptyList(),
    /** For the review card's account badge; resolved by id in the UI layer. */
    val accounts: List<Account> = emptyList(),
    /** Count behind [BatchApprovalBanner]'s "Approve X" button. */
    val batchApprovableCount: Int = 0,
    val defaultCurrency: String = "USD",
)

/** Threshold (Green in the confidence chip, "Auto-Categorized" in the batch banner). */
internal const val HIGH_CONFIDENCE_THRESHOLD = 80

/** Floor of the Yellow band; anything below is Red. */
internal const val MEDIUM_CONFIDENCE_THRESHOLD = 50

/** Un-scored ([Transaction.aiConfidence] null, e.g. a manual entry) reads as the lowest bucket. */
internal fun confidenceLevelOf(score: Int?): ConfidenceLevel {
    val value = score ?: 0
    return when {
        value >= HIGH_CONFIDENCE_THRESHOLD -> ConfidenceLevel.HIGH
        value >= MEDIUM_CONFIDENCE_THRESHOLD -> ConfidenceLevel.MEDIUM
        else -> ConfidenceLevel.LOW
    }
}

/** Pairs each uncategorized transaction with its ranked suggestions and confidence bucket. Pure and top-level for JVM testing. */
internal fun buildReviewQueue(transactions: List<Transaction>, categories: List<Category>): List<ReviewQueueItem> =
    transactions.map { transaction ->
        ReviewQueueItem(
            transaction = transaction,
            suggestions = CategorySuggestionEngine.suggest(transaction, categories),
            confidenceLevel = confidenceLevelOf(transaction.aiConfidence),
        )
    }

/**
 * Transactions [BatchApprovalBanner]'s "Approve X" resolves in one pass: a
 * pending AI category suggestion scored at or above [threshold]. A plain
 * "Uncategorized" row with no suggestion at all can never auto-resolve, no
 * matter how it's scored.
 */
internal fun highConfidenceApprovable(
    transactions: List<Transaction>,
    threshold: Int = HIGH_CONFIDENCE_THRESHOLD,
): List<Transaction> = transactions.filter {
    it.needsCategoryApproval && !it.suggestedCategoryName.isNullOrBlank() && (it.aiConfidence ?: 0) >= threshold
}

/**
 * Backs the High-Detail Transaction Review screen: every real,
 * still-[Category]-less transaction, each with up to 3 one-tap suggestions
 * (see [CategorySuggestionEngine]) and a confidence bucket for the review
 * card's chip. Popping an item off the queue needs no local bookkeeping --
 * assigning a category removes it from [com.xemmy.mmbank.domain.repository.TransactionRepository.observeUncategorized]'s
 * own reactive stream, same as the existing Uncategorized queue.
 */
class ReviewViewModel(private val container: AppContainer) : ViewModel() {

    val uiState: StateFlow<ReviewUiState> = combine(
        container.transactionRepository.observeUncategorized(),
        container.categoryRepository.observeAll(),
        container.accountRepository.observeActive(),
    ) { transactions, categories, accounts ->
        ReviewUiState(
            loaded = true,
            items = buildReviewQueue(transactions, categories),
            categories = categories,
            accounts = accounts,
            batchApprovableCount = highConfidenceApprovable(transactions).size,
            defaultCurrency = container.preferences.defaultCurrency,
        )
    }
        .flowOn(Dispatchers.Default)
        .catch { e ->
            container.recordError("ReviewViewModel", e)
            emit(ReviewUiState(loaded = true))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReviewUiState())

    /** How many waiting payments the shop list could sort now (the "Sort with the shop list" card). */
    val sortableCount: StateFlow<Int> = backlogPlanFlow(container)
        .map { it.placedRows }
        .catch { e ->
            container.recordError("ReviewViewModel.sortableCount", e)
            emit(0)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** One-tap chip pick from [CategorySuggestionRow]; creates + learns the category first when [suggestion] is still pending. */
    fun assignSuggestion(transaction: Transaction, suggestion: CategorySuggestion) {
        container.userAction("ReviewViewModel.assignSuggestion") {
            val created = suggestion.categoryId == null
            val categoryId = suggestion.categoryId ?: createCategory(suggestion.name, suggestion.icon, suggestion.colorHex)
            file(transaction, categoryId, learn = created)
        }
    }

    /** "More Categories…" bottom-sheet pick. */
    fun assignCategory(transaction: Transaction, category: Category) {
        container.userAction("ReviewViewModel.assignCategory") { file(transaction, category.id, learn = false) }
    }

    /** "Create New Category" from the searchable category sheet. */
    fun createAndAssignCategory(
        transaction: Transaction,
        name: String,
        colorHex: String,
        icon: String,
        monthlyCap: BigDecimal?,
        parentCategoryId: Long?,
    ) {
        container.userAction("ReviewViewModel.createAndAssignCategory") {
            val categoryId = container.categoryRepository.save(
                Category(
                    name = name,
                    icon = icon,
                    colorHex = colorHex,
                    isCustom = true,
                    monthlyCap = monthlyCap,
                    parentCategoryId = parentCategoryId,
                )
            )
            file(transaction, categoryId, learn = false)
        }
    }

    fun dismissSuggestion(transaction: Transaction) {
        container.userAction("ReviewViewModel.dismissSuggestion") { container.transactionRepository.dismissCategorySuggestion(transaction.id) }
    }

    /** [BatchApprovalBanner]'s "Approve X" action: accepts every still-pending high-confidence suggestion in one pass. */
    fun approveAllHighConfidence() {
        container.userAction("ReviewViewModel.approveAllHighConfidence") {
            val approvable = highConfidenceApprovable(container.transactionRepository.observeUncategorized().first())
            approvable.forEachThenFail { transaction ->
                val name = transaction.suggestedCategoryName ?: return@forEachThenFail
                val categoryId = createCategory(
                    name,
                    transaction.suggestedCategoryIcon ?: "🏷️",
                    transaction.suggestedCategoryColorHex ?: "#9E9E9E",
                )
                file(transaction, categoryId, learn = true)
            }
        }
    }

    private suspend fun createCategory(name: String, icon: String, colorHex: String): Long =
        container.categoryRepository.save(Category(name = name, icon = icon, colorHex = colorHex, isCustom = true))

    /**
     * Files [transaction] under [categoryId]. A row of a Pay Later split re-files the whole split;
     * any other row teaches its merchant when [learn], unless it paid a provider like Tabby
     * ([PayLaterAttribution.learnsMerchantRule]).
     */
    private suspend fun file(transaction: Transaction, categoryId: Long, learn: Boolean) {
        container.transactionRepository.setCategory(transaction.id, categoryId)
        val inSplit = container.payLaterRepository.refileSplitOf(transaction.id, categoryChanged = true, personChanged = false)
        if (learn && PayLaterAttribution.learnsMerchantRule(transaction, inSplit)) {
            container.recordCategoryCorrection(transaction, categoryId)
            transaction.merchant?.takeIf { it.isNotBlank() }?.let { container.categoryRepository.learnMapping(it, categoryId) }
        }
    }
}

package com.xemmy.mmbank.ui.screens.review

import com.xemmy.mmbank.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.components.CategoryPickerBottomSheet
import com.xemmy.mmbank.ui.screens.review.components.BatchApprovalBanner
import com.xemmy.mmbank.ui.screens.review.components.TransactionDetailReviewCard
import com.xemmy.mmbank.ui.motion.LocalCelebration
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.runtime.mutableIntStateOf
import com.xemmy.mmbank.ui.designsystem.LoadingState
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.theme.MMMotion
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.rememberTopPinnedListState
import com.xemmy.mmbank.ui.util.stringResource

/**
 * The single "To review" inbox: every still-uncategorized transaction (the old
 * separate Uncategorized queue was merged into this screen, and its route now
 * opens it). High-detail Review Transactions screen: a batch-approval banner for
 * high-confidence pending suggestions, then one [TransactionDetailReviewCard]
 * per still-uncategorized transaction with its ranked one-tap category picks.
 * Assigning a category (chip tap, bottom-sheet pick, or batch approval) drops
 * the row out of [ReviewViewModel.uiState] automatically -- it's driven off
 * [com.xemmy.mmbank.domain.repository.TransactionRepository.observeUncategorized],
 * so no local queue-popping bookkeeping is needed here.
 */
@Composable
fun ReviewTransactionsScreen(
    onBack: () -> Unit,
    onSortWithShopList: () -> Unit = {},
    viewModel: ReviewViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state = viewModel.uiState.collectAsStateWithLifecycle().value
    val sortable = viewModel.sortableCount.collectAsStateWithLifecycle().value
    var pickerFor by remember { mutableStateOf<Transaction?>(null) }
    // Confetti (Motion Full) and a confirm tick once, when a queue worked through on this visit reaches zero.
    var peak by remember { mutableIntStateOf(0) }
    var celebrated by remember { mutableStateOf(false) }
    val celebration = LocalCelebration.current
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(state.items.size) {
        val count = state.items.size
        if (count > peak) peak = count
        if (clearedNow(peak, count, celebrated)) {
            celebrated = true
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            celebration.celebrate()
        }
    }

    val title = if (state.items.isEmpty()) {
        stringResource(R.string.review_title)
    } else {
        stringResource(R.string.review_title_count, state.items.size.toString())
    }
    // Both cards are worked out after the list itself, and stand above it.
    val listState = rememberTopPinnedListState(sortable > 0, state.batchApprovableCount > 0)
    MMScaffold(title = title, onBack = onBack) { padding ->
        if (!state.loaded) {
            LoadingState(Modifier.padding(padding))
        } else if (state.items.isEmpty()) {
            ReviewEmptyState(modifier = Modifier.fillMaxSize().padding(padding))
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = MMSpacing.gutter, end = MMSpacing.gutter, top = MMSpacing.sm, bottom = MMSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(MMSpacing.md),
            ) {
                if (sortable > 0) {
                    item(key = "sort_with_shop_list") {
                        SortWithShopListCard(count = sortable, onOpen = onSortWithShopList)
                    }
                }
                if (state.batchApprovableCount > 0) {
                    item(key = "batch_approval_banner") {
                        BatchApprovalBanner(
                            count = state.batchApprovableCount,
                            onApproveAll = viewModel::approveAllHighConfidence,
                        )
                    }
                }
                items(state.items, key = { it.transaction.id }) { queueItem ->
                    val transaction = queueItem.transaction
                    TransactionDetailReviewCard(
                        transaction = transaction,
                        suggestions = queueItem.suggestions,
                        confidenceLevel = queueItem.confidenceLevel,
                        accountLabel = state.accounts.firstOrNull { it.id == transaction.accountId }?.name,
                        onSelectSuggestion = { suggestion -> viewModel.assignSuggestion(transaction, suggestion) },
                        onMoreCategories = { pickerFor = transaction },
                        onDismissSuggestion = { viewModel.dismissSuggestion(transaction) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }

    pickerFor?.let { transaction ->
        CategoryPickerBottomSheet(
            categories = state.categories,
            currency = state.defaultCurrency,
            onSelect = { category ->
                viewModel.assignCategory(transaction, category)
                pickerFor = null
            },
            onCreateNew = { name, colorHex, icon, cap, parentId ->
                viewModel.createAndAssignCategory(transaction, name, colorHex, icon, cap, parentId)
                pickerFor = null
            },
            onDismiss = { pickerFor = null },
        )
    }
}

@Composable
private fun ReviewEmptyState(modifier: Modifier = Modifier) {
    val motion = MMTheme.motion
    // Off: shown at once. Subtle: a short fade. Full: the bouncy pop.
    var visible by remember { mutableStateOf(motion.chartRevealMillis == null) }
    LaunchedEffect(Unit) { visible = true }

    Box(modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedVisibility(
                visible = visible,
                enter = if (motion.springs) {
                    scaleIn(animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn()
                } else {
                    fadeIn(tween(MMMotion.MEDIUM))
                },
            ) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = MMTheme.colors.moneyIn,
                    modifier = Modifier.size(64.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.review_transactions_all_caught_up), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.review_nothing_left),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Entry to [SortBacklogScreen], shown while the shop list can place some of the waiting payments. */
@Composable
private fun SortWithShopListCard(count: Int, onOpen: () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    stringResource(R.string.sort_backlog_sort_with_the_shop_list),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    pluralStringResource(R.plurals.payments_by_shop, count.toInt(), count.toInt()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            Button(onClick = onOpen) { Text(stringResource(R.string.capture_duplicates_review_review)) }
        }
    }
}

package com.xemmy.mmbank.ui.screens.review

import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.categorize.BacklogSorter
import com.xemmy.mmbank.domain.paylater.PayLaterAttribution
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn

/**
 * The shop-list sorting plan for the payments still waiting for a category, kept up to date as
 * rows, categories, Pay Later plans or closed months change. One definition for the Review inbox
 * (which shows the count) and the sorting screen (which shows the groups).
 */
internal fun backlogPlanFlow(container: AppContainer): Flow<BacklogSorter.Plan> = combine(
    container.transactionRepository.observeUncategorized(),
    container.categoryRepository.observeAll(),
    container.payLaterRepository.observePlansReal(),
    container.payLaterRepository.observeInstallmentsReal(),
    container.closedMonths,
) { transactions, categories, plans, installments, closed ->
    val splitIds = plans.flatMap { plan ->
        listOfNotNull(plan.sourceTransactionId) + PayLaterAttribution.paymentIds(plan, installments)
    }.toSet()
    BacklogSorter.plan(transactions, categories, splitIds, closed, ZoneId.systemDefault())
}.flowOn(Dispatchers.Default)

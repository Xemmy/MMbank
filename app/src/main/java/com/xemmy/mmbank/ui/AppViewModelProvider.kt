package com.xemmy.mmbank.ui

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.xemmy.mmbank.MMBankApp
import com.xemmy.mmbank.ui.components.CurrencyPickerViewModel
import com.xemmy.mmbank.ui.screens.accounts.AccountHistoryViewModel
import com.xemmy.mmbank.ui.screens.accounts.AccountsViewModel
import com.xemmy.mmbank.ui.screens.accounts.WealthViewModel
import com.xemmy.mmbank.ui.screens.advice.AdviceViewModel
import com.xemmy.mmbank.ui.screens.settings.MoneyProfileViewModel
import com.xemmy.mmbank.ui.screens.accounts.DebtPlannerViewModel
import com.xemmy.mmbank.ui.screens.analytics.AnalyticsViewModel
import com.xemmy.mmbank.ui.screens.bills.BillsViewModel
import com.xemmy.mmbank.ui.screens.budgets.BudgetsViewModel
import com.xemmy.mmbank.ui.screens.labels.LabelsViewModel
import com.xemmy.mmbank.ui.screens.budgets.CategoriesViewModel
import com.xemmy.mmbank.ui.screens.cashback.CashbackViewModel
import com.xemmy.mmbank.ui.screens.copilot.CopilotChatViewModel
import com.xemmy.mmbank.ui.screens.dashboard.DashboardViewModel
import com.xemmy.mmbank.ui.screens.insights.PeriodDetailViewModel
import com.xemmy.mmbank.ui.screens.goals.GoalsViewModel
import com.xemmy.mmbank.ui.screens.integrity.IntegrityViewModel
import com.xemmy.mmbank.ui.screens.merchant.MerchantDetailViewModel
import com.xemmy.mmbank.ui.screens.report.MonthlyReportViewModel
import com.xemmy.mmbank.ui.screens.review.ReviewViewModel
import com.xemmy.mmbank.ui.screens.search.SearchViewModel
import com.xemmy.mmbank.ui.screens.statement.StatementReconcileViewModel
import com.xemmy.mmbank.ui.screens.plan.PlanViewModel
import com.xemmy.mmbank.ui.screens.upcoming.UpcomingPaymentsViewModel
import com.xemmy.mmbank.ui.screens.paylater.PayLaterViewModel
import com.xemmy.mmbank.ui.screens.year.YearInReviewViewModel
import com.xemmy.mmbank.ui.screens.rules.RuleEditorViewModel
import com.xemmy.mmbank.ui.screens.rules.RulesViewModel
import com.xemmy.mmbank.ui.screens.settings.ImportMessagesViewModel
import com.xemmy.mmbank.ui.screens.settings.SettingsViewModel
import com.xemmy.mmbank.ui.screens.splits.GroupDetailViewModel
import com.xemmy.mmbank.ui.screens.splits.SplitsViewModel
import com.xemmy.mmbank.ui.screens.subscriptions.SubscriptionLinkViewModel
import com.xemmy.mmbank.ui.screens.subscriptions.SubscriptionDetailViewModel
import com.xemmy.mmbank.ui.screens.subscriptions.SubscriptionsViewModel
import com.xemmy.mmbank.ui.screens.transactions.TransactionsViewModel

/** Central factory wiring every ViewModel to the manual [AppContainer]. */
object AppViewModelProvider {

    val Factory = viewModelFactory {
        initializer { DashboardViewModel(createSavedStateHandle(), mmBankApp().container) }
        initializer { CurrencyPickerViewModel(mmBankApp().container) }
        initializer { AdviceViewModel(mmBankApp().container) }
        initializer { com.xemmy.mmbank.ui.screens.advice.DataHealthViewModel(mmBankApp().container) }
        initializer { com.xemmy.mmbank.ui.screens.advice.MonthlyCloseViewModel(createSavedStateHandle(), mmBankApp().container) }
        initializer { MoneyProfileViewModel(mmBankApp().container) }
        initializer { PeriodDetailViewModel(createSavedStateHandle(), mmBankApp().container) }
        initializer { TransactionsViewModel(createSavedStateHandle(), mmBankApp().container) }
        initializer { AccountsViewModel(mmBankApp().container) }
        initializer { WealthViewModel(createSavedStateHandle(), mmBankApp().container) }
        initializer { AccountHistoryViewModel(createSavedStateHandle(), mmBankApp().container) }
        initializer { DebtPlannerViewModel(createSavedStateHandle(), mmBankApp().container) }
        initializer { CashbackViewModel(mmBankApp().container) }
        initializer { RulesViewModel(mmBankApp().container) }
        initializer { RuleEditorViewModel(createSavedStateHandle(), mmBankApp().container) }
        initializer { SettingsViewModel(createSavedStateHandle(), mmBankApp().container) }
        initializer { ImportMessagesViewModel(createSavedStateHandle(), mmBankApp().container) }
        initializer { com.xemmy.mmbank.ui.screens.settings.MerchantRenamesViewModel(mmBankApp().container) }
        initializer { SubscriptionsViewModel(mmBankApp().container) }
        initializer { SubscriptionDetailViewModel(createSavedStateHandle(), mmBankApp().container) }
        initializer { AnalyticsViewModel(createSavedStateHandle(), mmBankApp().container) }
        initializer { GoalsViewModel(mmBankApp().container) }
        initializer { IntegrityViewModel(mmBankApp().container) }
        initializer { CopilotChatViewModel(createSavedStateHandle(), mmBankApp().container) }
        initializer { ReviewViewModel(mmBankApp().container) }
        initializer { com.xemmy.mmbank.ui.screens.review.SortBacklogViewModel(mmBankApp().container) }
        initializer { com.xemmy.mmbank.ui.screens.review.CoverageViewModel(mmBankApp().container) }
        initializer { CategoriesViewModel(mmBankApp().container) }
        initializer { BudgetsViewModel(mmBankApp().container) }
        initializer { LabelsViewModel(mmBankApp().container) }
        initializer { MonthlyReportViewModel(createSavedStateHandle(), mmBankApp().container) }
        initializer { MerchantDetailViewModel(createSavedStateHandle(), mmBankApp().container) }
        initializer { BillsViewModel(mmBankApp().container) }
        initializer { SplitsViewModel(mmBankApp().container) }
        initializer { GroupDetailViewModel(createSavedStateHandle(), mmBankApp().container) }
        initializer { SearchViewModel(createSavedStateHandle(), mmBankApp().container) }
        initializer { StatementReconcileViewModel(createSavedStateHandle(), mmBankApp().container) }
        initializer { YearInReviewViewModel(createSavedStateHandle(), mmBankApp().container) }
        initializer { PlanViewModel(mmBankApp().container) }
        initializer { UpcomingPaymentsViewModel(mmBankApp().container) }
        initializer { PayLaterViewModel(mmBankApp().container) }
        initializer { SubscriptionLinkViewModel(mmBankApp().container) }
        initializer { com.xemmy.mmbank.ui.screens.paylater.QuickSplitViewModel(mmBankApp().container) }
        initializer { com.xemmy.mmbank.ui.screens.paylater.TabbySplitReviewViewModel(mmBankApp().container) }
        initializer { com.xemmy.mmbank.ui.screens.transactions.CaptureDuplicatesViewModel(mmBankApp().container) }
    }

    private fun CreationExtras.mmBankApp(): MMBankApp =
        this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as MMBankApp
}

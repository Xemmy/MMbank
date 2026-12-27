package com.xemmy.mmbank.ui.screens.dashboard

import com.xemmy.mmbank.ui.designsystem.MMButtonRow
import com.xemmy.mmbank.ui.navigation.AppTab
import com.xemmy.mmbank.ui.util.OnTabReselected
import com.xemmy.mmbank.ui.util.backToTop
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.sourceLabelRes
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.digestText
import com.xemmy.mmbank.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.clickable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.domain.backup.AutoBackupState
import com.xemmy.mmbank.domain.advice.AdviceFacts
import com.xemmy.mmbank.domain.intelligence.UpcomingPayments
import com.xemmy.mmbank.ui.navigation.Routes
import com.xemmy.mmbank.ui.screens.paid.PaidDialogHost
import com.xemmy.mmbank.ui.screens.upcoming.UpcomingRow
import com.xemmy.mmbank.domain.intelligence.WhatChangedDigest
import com.xemmy.mmbank.domain.intelligence.WhatChangedWording
import com.xemmy.mmbank.domain.intelligence.CaptureHealthEvaluator
import com.xemmy.mmbank.util.CaptureAccess
import com.xemmy.mmbank.domain.intelligence.CashFlowForecaster
import com.xemmy.mmbank.domain.model.BankNames
import com.xemmy.mmbank.domain.onboarding.OnboardingChecklist
import com.xemmy.mmbank.domain.model.FinancialHealthMetrics
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.ui.screens.accounts.UnassignedTotal
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.screens.advice.AdviceSummaryCard
import com.xemmy.mmbank.ui.screens.advice.AdviceViewModel
import com.xemmy.mmbank.domain.layout.HomeSections
import com.xemmy.mmbank.ui.components.AccountCarousel
import com.xemmy.mmbank.ui.components.CustomizeLayoutSheet
import com.xemmy.mmbank.ui.components.ManageAccountsBottomSheet
import com.xemmy.mmbank.ui.designsystem.Banner
import com.xemmy.mmbank.ui.designsystem.MMAssistChip
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMTone
import com.xemmy.mmbank.ui.designsystem.MoneyText
import com.xemmy.mmbank.ui.designsystem.SectionHeader
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.designsystem.moneyLabelWhole
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.theme.heroGlow
import com.xemmy.mmbank.ui.motion.CountUpAmountText
import com.xemmy.mmbank.ui.motion.CountUpText
import com.xemmy.mmbank.ui.motion.motionItem
import com.xemmy.mmbank.ui.motion.rememberListReveal
import com.xemmy.mmbank.ui.motion.revealIn
import com.xemmy.mmbank.ui.motion.revealItem
import com.xemmy.mmbank.ui.util.fractionDigitsFor
import com.xemmy.mmbank.ui.util.AMOUNT_MASK
import com.xemmy.mmbank.ui.util.AmountText
import com.xemmy.mmbank.ui.util.asQuantity
import com.xemmy.mmbank.ui.util.days
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Home: net worth, account balances, crypto and recent activity. Stats, the
 * savings goal and charts live on the Dashboard tab (InsightsScreen).
 */
@Composable
fun DashboardScreen(
    onOpenReview: () -> Unit = {},
    onOpenUnassigned: () -> Unit = {},
    /** Capture & permissions, where the capture-health banner's "Fix" leads. */
    onOpenCaptureSettings: () -> Unit = {},
    onOpenAccounts: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
    /** The month card at the top opens the Cash flow page. */
    onOpenCashFlow: () -> Unit = {},
    onOpenAdvice: () -> Unit = {},
    /** The full editor: a payment's Edit (its id) or a new one (null), from the sheet and the first-run card. */
    onOpenEditor: (Long?) -> Unit = {},
    onOpenMerchant: (String) -> Unit = {},
    onSplitWithPayLater: (Long) -> Unit = {},
    /** One account's history, where "See all" leads while Home is narrowed to an account. */
    onOpenAccountHistory: (Long) -> Unit = {},
    /** A "Due soon" row's own page, everything upcoming, or the page that records a bill's payment. */
    onOpen: (String) -> Unit = {},
    /** Every payment, where "See all" on Recent activity leads. */
    onOpenActivity: () -> Unit = {},
    viewModel: DashboardViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state = viewModel.uiState.collectAsStateWithLifecycle().value
    val adviceViewModel: AdviceViewModel = viewModel(factory = AppViewModelProvider.Factory)
    val adviceState = adviceViewModel.uiState.collectAsStateWithLifecycle().value
    val captureHealth = viewModel.captureHealth.collectAsStateWithLifecycle().value
    val backupTrouble = viewModel.backupTrouble.collectAsStateWithLifecycle().value
    val onboarding = viewModel.onboarding.collectAsStateWithLifecycle().value
    val context = LocalContext.current
    // Permissions can change in system settings while we're away.
    LifecycleResumeEffect(Unit) {
        viewModel.refreshCaptureAccess(
            notificationAccess = CaptureAccess.notificationAccess(context),
            sms = CaptureAccess.sms(context),
            batteryExempt = CaptureAccess.batteryExempt(context),
        )
        onPauseOrDispose { }
    }
    val weeklyDigest = viewModel.weeklyDigest.collectAsStateWithLifecycle().value
    val financialHealth = viewModel.financialHealth.collectAsStateWithLifecycle().value
    val dayTotals = viewModel.dayTotals.collectAsStateWithLifecycle().value
    val pendingReviewCount = viewModel.pendingReviewCount.collectAsStateWithLifecycle().value
    val dueSoon = viewModel.dueSoon.collectAsStateWithLifecycle().value
    val snackbar = remember { SnackbarHostState() }
    // The payment sheet's own view model: what "Where did it go?" did shows here, with Undo.
    val payments: com.xemmy.mmbank.ui.screens.transactions.TransactionsViewModel = viewModel(factory = AppViewModelProvider.Factory)
    com.xemmy.mmbank.ui.util.ShowUndoEvents(snackbar, payments.moveEvents)
    // And what the circle on a "Due soon" row did.
    com.xemmy.mmbank.ui.util.ShowUndoEvents(snackbar, viewModel.paid.events)
    val hidden = state.hideBalances
    var showManageAccounts by remember { mutableStateOf(false) }
    var showCustomize by remember { mutableStateOf(false) }
    val layout = viewModel.homeLayout.collectAsStateWithLifecycle().value
    // Each figure once on Home: what "Due soon" and "This month" show isn't said again by another card.
    val dueSoonShown = HomeSections.CARDS_DUE !in layout.hidden && dueSoon.isNotEmpty()
    val advice = if (dueSoonShown) adviceState.copy(advice = adviceState.advice.filterNot { it.facts is AdviceFacts.CardDue }) else adviceState
    val monthShown = HomeSections.MONTH_CARD !in layout.hidden && state.stats.monthly.any { it.income != 0.0 || it.spend != 0.0 }
    val netWorthShown = HomeSections.NET_WORTH !in layout.hidden

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.dismissMessage()
        }
    }

    // A recent row opens the same detail sheet as Activity, with its in-place pickers (0.181.0).
    var openTransactionId by rememberSaveable { mutableStateOf<Long?>(null) }
    openTransactionId?.let { id ->
        com.xemmy.mmbank.ui.screens.transactions.TransactionDetailHost(
            transactionId = id,
            onClose = { openTransactionId = null },
            onOpenEditor = onOpenEditor,
            onOpenMerchant = onOpenMerchant,
            onSplitWithPayLater = onSplitWithPayLater,
        )
    }

    // Day grouping and "today" are computed here: composable calls are not allowed inside the lazy list.
    val today = com.xemmy.mmbank.ui.util.rememberCurrentDate()
    val recentByDay = remember(state.recent) {
        val zone = java.time.ZoneId.systemDefault()
        state.recent.groupBy { java.time.Instant.ofEpochMilli(it.timestampMillis).atZone(zone).toLocalDate() }
    }

    Column(Modifier.fillMaxSize()) {
        // This single LazyColumn hosts several separate items() blocks (accounts,
        // crypto, recent transactions). Compose requires keys to be unique
        // across the WHOLE list, not just within one items() call — Account
        // and Transaction are different Room tables with independent
        // auto-increment ids, so an unprefixed `it.id` collides the moment an
        // account and a transaction share the same numeric id. Every key below
        // must stay prefixed per section.
        // Cards and rows fade and slide in, top to bottom, the first time Home shows.
        val reveal = rememberListReveal()
        // Every card that can appear late; without this Home opened scrolled past the setup card.
        val listState = com.xemmy.mmbank.ui.util.rememberTopPinnedListState(
            captureHealth?.showBanner == true,
            backupTrouble != null,
            onboarding != null,
            pendingReviewCount > 0,
            weeklyDigest != null,
            financialHealth.metrics != null,
            advice.loaded && advice.advice.isNotEmpty(),
            dueSoon.isNotEmpty(),
            state.unassigned.isEmpty,
            layout.visibleOrder,
        )
        OnTabReselected(AppTab.HOME) { animate -> listState.backToTop(animate) }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = MMSpacing.gutter,
                top = MMSpacing.gutter,
                end = MMSpacing.gutter,
                bottom = MMSpacing.fabClearance,
            ),
            verticalArrangement = Arrangement.spacedBy(MMSpacing.cardGap),
        ) {
            captureHealth?.takeIf { it.showBanner }?.let { health ->
                revealItem("capture_health", reveal) {
                    CaptureHealthBanner(
                        health = health,
                        onFix = onOpenCaptureSettings,
                        onSnooze = viewModel::snoozeCaptureHealth,
                    )
                }
            }

            backupTrouble?.let { trouble ->
                revealItem("backup_trouble", reveal) {
                    BackupTroubleBanner(trouble, onFix = onOpenBackup, onSnooze = viewModel::snoozeBackupTrouble)
                }
            }

            onboarding?.let { checklist ->
                revealItem("onboarding", reveal) {
                    OnboardingCard(
                        checklist = checklist,
                        onAct = { step ->
                            when (step) {
                                OnboardingChecklist.StepId.ALLOW_CAPTURE -> onOpenCaptureSettings()
                                OnboardingChecklist.StepId.ADD_ACCOUNT -> onOpenAccounts()
                                OnboardingChecklist.StepId.BACK_UP -> onOpenBackup()
                                OnboardingChecklist.StepId.FIRST_TRANSACTION -> onOpenEditor(null)
                            }
                        },
                        onDismiss = viewModel::dismissOnboarding,
                    )
                }
            }

            if (pendingReviewCount > 0) {
                revealItem("review_badge", reveal) {
                    ReviewBadgeCard(count = pendingReviewCount, onClick = onOpenReview)
                }
            }

            layout.visibleOrder.forEach { sectionId ->
                when (sectionId) {
                    HomeSections.WEEKLY_DIGEST -> {
                        weeklyDigest?.let { digest ->
                            revealItem("weekly_digest", reveal) {
                                WeeklyDigestCard(digest = digest, currency = state.baseCurrency, hidden = hidden)
                            }
                        }
                    }
                    HomeSections.NET_WORTH -> {
                        revealItem("net_worth", reveal) {
                            NetWorthCard(
                                netWorth = state.netWorthInBase,
                                currency = state.baseCurrency,
                                approximate = state.hasUnconvertedAmounts,
                                cryptoExcluded = state.cryptoExcludedFromTotal,
                                creditCardExcluded = state.creditCardExcludedFromTotal,
                                refreshing = state.refreshing,
                                hidden = hidden,
                                onToggleHide = viewModel::toggleHideBalances,
                                onRefresh = viewModel::refreshRemote,
                            )
                        }
                    }
                    HomeSections.FINANCIAL_HEALTH -> {
                        financialHealth.metrics?.let { metrics ->
                            revealItem("financial_health", reveal) {
                                FinancialHealthCard(metrics, financialHealth.cashFlow, state.baseCurrency, hidden, showNetFlow = !monthShown)
                            }
                        }
                    }
                    HomeSections.NEXT_STEP -> {
                        if (advice.loaded && advice.advice.isNotEmpty()) {
                            revealItem("next_step", reveal) {
                                AdviceSummaryCard(advice, hidden, maxCards = 1, heading = stringResource(R.string.home_next_best_step), onOpenAdvice = onOpenAdvice)
                            }
                        }
                    }
                    HomeSections.MONTH_CARD -> {
                        revealItem("month_card", reveal) {
                            MonthCard(state, hidden, onOpenCashFlow)
                        }
                    }
                    HomeSections.ACCOUNTS -> {
                        revealItem("account_carousel", reveal) {
                            AccountCarousel(
                                accounts = state.accounts,
                                selectedAccountId = state.selectedAccountId,
                                hidden = hidden,
                                allAccountsTotal = state.fiatTotalInBase,
                                // Without crypto it is the net worth again, which is at the top already.
                                showTotal = !netWorthShown || kotlin.math.abs(state.netWorthInBase - state.fiatTotalInBase) >= 0.005,
                                baseCurrency = state.baseCurrency,
                                onSelectAccount = viewModel::selectAccount,
                                onManageAccounts = { showManageAccounts = true },
                            )
                        }
                    }
                    HomeSections.CARDS_DUE -> {
                        if (dueSoon.isNotEmpty()) {
                            revealItem("cards_due", reveal) { DueSoonCard(dueSoon, hidden, onOpen, onPaid = viewModel.paid::ask) }
                        }
                    }
                    HomeSections.UNASSIGNED -> {
                        // Money in no account is in no balance above -- say so rather than
                        // letting it silently vanish from the net worth figure.
                        if (!state.unassigned.isEmpty) {
                            revealItem("unassigned_total", reveal) {
                                UnassignedRow(
                                    unassigned = state.unassigned,
                                    hidden = hidden,
                                    onClick = onOpenUnassigned,
                                )
                            }
                        }
                    }
                    HomeSections.CRYPTO -> {
                        if (state.cryptoBalances.isNotEmpty() || state.cryptoWallets.isNotEmpty()) {
                            revealItem("crypto_header", reveal) { SectionHeader(stringResource(R.string.home_crypto_binance)) }
                            revealItem("crypto_group", reveal) {
                                CryptoCard(state)
                            }
                        }
                    }
                    HomeSections.RECENT -> {
                        state.selectedAccountId?.let { accountId ->
                            val accountName = state.accounts.firstOrNull { it.account.id == accountId }?.account?.name
                            revealItem("account_filter_chip", reveal) {
                                AccountFilterChip(
                                    label = accountName ?: stringResource(R.string.transaction_detail_account),
                                    onClear = { viewModel.selectAccount(null) },
                                )
                            }
                        }

                        revealItem("recent_header", reveal) {
                            SectionHeader(
                                stringResource(R.string.home_recent_activity),
                                // The rows below may be one account's only, so "all" is that account's history then.
                                actionLabel = stringResource(R.string.insights_see_all).takeIf { state.recent.isNotEmpty() },
                                onAction = { state.selectedAccountId?.let(onOpenAccountHistory) ?: onOpenActivity() },
                            )
                        }
                        if (state.recent.isEmpty()) {
                            revealItem("recent_empty", reveal) {
                                Text(
                                    stringResource(R.string.home_no_transactions_yet),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MMTheme.colors.textSecondary,
                                )
                            }
                        } else {
                            recentByDay.forEach { (day, rows) ->
                                revealItem("recent_day_$day", reveal) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(top = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            com.xemmy.mmbank.ui.util.dayPillLabel(day, today, rememberSay()),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MMTheme.colors.textSecondary,
                                            modifier = Modifier.weight(1f),
                                        )
                                        dayTotals[day]?.takeIf { it.netSign != 0 }?.let { total ->
                                            Text(
                                                com.xemmy.mmbank.ui.util.dayTotalLabel(total, state.baseCurrency, hidden),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MMTheme.colors.textPrimary,
                                            )
                                        }
                                    }
                                }
                                items(rows, key = { "recent_${it.id}" }) { tx ->
                                    // User-defined label wins, then the built-in bank map — so
                                    // "com.adib.mobile" shows as "ADIB", not the raw package.
                                    val bankName = tx.sender?.let { state.senderLabels[it] ?: BankNames.displayName(it) }
                                    Column(motionItem().revealIn(reveal, "recent_${tx.id}")) {
                                        RecentTransactionRow(tx, bankName, hidden, onClick = { openTransactionId = tx.id })
                                        HorizontalDivider(color = MMTheme.colors.borderSubtle)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            revealItem("customize_layout", reveal) {
                TextButton(
                    onClick = { showCustomize = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.dashboard_customize_home)) }
            }
        }
        SnackbarHost(snackbar)
    }

    PaidDialogHost(viewModel.paid, onRecordBill = { id -> onOpen(Routes.transactionEditorForBill(id)) })

    if (showCustomize) {
        CustomizeLayoutSheet(
            title = stringResource(R.string.dashboard_customize_home),
            layout = layout,
            specs = HomeSections.specs,
            onMove = viewModel::moveHomeSection,
            onToggle = viewModel::toggleHomeSection,
            onReset = viewModel::resetHomeLayout,
            onDismiss = { showCustomize = false },
        )
    }

    if (showManageAccounts) {
        ManageAccountsBottomSheet(
            accounts = state.manageableAccounts,
            hidden = hidden,
            onRename = viewModel::renameAccount,
            onToggleVisibility = viewModel::toggleAccountVisibility,
            onToggleNetWorth = viewModel::toggleAccountInNetWorth,
            onMove = viewModel::moveAccount,
            onDismiss = { showManageAccounts = false },
        )
    }
}

/** What has to be paid within a week or is late: four rows, then everything on the Upcoming page. */
@Composable
private fun DueSoonCard(
    items: List<UpcomingPayments.Item>,
    hidden: Boolean,
    onOpen: (String) -> Unit,
    onPaid: (UpcomingPayments.Item) -> Unit,
) {
    MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = MMSpacing.xs)) {
        SectionHeader(
            stringResource(R.string.home_due_soon),
            modifier = Modifier.padding(horizontal = MMSpacing.lg),
            actionLabel = stringResource(R.string.insights_see_all),
            onAction = { onOpen(Routes.UPCOMING) },
        )
        items.take(DUE_SOON_ROWS).forEach { item -> UpcomingRow(item, hidden, onOpen, onPaid) }
    }
}

private const val DUE_SOON_ROWS = 4

/** Compact "filtered by [label]" chip above the feed, with an X to clear the carousel's account selection. */
@Composable
private fun AccountFilterChip(label: String, onClear: () -> Unit) {
    MMAssistChip(
        label = stringResource(R.string.home_filtered, label),
        onClick = onClear,
        leadingIcon = {
            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_clear_filter), modifier = Modifier.size(16.dp))
        },
    )
}

/**
 * "Capture may have stopped" -- the app's main way of failing is silently,
 * so this sits above everything else on Home (see [CaptureHealthEvaluator]).
 */
@Composable
private fun CaptureHealthBanner(
    health: CaptureHealthEvaluator.Health,
    onFix: () -> Unit,
    onSnooze: () -> Unit,
) {
    Banner(
        tone = MMTone.DANGER,
        title = when (health.state) {
            CaptureHealthEvaluator.State.NO_ACCESS -> stringResource(R.string.home_capture_is_off)
            CaptureHealthEvaluator.State.DISCONNECTED -> stringResource(R.string.home_capture_may_have_stopped)
            else -> stringResource(R.string.home_unusually_quiet)
        },
        body = health.message(rememberSay()),
        modifier = Modifier.fillMaxWidth(),
        actions = {
            if (health.state != CaptureHealthEvaluator.State.NO_ACCESS) {
                TextButton(onClick = onSnooze) { Text(stringResource(R.string.dashboard_snooze_24h)) }
            }
            TextButton(onClick = onFix) { Text(stringResource(R.string.dashboard_fix)) }
        },
    )
}

/** The weekly backup keeps failing, which nobody would notice until the day they need the copy (0.203.0). */
@Composable
private fun BackupTroubleBanner(trouble: AutoBackupState, onFix: () -> Unit, onSnooze: () -> Unit) {
    Banner(
        tone = MMTone.WARNING,
        title = stringResource(R.string.home_backup_not_working),
        body = trouble.failureText(rememberSay()).orEmpty(),
        modifier = Modifier.fillMaxWidth(),
        actions = {
            TextButton(onClick = onSnooze) { Text(stringResource(R.string.dashboard_snooze_24h)) }
            TextButton(onClick = onFix) { Text(stringResource(R.string.dashboard_fix)) }
        },
    )
}

/**
 * "Finish setting up": the four first-run steps, ticked off from real state,
 * with a button for the next one. Dismissable for good; disappears on its own
 * when everything is done (see [OnboardingChecklist]).
 */
@Composable
private fun OnboardingCard(
    checklist: OnboardingChecklist.Checklist,
    onAct: (OnboardingChecklist.StepId) -> Unit,
    onDismiss: () -> Unit,
) {
    MMCard(Modifier.fillMaxWidth(), tone = MMTone.INFO) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.home_finish_setting_up_of, checklist.doneCount, checklist.steps.size),
                style = MaterialTheme.typography.titleSmall,
            )
            checklist.steps.forEach { step ->
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (step.done) "✓" else "○", style = MaterialTheme.typography.bodyMedium)
                    Column(Modifier.weight(1f)) {
                        Text(OnboardingChecklist.title(step.id, rememberSay()), style = MaterialTheme.typography.bodyMedium)
                        if (!step.done && step.id == checklist.next?.id) {
                            Text(
                                OnboardingChecklist.detail(step.id, rememberSay()),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            MMButtonRow(atEnd = true) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.subscription_manual_ui_dismiss)) }
                checklist.next?.let { next ->
                    TextButton(onClick = { onAct(next.id) }) { Text(stringResource(R.string.dashboard_do_this)) }
                }
            }
        }
    }
}

/** "N items to review" entry point into the High-Detail Review Transactions screen; hidden by the caller when count is 0. */
@Composable
private fun ReviewBadgeCard(count: Int, onClick: () -> Unit) {
    MMCard(Modifier.fillMaxWidth(), onClick = onClick, tone = MMTone.INFO) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = MMTheme.colors.info,
            )
            Text(
                pluralStringResource(R.plurals.items_to_review, count.toInt(), count.toInt()),
                style = MaterialTheme.typography.titleSmall,
                color = MMTheme.colors.textPrimary,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = MMSpacing.md),
            )
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = MMTheme.colors.textSecondary,
            )
        }
    }
}

/**
 * "N transactions aren't in any account" -- money that is in the ledger but in
 * no balance, so it is missing from the net worth above with nothing to
 * explain the gap. Tapping opens Activity already filtered to those rows.
 *
 * Shaped like [ReviewBadgeCard]: both are "here is a pile of things needing
 * your attention, tap to go fix them".
 */
@Composable
private fun UnassignedRow(
    unassigned: UnassignedTotal,
    hidden: Boolean,
    onClick: () -> Unit,
) {
    MMCard(Modifier.fillMaxWidth(), onClick = onClick, tone = MMTone.WARNING) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.HelpOutline,
                contentDescription = null,
                tint = MMTheme.colors.textSecondary,
            )
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = MMSpacing.md),
            ) {
                Text(
                    pluralStringResource(R.plurals.accounts_transactions_in_no_account, unassigned.entryCount, unassigned.entryCount),
                    style = MaterialTheme.typography.titleSmall,
                    color = MMTheme.colors.textPrimary,
                )
                Text(
                    unassignedTotalsLabel(unassigned.totalsByCurrency, hidden),
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = MMTheme.colors.textSecondary,
            )
        }
    }
}

@Composable
private fun NetWorthCard(
    netWorth: Double,
    currency: String,
    approximate: Boolean,
    cryptoExcluded: Boolean,
    creditCardExcluded: Boolean,
    refreshing: Boolean,
    hidden: Boolean,
    onToggleHide: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = MMTheme.colors
    MMCard(Modifier.fillMaxWidth(), glow = colors.heroGlow()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.insights_net_worth), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                Spacer(Modifier.height(MMSpacing.xs))
                CountUpAmountText(
                    value = netWorth,
                    hidden = hidden,
                    display = { netWorthDisplay(it, currency, approximate, hidden) },
                    color = if (!hidden && netWorth < 0) colors.moneyOut else colors.accent,
                    style = MaterialTheme.typography.headlineMedium,
                    fitWidth = true,
                    fractionDigits = fractionDigitsFor(currency),
                )
                if (approximate && !hidden) {
                    Text(
                        stringResource(R.string.home_some_balances_lack_an_exchange_rate_refr),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
                netWorthExclusionNote(cryptoExcluded, creditCardExcluded, rememberSay())?.takeIf { !hidden }?.let { note ->
                    Text(
                        note,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
            }
            IconButton(onClick = onToggleHide) {
                Icon(
                    if (hidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                    contentDescription = if (hidden) stringResource(R.string.home_show_balances) else stringResource(R.string.home_hide_balances),
                    tint = colors.textSecondary,
                )
            }
            if (refreshing) {
                CircularProgressIndicator(Modifier.size(24.dp))
            } else {
                IconButton(onClick = onRefresh) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.cd_refresh_rates_and_balances),
                        tint = colors.textSecondary,
                    )
                }
            }
        }
    }
}

/**
 * "AI Weekly Digest" hero card at the top of the Dashboard: a plain-English
 * read of this week's spend vs last week's plus the single biggest expense —
 * e.g. "Spent 12% less this week ($320 vs $365). Top spend: $85 at Target."
 */
@Composable
private fun WeeklyDigestCard(
    digest: WhatChangedDigest.Digest,
    currency: String,
    hidden: Boolean,
) {
    val context = LocalContext.current
    val wording = remember(currency, hidden, context) {
        WhatChangedWording(
            money = { moneyLabel(it, currency, hidden) },
            moneyIn = { amount, code -> moneyLabel(amount, code, hidden) },
            text = { key, args -> context.digestText(key, args) },
        )
    }
    MMCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(
                Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = MMTheme.colors.accent,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.dashboard_this_week), style = MaterialTheme.typography.labelLarge, color = MMTheme.colors.textSecondary)
                Spacer(Modifier.height(MMSpacing.xs))
                Text(wording.headline(digest), style = MaterialTheme.typography.bodyMedium)
                digest.items.forEach { item ->
                    Spacer(Modifier.height(MMSpacing.xs))
                    Text(
                        "• " + wording.item(item),
                        style = MaterialTheme.typography.bodySmall,
                        color = MMTheme.colors.textSecondary,
                    )
                }
            }
        }
    }
}

/**
 * Financial Health Summary Card: this month's savings rate, cash runway and
 * net cash flow (see [FinancialHealthEngine]), plus a "safe to spend until
 * payday" cash-flow forecast (see [CashFlowForecaster]) when a payday can be
 * determined.
 */
@Composable
private fun FinancialHealthCard(
    metrics: FinancialHealthMetrics,
    cashFlow: CashFlowForecaster.SafeToSpendResult?,
    currency: String,
    hidden: Boolean,
    /** False while "This month" shows the same figure. */
    showNetFlow: Boolean,
) {
    val colors = MMTheme.colors
    MMCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.dashboard_financial_health), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
        Spacer(Modifier.height(10.dp))
        HealthFigures(
            listOfNotNull(
                HealthFigure(
                    label = stringResource(R.string.home_savings_rate),
                    value = "${metrics.savingsRatePercent.roundToInt()}%",
                    color = if (metrics.savingsRatePercent >= 0) colors.moneyIn else colors.moneyOut,
                ),
                HealthFigure(
                    label = stringResource(R.string.home_cash_runway),
                    value = metrics.cashRunwayMonths?.roundToInt()?.let { pluralStringResource(R.plurals.home_runway_months, it, it) } ?: "—",
                    color = colors.textPrimary,
                ),
                if (showNetFlow) {
                    HealthFigure(
                        label = stringResource(R.string.home_net_cash_flow),
                        value = moneyLabelWhole(metrics.netCashFlow, currency, hidden),
                        color = if (metrics.netCashFlow >= 0) colors.moneyIn else colors.moneyOut,
                    )
                } else {
                    null
                },
            )
        )
        if (cashFlow != null) {
            Spacer(Modifier.height(MMSpacing.md))
            HorizontalDivider(color = colors.borderSubtle)
            Spacer(Modifier.height(10.dp))
            val paydayLabel = rememberDateText().short(cashFlow.nextPaydayMillis)
            val safeToSpend = moneyLabel(cashFlow.safeToSpend.toDouble(), currency, hidden)
            Text(
                if (cashFlow.daysUntilPayday > 0) {
                    stringResource(R.string.home_safe_to_spend_until_payday_d_day, paydayLabel, rememberSay().days(cashFlow.daysUntilPayday), safeToSpend, moneyLabel(cashFlow.dailyAllowance.toDouble(), currency, hidden))
                } else {
                    stringResource(R.string.home_safe_to_spend_payday_today, safeToSpend)
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
    }
}

private class HealthFigure(val label: String, val value: String, val color: androidx.compose.ui.graphics.Color)

/**
 * The names in one row and the figures in the next, so both stay level when a name wraps or an
 * Arabic word makes one figure taller. TalkBack reads each name with its figure, in one stop.
 */
@Composable
private fun HealthFigures(figures: List<HealthFigure>) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm),
        verticalAlignment = Alignment.Bottom,
    ) {
        figures.forEach { figure ->
            val spoken = joinText(listOf(figure.label, figure.value))
            Text(
                figure.label,
                style = MaterialTheme.typography.bodySmall,
                color = MMTheme.colors.textSecondary,
                modifier = Modifier.weight(1f).clearAndSetSemantics { contentDescription = spoken },
            )
        }
    }
    Spacer(Modifier.height(MMSpacing.xxs))
    Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
        figures.forEach { figure ->
            AmountText(
                display = figure.value,
                color = figure.color,
                style = MaterialTheme.typography.titleMedium,
                fitWidth = true,
                modifier = Modifier.weight(1f).alignByBaseline(),
            )
        }
    }
}

/**
 * Collapsible Binance overview. Collapsed it is a single total line; expanded
 * it lists every wallet with a balance (Earn, Funding, Trading Bots, …) and
 * the spot per-asset detail — both pre-sorted by value in the view model.
 */
@Composable
private fun CryptoCard(state: DashboardUiState) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val hidden = state.hideBalances
    val colors = MMTheme.colors
    val summary = buildList {
        if (state.cryptoWallets.isNotEmpty()) add(pluralStringResource(R.plurals.home_wallets, state.cryptoWallets.size, state.cryptoWallets.size))
        if (state.cryptoBalances.isNotEmpty()) add(pluralStringResource(R.plurals.home_spot_assets, state.cryptoBalances.size, state.cryptoBalances.size))
    }.let { joinText(it) }

    MMCard(Modifier.fillMaxWidth(), onClick = { expanded = !expanded }) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = MMSpacing.sm)) {
                Text(stringResource(R.string.dashboard_total_across_wallets), style = MaterialTheme.typography.titleSmall)
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
            Text(
                moneyLabel(state.cryptoTotalUsd, "USD", hidden),
                style = MaterialTheme.typography.titleSmall,
                color = colors.accent,
            )
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (expanded) stringResource(R.string.home_collapse) else stringResource(R.string.home_expand),
                tint = colors.textSecondary,
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column {
                state.cryptoWallets.forEach { wallet ->
                    HorizontalDivider(Modifier.padding(top = MMSpacing.md), color = colors.borderSubtle)
                    Row(
                        Modifier.padding(top = MMSpacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = MMSpacing.sm)) {
                            Text(wallet.walletName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (hidden) AMOUNT_MASK else stringResource(R.string.home_btc, wallet.balanceBtc.asQuantity()),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                            )
                        }
                        Text(
                            usdValueLabel(wallet.valueUsd, hidden),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                }

                if (state.cryptoBalances.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(top = MMSpacing.md), color = colors.borderSubtle)
                    Text(
                        stringResource(R.string.home_holdings_spot_funding_earn),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.accent,
                        modifier = Modifier.padding(top = MMSpacing.md),
                    )
                    state.cryptoBalances.forEach { asset ->
                        Row(
                            Modifier.padding(top = MMSpacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f).padding(end = MMSpacing.sm)) {
                                Text(asset.asset, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    if (hidden) AMOUNT_MASK else asset.total.asQuantity(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                )
                            }
                            Text(
                                usdValueLabel(asset.valueUsd, hidden),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RecentTransactionRow(
    tx: Transaction,
    bankName: String? = null,
    hidden: Boolean = false,
    /** Opens the payment's detail sheet; null leaves the row plain. */
    onClick: (() -> Unit)? = null,
) {
    val title = tx.merchant ?: bankName ?: tx.sender ?: stringResource(sourceLabelRes(tx.source))
    // The day is in the heading above the row, so it only adds the time.
    val subtitle = joinText(
        listOfNotNull(rememberDateText().time(tx.timestampMillis), bankName?.takeIf { it != title }, tx.person),
    )
    // Same audit-friendly muting as the Activity feed: excluded rows stay
    // listed but render dimmed with a slashed-eye marker.
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .alpha(if (tx.excludeFromStats) 0.55f else 1f)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = MMSpacing.sm)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MMTheme.colors.textSecondary,
            )
        }
        MoneyText(
            amount = homeRowAmount(tx.amount, tx.kind, tx.direction),
            currencyCode = tx.currencyCode,
            kind = homeRowKind(tx.kind, tx.direction),
            style = MaterialTheme.typography.bodyLarge,
            hidden = hidden,
        )
        if (tx.excludeFromStats) {
            Icon(
                Icons.Filled.VisibilityOff,
                contentDescription = stringResource(R.string.cd_excluded_from_analytics),
                modifier = Modifier.padding(start = MMSpacing.xs).size(14.dp),
                tint = MMTheme.colors.textSecondary,
            )
        }
    }
}


/** This month at a glance: net, money in and out, and the last six months' net as a line. Tap for Cash flow. */
@Composable
private fun MonthCard(state: DashboardUiState, hidden: Boolean, onOpen: () -> Unit) {
    val monthly = state.stats.monthly
    val current = monthly.lastOrNull() ?: return
    if (monthly.all { it.income == 0.0 && it.spend == 0.0 }) return
    val net = current.income - current.spend
    val currency = state.baseCurrency
    MMCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.dashboard_this_month), style = MaterialTheme.typography.labelLarge, color = MMTheme.colors.textSecondary, modifier = Modifier.weight(1f).padding(end = MMSpacing.sm))
                Text(stringResource(R.string.dashboard_cash_flow), style = MaterialTheme.typography.labelMedium, color = MMTheme.colors.textSecondary)
            }
            CountUpText(
                value = net,
                hidden = hidden,
                display = { v -> (if (v < 0) "\u2212" else if (v > 0) "+" else "") + moneyLabel(kotlin.math.abs(v), currency, hidden) },
                color = MMTheme.colors.textPrimary,
                style = MaterialTheme.typography.headlineSmall,
                fractionDigits = fractionDigitsFor(currency),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.home_in, moneyLabel(current.income, currency, hidden)), style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.moneyIn)
                Text(stringResource(R.string.home_out, moneyLabel(current.spend, currency, hidden)), style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.moneyOut)
            }
            androidx.compose.runtime.CompositionLocalProvider(
                com.xemmy.mmbank.ui.designsystem.LocalHideBalances provides hidden,
            ) {
                com.xemmy.mmbank.ui.designsystem.Sparkline(
                    values = monthly.map { it.income - it.spend },
                    title = stringResource(R.string.home_net_per_month_last_six_months),
                    valueLabel = { moneyLabel(it, currency, hidden) },
                )
            }
        }
    }
}

package com.xemmy.mmbank.ui

import android.net.Uri
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.xemmy.mmbank.ui.util.LocalTabReselect
import com.xemmy.mmbank.domain.filter.ActivityDrillDown
import kotlinx.coroutines.flow.MutableSharedFlow
import com.xemmy.mmbank.R
import android.view.WindowManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.fragment.app.FragmentActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import com.xemmy.mmbank.ui.theme.MMSpacing
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Row
import com.xemmy.mmbank.ui.navigation.NavChrome
import com.xemmy.mmbank.ui.screens.search.SearchScreen
import com.xemmy.mmbank.ui.screens.statement.StatementReconcileScreen
import com.xemmy.mmbank.ui.screens.upcoming.UpcomingPaymentsScreen
import com.xemmy.mmbank.ui.screens.paylater.PayLaterDetailScreen
import com.xemmy.mmbank.ui.screens.paylater.PayLaterEditorScreen
import com.xemmy.mmbank.ui.screens.paylater.PayLaterScreen
import com.xemmy.mmbank.ui.screens.year.YearInReviewScreen
import com.xemmy.mmbank.ui.screens.search.SearchTarget
import com.xemmy.mmbank.ui.navigation.AdaptiveLayout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Alignment
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import com.xemmy.mmbank.ui.navigation.NavTransitionKind
import com.xemmy.mmbank.ui.navigation.NavTransitions
import com.xemmy.mmbank.ui.theme.LocalMotion
import com.xemmy.mmbank.ui.motion.CelebrationState
import com.xemmy.mmbank.ui.motion.ConfettiOverlay
import com.xemmy.mmbank.ui.motion.LocalCelebration
import com.xemmy.mmbank.ui.designsystem.LocalDemoMode
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.ui.motion.rememberSelectionPop
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.compose.foundation.layout.Box
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xemmy.mmbank.MMBankApp
import com.xemmy.mmbank.diagnostics.Diagnostics
import com.xemmy.mmbank.domain.model.BackgroundStyle
import com.xemmy.mmbank.ui.auth.BiometricAuthManagerImpl
import com.xemmy.mmbank.ui.auth.LockScreen
import com.xemmy.mmbank.ui.auth.LockWindow
import com.xemmy.mmbank.ui.navigation.AlertRoutes
import com.xemmy.mmbank.ui.navigation.OpenRequest
import com.xemmy.mmbank.ui.navigation.WidgetRoutes
import com.xemmy.mmbank.ui.navigation.AppTab
import com.xemmy.mmbank.ui.navigation.Routes
import com.xemmy.mmbank.ui.navigation.TabRouting
import com.xemmy.mmbank.ui.navigation.TabTapAction
import com.xemmy.mmbank.ui.screens.integrity.IntegrityScreen
import com.xemmy.mmbank.ui.screens.advice.AdviceScreen
import com.xemmy.mmbank.ui.screens.settings.MoneyProfileSettingsScreen
import com.xemmy.mmbank.ui.screens.accounts.AccountsScreen
import com.xemmy.mmbank.ui.screens.cashback.CashbackScreen
import com.xemmy.mmbank.ui.screens.accounts.DebtPlannerScreen
import com.xemmy.mmbank.ui.screens.copilot.CopilotChatScreen
import com.xemmy.mmbank.ui.screens.dashboard.DashboardScreen
import com.xemmy.mmbank.ui.screens.report.MonthlyReportScreen
import com.xemmy.mmbank.ui.screens.bills.BillsScreen
import com.xemmy.mmbank.ui.screens.goals.GoalsScreen
import com.xemmy.mmbank.ui.screens.insights.InsightsScreen
import com.xemmy.mmbank.ui.screens.accounts.AccountHistoryScreen
import com.xemmy.mmbank.ui.screens.merchant.MerchantDetailScreen
import com.xemmy.mmbank.ui.screens.analytics.AnalyticsScreen
import com.xemmy.mmbank.ui.screens.review.ReviewTransactionsScreen
import com.xemmy.mmbank.ui.screens.rules.RuleEditorScreen
import com.xemmy.mmbank.ui.screens.rules.RulesScreen
import com.xemmy.mmbank.ui.screens.subscriptions.SubscriptionDetailScreen
import com.xemmy.mmbank.ui.screens.subscriptions.SubscriptionsScreen
import com.xemmy.mmbank.ui.screens.plan.PlanScreen
import com.xemmy.mmbank.ui.screens.settings.AiSettingsScreen
import com.xemmy.mmbank.ui.screens.settings.AppearanceSettingsScreen
import com.xemmy.mmbank.ui.screens.settings.BackupSettingsScreen
import com.xemmy.mmbank.ui.screens.settings.BinanceSettingsScreen
import com.xemmy.mmbank.ui.screens.settings.CaptureSettingsScreen
import com.xemmy.mmbank.ui.screens.settings.CategoriesAndPeopleScreen
import com.xemmy.mmbank.ui.screens.settings.DemoSettingsScreen
import com.xemmy.mmbank.ui.screens.settings.DiagnosticsSettingsScreen
import com.xemmy.mmbank.ui.screens.settings.ImportMessagesSettingsScreen
import com.xemmy.mmbank.ui.screens.settings.MerchantRenamesSettingsScreen
import com.xemmy.mmbank.ui.screens.settings.NotificationsSettingsScreen
import com.xemmy.mmbank.ui.screens.settings.PreferencesSettingsScreen
import com.xemmy.mmbank.ui.screens.settings.SecuritySettingsScreen
import com.xemmy.mmbank.ui.screens.settings.SettingsScreen
import com.xemmy.mmbank.ui.screens.splits.GroupDetailScreen
import com.xemmy.mmbank.ui.screens.splits.SplitsScreen
import com.xemmy.mmbank.ui.screens.transactions.TransactionsScreen
import com.xemmy.mmbank.ui.theme.MMbankTheme
import com.xemmy.mmbank.ui.theme.ambientBackground
import com.xemmy.mmbank.ui.screens.budgets.BudgetsScreen
import com.xemmy.mmbank.ui.screens.labels.LabelsScreen
import com.xemmy.mmbank.ui.screens.insights.CashFlowDetailScreen
import com.xemmy.mmbank.ui.screens.transactions.TransactionEditorScreen
import com.xemmy.mmbank.ui.screens.insights.SpendingDetailScreen
import android.os.Build
import com.xemmy.mmbank.ui.util.stringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.xemmy.mmbank.ui.designsystem.MMAddButton
import com.xemmy.mmbank.ui.designsystem.rememberAddButtonState
import com.xemmy.mmbank.ui.util.SecureScreenPolicy
import com.xemmy.mmbank.ui.util.rememberCurrentDate

// FragmentActivity (not ComponentActivity) because BiometricPrompt requires
// a fragment host; it is a ComponentActivity subclass, so setContent and the
// rest of the Compose wiring are unaffected.
class MainActivity : FragmentActivity() {

    companion object {
        /**
         * How an alert or a widget opens the app: the one already running comes forward, with its
         * pages and half-filled forms as they were, instead of a second copy or a fresh start.
         */
        const val OPEN_FLAGS = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }

    /** The screen a tapped alert or widget asked for, until the next one. */
    private var openRequest by mutableStateOf<OpenRequest?>(null)

    private fun requestIn(intent: Intent?): OpenRequest? = OpenRequest.from(
        alertKind = intent?.getStringExtra(AlertRoutes.EXTRA_KIND),
        alertId = intent?.getLongExtra(AlertRoutes.EXTRA_ID, -1L)?.takeIf { it > 0 },
        widgetTap = intent?.getStringExtra(WidgetRoutes.EXTRA_TAP),
    )

    /**
     * Pages are only opened through [requestIn]. The navigation library also opens whichever page
     * its own extra names, and any app on the phone can send this activity an intent, so that
     * extra is taken out before the library sees it.
     */
    private fun forgetNamedPage(intent: Intent?) {
        intent?.removeExtra(androidx.navigation.NavController.KEY_DEEP_LINK_IDS)
    }

    /** An alert or a widget was tapped while the app was open; its screen goes on top of the current one. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requestIn(intent)?.let { openRequest = it }
    }

    /** The app may have been in memory since yesterday: no page may start from yesterday's date. */
    override fun onStart() {
        super.onStart()
        (application as MMBankApp).container.refreshToday()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Android 15 forces edge-to-edge at targetSdk 35; opt in explicitly so
        // API <35 matches. The theme is dark-pinned (Phase 0.1), so light icons.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        forgetNamedPage(intent)
        val container = (application as MMBankApp).container
        val biometricAuth = BiometricAuthManagerImpl(this)
        // Launch shortcuts act on a fresh launch only: a rotation or a process restore
        // re-delivers the same intent, and the restored back stack already holds the screen.
        if (savedInstanceState == null) openRequest = requestIn(intent)
        // Before the first frame, so not even the first render can be captured.
        applySecureScreen(container.secureScreen.value)
        setContent {
            val themeMode by container.themeMode.collectAsStateWithLifecycle()
            val darkTheme = themeMode.resolve(isSystemInDarkTheme())
            // Keep status/nav-bar icon appearance in sync with the theme.
            DisposableEffect(darkTheme) {
                val transparent = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) SystemBarStyle.dark(transparent)
                    else SystemBarStyle.light(transparent, transparent),
                    navigationBarStyle = if (darkTheme) SystemBarStyle.dark(transparent)
                    else SystemBarStyle.light(transparent, transparent),
                )
                onDispose {}
            }
            val secureScreen by container.secureScreen.collectAsStateWithLifecycle()
            LaunchedEffect(secureScreen) { applySecureScreen(secureScreen) }
            // The ledger's own one-off notices ("... balance was kept"), whichever screen is open.
            LaunchedEffect(Unit) {
                container.ledgerNotices.collect { notice ->
                    android.widget.Toast.makeText(this@MainActivity, notice, android.widget.Toast.LENGTH_LONG).show()
                }
            }
            val colorPalette by container.colorPalette.collectAsStateWithLifecycle()
            val motionLevel by container.motionLevel.collectAsStateWithLifecycle()
            MMbankTheme(darkTheme = darkTheme, palette = colorPalette, motion = motionLevel) {
                val locked by container.appLock.locked.collectAsStateWithLifecycle()
                val backgroundStyle by container.backgroundPreset.collectAsStateWithLifecycle()
                val celebration = remember { CelebrationState() }
                // Opened (or recreated) while locked: the app waits for the first unlock,
                // because a dialog it restores would open above the lock window.
                val appShown = remember { mutableStateOf(!locked) }
                if (!locked) appShown.value = true
                // Hide balances reaches every screen, sheet and dialog, not just the cards that
                // provided it themselves (screens still pass it to plain moneyLabel text).
                val hideBalances by container.hideBalances.collectAsStateWithLifecycle()
                val demoMode by container.demoModeEnabled.collectAsStateWithLifecycle()
                CompositionLocalProvider(
                    LocalCelebration provides celebration,
                    LocalHideBalances provides hideBalances,
                    LocalDemoMode provides demoMode,
                ) {
                Box {
                    // While locked, hide the ledger from TalkBack as well as from touch.
                    Box(if (locked) Modifier.clearAndSetSemantics {} else Modifier) {
                    if (appShown.value) {
                        MMbankApp(
                            openRequest = openRequest,
                            backgroundStyle = backgroundStyle,
                        )
                    }
                    }
                    // Milestone confetti above every screen, below the lock gate; takes no touches.
                    ConfettiOverlay(celebration)
                    // Opaque gate over (not instead of) the app so navigation
                    // and screen state survive a lock/unlock round-trip.
                    if (locked) {
                        LockWindow(darkTheme = darkTheme, onBack = { moveTaskToBack(true) }) {
                        LockScreen(
                            authenticate = {
                                biometricAuth.promptAuth(
                                    title = container.say("lock_prompt_title", "Unlock MMbank"),
                                    subtitle = container.say("lock_prompt_subtitle", "Confirm it's you to open your ledger"),
                                )
                            },
                            onUnlocked = { container.appLock.onUnlocked() },
                            biometricAvailable = BiometricAuthManagerImpl.canAuthenticate(this@MainActivity),
                            pinAvailable = container.hasAppPin,
                            checkPin = { pin -> container.checkAppPin(pin) },
                        )
                        }
                    }
                }
                }
            }
        }
    }

    /**
     * `FLAG_SECURE` app-wide while "Block screenshots" is on: no screenshots
     * or screen recording, and a blank thumbnail in Recents.
     */
    private fun applySecureScreen(blockScreenshots: Boolean) {
        val decision = SecureScreenPolicy.decide(
            blockScreenshots = blockScreenshots,
            appLockEnabled = (application as MMBankApp).container.preferences.appLockEnabled,
            sdkInt = Build.VERSION.SDK_INT,
        )
        if (decision.flagSecure) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!decision.hideRecentsScreenshot)
    }

    override fun onStop() {
        // App lock may have been toggled since launch; re-evaluate before Recents snapshots us.
        applySecureScreen((application as MMBankApp).container.secureScreen.value)
        super.onStop()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        // Defers the idle-timeout lock; a no-op while the lock is off/engaged.
        (application as MMBankApp).container.appLock.onUserInteraction()
    }
}

private data class TabVisual(val selectedIcon: ImageVector, val unselectedIcon: ImageVector)

private fun AppTab.visual(): TabVisual = when (this) {
    AppTab.HOME -> TabVisual(Icons.Filled.Home, Icons.Outlined.Home)
    AppTab.ACTIVITY -> TabVisual(Icons.AutoMirrored.Filled.ReceiptLong, Icons.AutoMirrored.Outlined.ReceiptLong)
    AppTab.INSIGHTS -> TabVisual(Icons.Filled.Insights, Icons.Outlined.Insights)
    AppTab.ACCOUNTS -> TabVisual(Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet)
    AppTab.PLAN -> TabVisual(Icons.Filled.Checklist, Icons.Outlined.Checklist)
}

/** The tab's name in the app's language (AppTab.label stays the stable English key). */
private fun AppTab.labelRes(): Int = when (this) {
    AppTab.HOME -> R.string.tab_home
    AppTab.ACTIVITY -> R.string.tab_activity
    AppTab.INSIGHTS -> R.string.tab_insights
    AppTab.PLAN -> R.string.tab_plan
    AppTab.ACCOUNTS -> R.string.tab_accounts
}

/**
 * A tab's name. Large text grows it only a little ([TAB_LABEL_MAX_SCALE]): five names share the
 * width, and all five keep one size. A very narrow phone shrinks it instead of cutting it off.
 */
@Composable
private fun TabLabel(label: String) {
    val style = MaterialTheme.typography.labelMedium.copy(letterSpacing = TextUnit.Unspecified)
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(TAB_LABEL_MAX_SCALE)),
    ) {
        Text(
            label,
            style = style,
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = TAB_LABEL_MIN_SIZE, maxFontSize = style.fontSize),
        )
    }
}

private val TAB_LABEL_MIN_SIZE = 8.sp
private const val TAB_LABEL_MAX_SCALE = 1.15f

// Five destinations, Material 3's sweet spot. Route ownership (which tab stays
// highlighted for child screens) lives in ui/navigation/AppNavigation.kt.

@Composable
fun MMbankApp(
    openRequest: OpenRequest? = null,
    backgroundStyle: BackgroundStyle = BackgroundStyle.MINIMAL_SLATE,
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    // Crash-loop breaker: if the app crashed on its last run, Home is the
    // prime suspect (it's whatever loaded first). Skip straight to Settings
    // instead — where Diagnostics, Backup/Export, and account editing are
    // still reachable — rather than repeating the same crash on every launch.
    val recoveredFromCrash = remember { Diagnostics.crashStreak(context) > 0 }
    val startDestination = TabRouting.startRoute(recoveredFromCrash)

    LaunchedEffect(Unit) {
        // Only clear the streak after staying up a while — a launch that
        // crashes again within this window keeps the counter alive so the
        // next launch also opens Settings, instead of alternating.
        delay(4_000)
        Diagnostics.clearCrashStreak(context)
    }

    // The day can also change while the app is open: every page is told at midnight.
    val currentDate = rememberCurrentDate()
    LaunchedEffect(currentDate) { (context.applicationContext as MMBankApp).container.refreshToday() }

    // A tapped alert or widget opens the screen it is about, on top of whatever is open.
    LaunchedEffect(openRequest) {
        val request = openRequest ?: return@LaunchedEffect
        val container = (context.applicationContext as MMBankApp).container
        if (request.opensIn(demo = container.demoModeEnabled.value)) {
            navController.navigateOnceReady(request.route)
        } else {
            container.ledgerNotices.tryEmit(container.say("demo_alert", "This alert is about your own data. Turn Demo mode off to see it."))
        }
    }

    val chrome = AdaptiveLayout.chrome(LocalConfiguration.current.screenWidthDp)
    // The highlighted tab comes from the whole back stack, so a Plan screen
    // opened from an Insights card keeps Insights lit (TabRouting.tabForStack).
    val backStack by navController.currentBackStack.collectAsState()
    val stackRoutes = backStack.map { it.destination.route }
    val currentTab = TabRouting.tabForStack(stackRoutes)
    // A tab tap always ends on that tab's plain root (TabRouting.planTabTap). The
    // old saveState/restoreState switch brought back whichever child screen the
    // tab held last, so the bar looked stuck until you used the back arrow.
    val tabReselect = remember { MutableSharedFlow<AppTab>(extraBufferCapacity = 1) }
    val addButton = rememberAddButtonState()
    LaunchedEffect(currentRoute) { addButton.show() }
    val onTabClick: (AppTab) -> Unit = { dest ->
        val entryHasArgs = backStack.map { it.hasFilterArgs() }
        when (val action = TabRouting.planTabTap(stackRoutes, entryHasArgs, dest)) {
            // Already here: back to the top of the list.
            TabTapAction.Stay -> {
                tabReselect.tryEmit(dest)
                addButton.show()
            }
            is TabTapAction.PopTo ->
                backStack.getOrNull(action.index)?.let { navController.popBackStack(it.destination.id, inclusive = false) }
            is TabTapAction.ResetRoot -> {
                backStack.getOrNull(action.index)?.let { navController.popBackStack(it.destination.id, inclusive = true) }
                navController.navigate(dest.route) { launchSingleTop = true }
            }
            TabTapAction.Fresh -> navController.navigate(dest.route) {
                popUpTo(navController.graph.findStartDestination().id)
                launchSingleTop = true
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().ambientBackground(backgroundStyle),
        containerColor = Color.Transparent,
        // One + on the tabs that have no add button of their own (TabRouting.showsAddPayment).
        floatingActionButton = {
            if (TabRouting.showsAddPayment(currentRoute)) {
                MMAddButton({ navController.navigate(Routes.transactionEditor()) }, stringResource(R.string.cd_add_transaction), addButton)
            }
        },
        bottomBar = {
            if (chrome == NavChrome.BOTTOM_BAR) {
                NavigationBar {
                    AppTab.values().forEach { dest ->
                        val visual = dest.visual()
                        val selected = currentTab == dest
                        val label = stringResource(dest.labelRes())
                        NavigationBarItem(
                            selected = selected,
                            onClick = { onTabClick(dest) },
                            icon = {
                                val pop = rememberSelectionPop(selected)
                                Icon(
                                    if (selected) visual.selectedIcon else visual.unselectedIcon,
                                    contentDescription = label,
                                    modifier = Modifier.size(22.dp).graphicsLayer {
                                        scaleX = pop.value
                                        scaleY = pop.value
                                    },
                                )
                            },
                            label = { TabLabel(label) },
                            // Pinned explicitly (Material3 1.4 changed the selected-label
                            // default to secondary) so the bottom bar's look is unaffected
                            // by the Compose BOM bump, in both Classic and Premium.
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                            ),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
      Row(
        Modifier
            .nestedScroll(addButton.scrolling)
            .padding(innerPadding)
            .consumeWindowInsets(innerPadding)
            // Every screen ends above the keyboard, so a form can be scrolled to its last
            // field and its Save button while typing.
            .imePadding()
            .fillMaxSize(),
      ) {
        if (chrome == NavChrome.RAIL) {
            NavigationRail {
                AppTab.values().forEach { dest ->
                    val visual = dest.visual()
                    val selected = currentTab == dest
                    val label = stringResource(dest.labelRes())
                    NavigationRailItem(
                        selected = selected,
                        onClick = { onTabClick(dest) },
                        icon = {
                            val pop = rememberSelectionPop(selected)
                            Icon(
                                if (selected) visual.selectedIcon else visual.unselectedIcon,
                                contentDescription = label,
                                modifier = Modifier.size(22.dp).graphicsLayer {
                                    scaleX = pop.value
                                    scaleY = pop.value
                                },
                            )
                        },
                        label = { TabLabel(label) },
                        // The same highlight as the bottom bar.
                        colors = NavigationRailItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    )
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .fillMaxHeight()
                .widthIn(max = AdaptiveLayout.CONTENT_MAX_WIDTH_DP.dp)
                .fillMaxWidth(),
        ) {
            if (recoveredFromCrash) {
                Card(
                    Modifier.padding(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Text(
                        stringResource(R.string.crash_card),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            // Settings lives behind the gear on every tab root, not in the bar.
            if (NavTransitions.isTabRoot(currentRoute)) {
                Row(
                    Modifier.fillMaxWidth().padding(start = MMSpacing.gutter),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        currentTab?.let { stringResource(it.labelRes()) }.orEmpty(),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    IconButton(onClick = { navController.navigate(Routes.SEARCH) { launchSingleTop = true } }) {
                        Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.cd_search))
                    }
                    IconButton(onClick = { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } }) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.cd_settings))
                    }
                }
            }
            CompositionLocalProvider(LocalTabReselect provides tabReselect) {
                AppNavHost(
                    navController = navController,
                    startDestination = startDestination,
                    onOpenTab = onTabClick,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        }
      }
    }
}

@Composable
private fun AppNavHost(
    navController: androidx.navigation.NavHostController,
    startDestination: String,
    onOpenTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The graph builder below must not capture a lambda that changes on every back-stack
    // change (that would rebuild the graph), so read the latest one through a State.
    val openTab by rememberUpdatedState(onOpenTab)
    val reduceMotion = !LocalMotion.current.navTransitions
    fun AnimatedContentTransitionScope<NavBackStackEntry>.kindFor(isPop: Boolean) =
        NavTransitions.kind(
            initialState.destination.route,
            targetState.destination.route,
            isPop,
            reduceMotion,
        )
    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier,
        enterTransition = {
            when (kindFor(false)) {
                NavTransitionKind.TAB_SWITCH -> fadeIn(tween(NavTransitions.FADE_MILLIS))
                NavTransitionKind.FORWARD -> slideInHorizontally(tween(NavTransitions.SLIDE_MILLIS)) { it / 4 } +
                    fadeIn(tween(NavTransitions.SLIDE_MILLIS))
                else -> EnterTransition.None
            }
        },
        exitTransition = {
            when (kindFor(false)) {
                NavTransitionKind.TAB_SWITCH -> fadeOut(tween(NavTransitions.FADE_MILLIS))
                NavTransitionKind.FORWARD -> fadeOut(tween(NavTransitions.SLIDE_MILLIS))
                else -> ExitTransition.None
            }
        },
        popEnterTransition = {
            when (kindFor(true)) {
                NavTransitionKind.TAB_SWITCH -> fadeIn(tween(NavTransitions.FADE_MILLIS))
                NavTransitionKind.BACK -> fadeIn(tween(NavTransitions.SLIDE_MILLIS))
                else -> EnterTransition.None
            }
        },
        popExitTransition = {
            when (kindFor(true)) {
                NavTransitionKind.TAB_SWITCH -> fadeOut(tween(NavTransitions.FADE_MILLIS))
                NavTransitionKind.BACK -> slideOutHorizontally(tween(NavTransitions.SLIDE_MILLIS)) { it / 4 } +
                    fadeOut(tween(NavTransitions.SLIDE_MILLIS))
                else -> ExitTransition.None
            }
        },
    ) {
        composable(Routes.HOME) {
            DashboardScreen(
                onOpenReview = { navController.navigate("review_transactions") },
                onOpenUnassigned = { navController.navigate(Routes.ACTIVITY_UNASSIGNED) },
                onOpenCaptureSettings = { navController.navigate("settings_capture") },
                onOpenAccounts = { navController.navigate("accounts") },
                onOpenBackup = { navController.navigate("settings_backup") },
                onOpenCashFlow = { navController.navigate(Routes.CASH_FLOW_DETAIL) },
                onOpenAdvice = { navController.navigate(Routes.ADVICE) },
                onOpenEditor = { id -> navController.navigate(Routes.transactionEditor(id)) },
                onOpenMerchant = { merchant -> navController.navigate(Routes.merchantDetail(Uri.encode(merchant))) },
                onSplitWithPayLater = { id -> navController.navigate(Routes.payLaterEditor(fromTransactionId = id)) },
                onOpenAccountHistory = { accountId -> navController.navigate(Routes.accountHistory(accountId)) },
                onOpenActivity = { openTab(AppTab.ACTIVITY) },
                onOpen = { route -> navController.navigate(route) },
            )
        }
        // The optional args let Home and Accounts deep-link straight into the
        // "Unassigned" account filter, and a Copilot answer into exactly the
        // rows it describes (an encoded ActivityDrillDown). Query args are
        // optional and matched by name, so the bottom bar's plain
        // navigate("transactions") still matches this route.
        composable(
            route = Routes.ACTIVITY_PATTERN,
            arguments = listOf(
                navArgument("accountFilter") {
                    type = NavType.StringType
                    defaultValue = ""
                },
                navArgument("drill") {
                    type = NavType.StringType
                    defaultValue = ""
                },
            ),
        ) { entry ->
            TransactionsScreen(
                initialAccountFilter = entry.arguments?.getString("accountFilter").orEmpty(),
                initialDrill = entry.arguments?.getString("drill").orEmpty(),
                onOpenUncategorizedQueue = { navController.navigate(Routes.UNCATEGORIZED_QUEUE) },
                onOpenMerchant = { merchant -> navController.navigate(Routes.merchantDetail(Uri.encode(merchant))) },
                onOpenEditor = { id -> navController.navigate(Routes.transactionEditor(id)) },
                onSplitWithPayLater = { id -> navController.navigate(Routes.payLaterEditor(fromTransactionId = id)) },
                onOpenBudgets = { navController.navigate(Routes.BUDGETS) },
            )
        }
        composable(
            route = Routes.TRANSACTION_EDITOR_PATTERN,
            arguments = listOf(
                navArgument("id") { type = NavType.LongType; defaultValue = -1L },
                navArgument("bill") { type = NavType.LongType; defaultValue = -1L },
            ),
        ) { entry ->
            TransactionEditorScreen(
                transactionId = entry.arguments?.getLong("id")?.takeIf { it > 0 },
                billId = entry.arguments?.getLong("bill")?.takeIf { it > 0 },
                onClose = { navController.goBack() },
                onSplitWithPayLater = { id -> navController.navigate(Routes.payLaterEditor(fromTransactionId = id)) },
            )
        }
        // The old standalone Uncategorized queue was merged into the Review inbox;
        // the route stays so the Activity banner, the widget and notifications still land somewhere.
        composable(Routes.UNCATEGORIZED_QUEUE) {
            ReviewTransactionsScreen(
                onBack = { navController.goBack() },
                onSortWithShopList = { navController.navigate(Routes.SORT_BACKLOG) },
            )
        }
        composable("review_transactions") {
            ReviewTransactionsScreen(
                onBack = { navController.goBack() },
                onSortWithShopList = { navController.navigate(Routes.SORT_BACKLOG) },
            )
        }
        composable(Routes.SORT_BACKLOG) {
            com.xemmy.mmbank.ui.screens.review.SortBacklogScreen(
                onBack = { navController.goBack() },
                onOpenCoverage = { navController.navigate(Routes.SORT_COVERAGE) },
            )
        }
        composable(Routes.SORT_COVERAGE) {
            com.xemmy.mmbank.ui.screens.review.CoverageScreen(onBack = { navController.goBack() })
        }
        composable("integrity_check") {
            IntegrityScreen(
                onBack = { navController.goBack() },
                onOpenAccounts = { navController.navigate("accounts") },
                onOpenUnassigned = { navController.navigate(Routes.ACTIVITY_UNASSIGNED) },
                onOpenStatement = { navController.navigate(Routes.STATEMENT_RECONCILE) },
                onOpenDrift = { accountId -> navController.navigate(Routes.accountHistory(accountId, drift = true)) },
            )
        }
        composable("insights") {
            InsightsScreen(
                onOpenPlan = { openTab(AppTab.PLAN) },
                onOpenAnalytics = { navController.navigate("analytics") },
                onOpenBudgets = { navController.navigate(Routes.BUDGETS) },
                onOpenReport = { navController.navigate(Routes.MONTHLY_REPORT) },
                onOpenCopilot = { navController.navigate("copilot") },
                onOpenSpending = { navController.navigate(Routes.SPENDING_DETAIL) },
                onOpenCashFlow = { navController.navigate(Routes.CASH_FLOW_DETAIL) },
                onOpenAdvice = { navController.navigate(Routes.ADVICE) },
            )
        }
        composable(Routes.SPENDING_DETAIL) {
            SpendingDetailScreen(
                onBack = { navController.goBack() },
                onOpenActivity = { drill -> navController.navigate(Routes.activityDrill(drill)) },
            )
        }
        composable(Routes.CASH_FLOW_DETAIL) {
            CashFlowDetailScreen(
                onBack = { navController.goBack() },
                onOpenActivity = { drill -> navController.navigate(Routes.activityDrill(drill)) },
            )
        }
        composable(Routes.PLAN) {
            PlanScreen(onOpen = { route -> navController.navigate(route) })
        }
        composable("analytics") { AnalyticsScreen(onBack = { navController.goBack() }) }
        composable("accounts") {
            AccountsScreen(
                onOpenUnassigned = { navController.navigate(Routes.ACTIVITY_UNASSIGNED) },
                onOpenIntegrity = { navController.navigate("integrity_check") },
                onOpenDebtPlanner = { navController.navigate("debt_planner") },
                onOpenHistory = { accountId -> navController.navigate(Routes.accountHistory(accountId)) },
            )
        }
        composable(
            route = Routes.ACCOUNT_HISTORY_PATTERN,
            arguments = listOf(
                navArgument("accountId") { type = NavType.LongType },
                navArgument("drift") { type = NavType.BoolType; defaultValue = false },
            ),
        ) {
            AccountHistoryScreen(onBack = { navController.goBack() })
        }
        composable("debt_planner") { DebtPlannerScreen(onBack = { navController.goBack() }) }
        composable("cashback") { CashbackScreen(onBack = { navController.goBack() }) }
        composable("subscriptions") {
            SubscriptionsScreen(
                onBack = { navController.goBack() },
                onOpen = { id -> navController.navigate(Routes.subscriptionDetail(id)) },
            )
        }
        composable(
            route = Routes.SUBSCRIPTION_DETAIL_PATTERN,
            arguments = listOf(navArgument("subscriptionId") { type = NavType.LongType }),
        ) {
            SubscriptionDetailScreen(
                onBack = { navController.goBack() },
                onOpenMerchant = { merchant -> navController.navigate(Routes.merchantDetail(Uri.encode(merchant))) },
                onOpenTransaction = { id -> navController.navigate(Routes.transactionEditor(id)) },
            )
        }
        composable("goals") { GoalsScreen(onBack = { navController.goBack() }) }
        composable("bills") {
            BillsScreen(
                onBack = { navController.goBack() },
                onLogPayment = { billId -> navController.navigate(Routes.transactionEditorForBill(billId)) },
            )
        }
        composable("splits") {
            SplitsScreen(
                onBack = { navController.goBack() },
                onOpenGroup = { groupId -> navController.navigate(Routes.splitsGroup(groupId)) },
            )
        }
        composable(
            route = Routes.SPLITS_GROUP_PATTERN,
            arguments = listOf(navArgument("groupId") { type = NavType.LongType }),
        ) {
            GroupDetailScreen(onBack = { navController.goBack() })
        }
        composable("labels") { LabelsScreen(onBack = { navController.goBack() }) }
        composable(Routes.BUDGETS) {
            BudgetsScreen(
                onBack = { navController.goBack() },
                onOpenCategories = { navController.navigate("categories") },
                onOpenUncategorized = { navController.navigate(Routes.UNCATEGORIZED_QUEUE) },
            )
        }
        composable("categories") {
            CategoriesAndPeopleScreen(onBack = { navController.goBack() }, initialTab = 0)
        }
        composable(
            Routes.MONTHLY_REPORT_PATTERN,
            arguments = listOf(navArgument("month") { type = NavType.StringType; defaultValue = "" }),
        ) { entry ->
            MonthlyReportScreen(
                initialMonth = entry.arguments?.getString("month").orEmpty(),
                onBack = { navController.goBack() },
                onOpenYear = { navController.navigate(Routes.YEAR_IN_REVIEW) },
            )
        }
        composable(Routes.UPCOMING) {
            UpcomingPaymentsScreen(
                onBack = { navController.goBack() },
                onOpen = { route -> navController.navigate(route) },
            )
        }
        composable(Routes.PAY_LATER) {
            PayLaterScreen(
                onBack = { navController.goBack() },
                onAddPlan = { navController.navigate(Routes.payLaterEditor()) },
                onOpenPlan = { id -> navController.navigate(Routes.payLaterDetail(id)) },
            )
        }
        composable(
            route = Routes.PAY_LATER_DETAIL_PATTERN,
            arguments = listOf(navArgument("planId") { type = NavType.LongType }),
        ) { entry ->
            PayLaterDetailScreen(
                planId = entry.arguments?.getLong("planId") ?: -1L,
                onBack = { navController.goBack() },
                onEdit = { id -> navController.navigate(Routes.payLaterEditor(planId = id)) },
            )
        }
        composable(
            route = Routes.PAY_LATER_EDITOR_PATTERN,
            arguments = listOf(
                navArgument("planId") { type = NavType.LongType; defaultValue = -1L },
                navArgument("txId") { type = NavType.LongType; defaultValue = -1L },
            ),
        ) { entry ->
            PayLaterEditorScreen(
                planId = entry.arguments?.getLong("planId")?.takeIf { it > 0 },
                transactionId = entry.arguments?.getLong("txId")?.takeIf { it > 0 },
                onClose = { navController.goBack() },
            )
        }
        composable(Routes.YEAR_IN_REVIEW) { YearInReviewScreen(onBack = { navController.goBack() }) }
        composable(
            route = Routes.MERCHANT_DETAIL_PATTERN,
            arguments = listOf(navArgument("merchant") { type = NavType.StringType }),
        ) {
            MerchantDetailScreen(
                onBack = { navController.goBack() },
                onOpenPayments = { merchant ->
                    navController.navigate(Routes.activityDrill(Uri.encode(ActivityDrillDown(query = merchant).encode())))
                },
            )
        }
        composable("copilot") {
            CopilotChatScreen(
                onBack = { navController.goBack() },
                onOpenActivity = { drill -> navController.navigate(Routes.activityDrill(Uri.encode(drill))) },
            )
        }
        composable(Routes.STATEMENT_RECONCILE) {
            StatementReconcileScreen(onBack = { navController.goBack() })
        }
        composable(Routes.SEARCH) {
            SearchScreen(
                onBack = { navController.goBack() },
                onOpen = { target ->
                    when (target) {
                        is SearchTarget.Merchant ->
                            navController.navigate(Routes.merchantDetail(Uri.encode(target.merchant)))
                        is SearchTarget.Rule -> navController.navigate(Routes.ruleEditor(target.ruleId))
                        is SearchTarget.Route -> {
                            val tab = AppTab.values().firstOrNull { it.route == target.route }
                            if (tab != null) openTab(tab) else navController.navigate(target.route)
                        }
                        // Opened in place by SearchScreen (the payment's detail sheet).
                        is SearchTarget.Payment -> Unit
                    }
                },
                onOpenEditor = { id -> navController.navigate(Routes.transactionEditor(id)) },
                onOpenMerchant = { m -> navController.navigate(Routes.merchantDetail(Uri.encode(m))) },
                onSplitWithPayLater = { id -> navController.navigate(Routes.payLaterEditor(fromTransactionId = id)) },
            )
        }
        composable("rules") {
            RulesScreen(
                onEditRule = { id -> navController.navigate(Routes.ruleEditor(id)) },
                onNewRule = { navController.navigate(Routes.NEW_RULE) },
                onBack = { navController.goBack() },
            )
        }
        composable(
            route = Routes.RULE_EDITOR_PATTERN,
            arguments = listOf(navArgument("ruleId") { type = NavType.LongType; defaultValue = -1L }),
        ) {
            RuleEditorScreen(onDone = { navController.goBack() })
        }
        composable("settings") {
            SettingsScreen(onOpen = { route -> navController.navigate(route) }, onBack = { navController.goBack() })
        }
        composable(Routes.ADVICE) {
            AdviceScreen(onBack = { navController.goBack() }, onOpen = { route -> navController.navigate(route) })
        }
        composable(Routes.DATA_HEALTH) {
            com.xemmy.mmbank.ui.screens.advice.DataHealthScreen(
                onBack = { navController.goBack() },
                onOpen = { route -> navController.navigate(route) },
            )
        }
        composable(Routes.MONTHLY_CLOSE) {
            com.xemmy.mmbank.ui.screens.advice.MonthlyCloseScreen(
                onBack = { navController.goBack() },
                onOpen = { route -> navController.navigate(route) },
            )
        }
        composable("settings_money_profile") {
            MoneyProfileSettingsScreen(
                onBack = { navController.goBack() },
                onOpenCoach = { navController.navigate(Routes.ADVICE) },
            )
        }
        composable("settings_capture") { CaptureSettingsScreen(onBack = { navController.goBack() }) }
        composable("settings_merchant_renames") { MerchantRenamesSettingsScreen(onBack = { navController.goBack() }) }
        composable("settings_import") { ImportMessagesSettingsScreen(onBack = { navController.goBack() }) }
        composable("settings_notifications") { NotificationsSettingsScreen(onBack = { navController.goBack() }) }
        composable("settings_prefs") { PreferencesSettingsScreen(onBack = { navController.goBack() }) }
        composable("settings_categories_people") {
            CategoriesAndPeopleScreen(onBack = { navController.goBack() }, initialTab = 0)
        }
        composable("settings_binance") { BinanceSettingsScreen(onBack = { navController.goBack() }) }
        composable("settings_backup") { BackupSettingsScreen(onBack = { navController.goBack() }) }
        composable("settings_diagnostics") { DiagnosticsSettingsScreen(onBack = { navController.goBack() }) }
        composable("settings_security") { SecuritySettingsScreen(onBack = { navController.goBack() }) }
        composable("settings_ai") { AiSettingsScreen(onBack = { navController.goBack() }) }
        composable("settings_appearance") { AppearanceSettingsScreen(onBack = { navController.goBack() }) }
        composable("settings_demo") { DemoSettingsScreen(onBack = { navController.goBack() }) }
    }
}

/** A filter or drill-down travels with an Activity entry; the plain tab root has neither. */
private fun NavBackStackEntry.hasFilterArgs(): Boolean =
    arguments?.let { !it.getString("accountFilter").isNullOrEmpty() || !it.getString("drill").isNullOrEmpty() } == true

/**
 * Opens [route] once the NavHost has set its graph. The host is composed inside the Scaffold's
 * body, after this composable's own effects can already have started, and navigating before the
 * graph exists throws -- on the very tap (an alert, the widget) that was meant to open a screen.
 */
private suspend fun androidx.navigation.NavHostController.navigateOnceReady(route: String) {
    val current = currentBackStackEntryFlow.first()
    // Already there: a second tap must not put the same page on top of itself.
    if (current.destination.route != route) navigate(route)
}

/**
 * The back arrow: pops one screen, and when nothing is left to pop goes Home, so a
 * screen is never a dead end (e.g. the only entry after a crash-recovery start).
 */
private fun androidx.navigation.NavHostController.goBack() {
    if (!popBackStack()) navigate(Routes.HOME) { launchSingleTop = true }
}

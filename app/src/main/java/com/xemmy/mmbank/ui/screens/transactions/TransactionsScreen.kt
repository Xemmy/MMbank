package com.xemmy.mmbank.ui.screens.transactions

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import com.xemmy.mmbank.ui.designsystem.MMAlertDialog
import com.xemmy.mmbank.ui.designsystem.MMKeyboard
import com.xemmy.mmbank.ui.designsystem.MMRadioRow
import com.xemmy.mmbank.ui.designsystem.last
import com.xemmy.mmbank.ui.designsystem.sanitizeMoneyInput
import com.xemmy.mmbank.ui.navigation.AppTab
import com.xemmy.mmbank.ui.util.OnTabReselected
import com.xemmy.mmbank.ui.util.backToTop
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.sourceLabelRes


import com.xemmy.mmbank.R
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Category as CategoryIcon
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import com.xemmy.mmbank.ui.util.rememberCurrentDate
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import com.xemmy.mmbank.ui.motion.motionItem
import com.xemmy.mmbank.ui.motion.rememberListReveal
import com.xemmy.mmbank.ui.motion.revealIn
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.AmountInput
import java.time.LocalDate
import kotlin.math.roundToInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.domain.people.PersonLists
import com.xemmy.mmbank.domain.filter.AccountFilter
import com.xemmy.mmbank.domain.filter.ActivityDrillDown
import com.xemmy.mmbank.domain.filter.ActivityFilters
import com.xemmy.mmbank.domain.filter.TransactionFilterEngine
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.paylater.PayLaterCapture
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.EmptyState
import com.xemmy.mmbank.ui.designsystem.LoadingState
import com.xemmy.mmbank.ui.designsystem.MoneyTone
import com.xemmy.mmbank.ui.components.CategoryPickerBottomSheet
import com.xemmy.mmbank.ui.designsystem.MMAddButton
import com.xemmy.mmbank.ui.designsystem.rememberAddButtonState
import com.xemmy.mmbank.ui.theme.GlowPalette
import com.xemmy.mmbank.ui.theme.GlowTone
import com.xemmy.mmbank.ui.theme.GlowTones
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.dayPillLabel
import com.xemmy.mmbank.util.replaceDocument
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Entry point into the To review inbox ([com.xemmy.mmbank.ui.screens.review.ReviewTransactionsScreen]) -- shown only while there's something to review. */
@Composable
private fun UncategorizedBanner(count: Int, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.CategoryIcon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.width(10.dp))
            Text(
                pluralStringResource(R.plurals.needs_category_banner, count, count),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Text(
                stringResource(R.string.capture_duplicates_review_review),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TransactionsScreen(
    /**
     * Optional deep-link filter from the nav route. "unassigned" opens the
     * screen already showing only transactions that belong to no account --
     * what the Home and Accounts screens' "not in any account" card links to.
     */
    initialAccountFilter: String = "",
    /** Optional [ActivityDrillDown.encode]d filter set, e.g. from a Copilot answer. */
    initialDrill: String = "",
    onOpenUncategorizedQueue: () -> Unit = {},
    onOpenMerchant: (String) -> Unit = {},
    /** Opens the full-screen editor: null = a new transaction, else the saved row's id. */
    onOpenEditor: (Long?) -> Unit = {},
    /** Opens the full Pay Later plan editor prefilled from a charge (the quick split's "More options"). */
    onSplitWithPayLater: (Long) -> Unit = {},
    /** Budgets, where the summary card's "Set a monthly budget" leads. */
    onOpenBudgets: () -> Unit = {},
    viewModel: TransactionsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    // Each route argument is applied once per back-stack entry: the last applied one is saved, so
    // coming back to this screen (editor, merchant page) doesn't re-apply a filter the user cleared.
    var appliedAccountArg by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var appliedDrillArg by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(initialAccountFilter) {
        if (ActivityDrillDown.shouldApply(initialAccountFilter, appliedAccountArg)) {
            appliedAccountArg = initialAccountFilter
            if (initialAccountFilter == "unassigned") viewModel.setAccountFilter(AccountFilter.Unassigned)
        }
    }
    LaunchedEffect(initialDrill) {
        if (ActivityDrillDown.shouldApply(initialDrill, appliedDrillArg)) {
            appliedDrillArg = initialDrill
            ActivityDrillDown.parse(initialDrill)?.let(viewModel::applyDrillDown)
        }
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // What the search box and the chips show: set at once, while the rows below are still being found.
    val filters by viewModel.filters.collectAsStateWithLifecycle()
    val labels by viewModel.labels.collectAsStateWithLifecycle()
    val labelLinks by viewModel.labelLinks.collectAsStateWithLifecycle()
    // Label names per transaction for the row line (up to two are shown).
    val labelNamesByTx = remember(labels, labelLinks) {
        val nameById = labels.associate { it.id to it.name }
        com.xemmy.mmbank.domain.label.LabelRules.byTransaction(labelLinks)
            .mapValues { (_, ids) -> ids.mapNotNull(nameById::get).sorted() }
    }
    val spendSummary by viewModel.spendSummaryState.collectAsStateWithLifecycle()
    val uncategorizedCount by viewModel.uncategorizedCount.collectAsStateWithLifecycle()
    // Tabby split checkouts waiting for "Create plan" (see TabbySplitReview).
    val splitReview: com.xemmy.mmbank.ui.screens.paylater.TabbySplitReviewViewModel =
        androidx.lifecycle.viewmodel.compose.viewModel(factory = AppViewModelProvider.Factory)
    val splitCandidates by splitReview.candidates.collectAsStateWithLifecycle()
    val splitAccountNames by splitReview.accountNames.collectAsStateWithLifecycle()
    val splitPlans by splitReview.plans.collectAsStateWithLifecycle()
    // Payments recorded twice (see CaptureDuplicatesReview).
    val duplicatesReview: CaptureDuplicatesViewModel =
        androidx.lifecycle.viewmodel.compose.viewModel(factory = AppViewModelProvider.Factory)
    val captureDuplicates by duplicatesReview.matches.collectAsStateWithLifecycle()
    var duplicatesOpen by remember { mutableStateOf(false) }
    var splitListOpen by remember { mutableStateOf(false) }
    var splitReviewId by remember { mutableStateOf<Long?>(null) }
    // The open payment's id: the sheet watches the saved row, so in-place edits show at once.
    var selectedId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Long?>(null) }
    // Dynamic-category picker target: set by either an end-to-start swipe (see
    // SwipeToActionBox) or tapping a row's category chip, cleared once a
    // category is picked/created or the picker is dismissed.
    var categoryPickerFor by remember { mutableStateOf<Transaction?>(null) }
    // The payments being asked "Where did it go?"; kept over a restart so the pop-up comes back.
    var moveFor by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<ArrayList<Long>?>(null) }
    val moveSnackbar = com.xemmy.mmbank.ui.util.rememberUndoSnackbar(viewModel.moveEvents)
    // Bulk-mode's own category picker -- applies to every selected id at once,
    // so it's a plain flag rather than a per-transaction target.
    var bulkCategoryPickerOpen by remember { mutableStateOf(false) }

    // Export: the dialog (null = closed, else "selected rows only?"), then the system save
    // dialog. The choice is parked in saveable state because the picker is another activity.
    val exportContext = androidx.compose.ui.platform.LocalContext.current
    val exportStatus by viewModel.exportStatus.collectAsStateWithLifecycle()
    var exportDialogSelectedOnly by remember { mutableStateOf<Boolean?>(null) }
    var pendingExportFormat by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var pendingExportSelectedOnly by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val writeExportTo: (android.net.Uri?) -> Unit = { uri ->
        val format = pendingExportFormat?.let { com.xemmy.mmbank.domain.export.ExportFormat.fromStored(it) }
        pendingExportFormat = null
        if (uri != null && format != null) {
            viewModel.exportTransactions(format, pendingExportSelectedOnly) { text ->
                exportContext.contentResolver.replaceDocument(uri, text.toByteArray(Charsets.UTF_8))
            }
        }
    }
    val csvExportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/csv"),
        writeExportTo,
    )
    val jsonExportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
        writeExportTo,
    )
    LaunchedEffect(exportStatus) {
        exportStatus?.let {
            android.widget.Toast.makeText(exportContext, it, android.widget.Toast.LENGTH_LONG).show()
            viewModel.clearExportStatus()
        }
    }
    exportDialogSelectedOnly?.let { selectedOnly ->
        ExportDialog(
            count = if (selectedOnly) state.selectedTransactionIds.size else state.transactions.size,
            selectedOnly = selectedOnly,
            initialFormat = viewModel.lastExportFormat,
            onDismiss = { exportDialogSelectedOnly = null },
            onConfirm = { format ->
                exportDialogSelectedOnly = null
                pendingExportFormat = format.name
                pendingExportSelectedOnly = selectedOnly
                val name = viewModel.exportFileName(format)
                when (format) {
                    com.xemmy.mmbank.domain.export.ExportFormat.CSV -> csvExportLauncher.launch(name)
                    com.xemmy.mmbank.domain.export.ExportFormat.JSON -> jsonExportLauncher.launch(name)
                }
            },
        )
    }

    // Brand accent for a specific-account filter, reusing the same GlowTone
    // mapping every row already uses for its own origin glow — one source of
    // truth for "what color is this account", not a second hardcoded map.
    val activeAccountGlow = remember(state.filters.account, state.accounts) {
        TransactionFilterEngine.activeAccount(state.filters.account, state.accounts)
            ?.let { account -> GlowTones.forAccountOrigin(account.name, account.bankName) }
            ?.let { tone -> GlowPalette.color(tone) }
    }

    // Fluid header: scrolling the feed up compresses/crossfades the search
    // field and filter chips into a compact bar; scrolling back down at the
    // top of the list re-expands them. All the math lives in FilterBarCollapse
    // (pure Kotlin); this connection only forwards deltas and mirrors the
    // fraction into Compose state.
    val collapse = remember { FilterBarCollapse() }
    var collapseFraction by remember { mutableFloatStateOf(0f) }
    val feedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val consumedY = collapse.onPreScroll(available.y)
                collapseFraction = collapse.fraction
                return Offset(0f, consumedY)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val consumedY = collapse.onPostScroll(available.y)
                collapseFraction = collapse.fraction
                return Offset(0f, consumedY)
            }
        }
    }

    // Standard Material 3 collapse behavior for the Premium hero card, kept
    // separate from the filter header's own hand-rolled FilterBarCollapse
    // above. Attached as the OUTER nestedScroll (on the Scaffold, below) so it
    // gets first claim on upward scroll: the hero collapses away completely
    // before any leftover delta reaches feedScrollConnection to compact the
    // filter header, and expands back in the reverse order on scroll down.
    val heroScrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val heroVisible = !state.isInBulkMode
    // The hero card stops measuring (and so stops updating heightOffsetLimit)
    // whenever it's not shown -- Classic, or bulk mode temporarily hiding it.
    // Without this, a mid-collapse offset from before it disappeared would
    // silently keep eating scroll deltas meant for the list underneath.
    LaunchedEffect(heroVisible) {
        if (!heroVisible) {
            heroScrollBehavior.state.heightOffsetLimit = 0f
            heroScrollBehavior.state.heightOffset = 0f
        }
    }

    // Tapping Activity again goes back to the newest payment, with the summary and filters open.
    val listState = rememberLazyListState()
    val addButton = rememberAddButtonState()
    OnTabReselected(AppTab.ACTIVITY) { animate ->
        listState.backToTop(animate)
        collapse.expand()
        collapseFraction = 0f
        heroScrollBehavior.state.heightOffset = 0f
        addButton.show()
    }

    // Back leaves multi-select instead of leaving the screen.
    androidx.activity.compose.BackHandler(enabled = state.isInBulkMode) { viewModel.exitBulkMode() }

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0),
        modifier = Modifier.nestedScroll(addButton.scrolling).nestedScroll(heroScrollBehavior.nestedScrollConnection),
        // The app root paints the background (theme and Settings → Appearance).
        containerColor = Color.Transparent,
        contentColor = MMTheme.colors.textPrimary,
        snackbarHost = { androidx.compose.material3.SnackbarHost(moveSnackbar) },
        // Not while choosing several rows: the + has nothing to do with them, and it covers their ends.
        floatingActionButton = {
            MMAddButton({ onOpenEditor(null) }, stringResource(R.string.cd_add_transaction), addButton, enabled = !state.isInBulkMode)
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .nestedScroll(feedScrollConnection),
        ) {
            if (state.isInBulkMode) {
                BulkModeBar(
                    selectedCount = state.selectedTransactionIds.size,
                    accounts = state.accounts,
                    knownPersons = state.assignablePersons,
                    // The rows on screen: a move shown as one line is ticked once.
                    onSelectAll = { viewModel.selectAll(state.days.values.flatten().map { it.id }) },
                    onAskWhere = { moveFor = ArrayList(state.selectedTransactionIds) },
                    onCategorize = { bulkCategoryPickerOpen = true },
                    onAssignAccount = { accountId -> viewModel.bulkAssignAccount(accountId) },
                    onAssignPerson = { person -> viewModel.bulkSetPerson(person) },
                    onExclude = { viewModel.bulkSetExcludeFromStats(true) },
                    onHistoryOnly = { viewModel.bulkSetHistoryOnly() },
                    onDelete = { viewModel.bulkDelete() },
                    onDeleteIgnoreSimilar = { viewModel.bulkDeleteAndIgnoreSimilar() },
                    onExport = { exportDialogSelectedOnly = true },
                    onClose = { viewModel.exitBulkMode() },
                )
            } else {
                CompactFilterBar(
                    query = filters.query,
                    filtersActive = filters.active,
                    fraction = collapseFraction,
                    onExpand = {
                        collapse.expand()
                        collapseFraction = 0f
                    },
                )
                if (uncategorizedCount > 0) {
                    UncategorizedBanner(count = uncategorizedCount, onClick = onOpenUncategorizedQueue)
                }
                CaptureDuplicatesBanner(captureDuplicates.size) { duplicatesOpen = true }
                com.xemmy.mmbank.ui.screens.paylater.TabbySplitBanner(splitCandidates) {
                    val single = splitCandidates.singleOrNull()
                    if (single != null) splitReviewId = single.purchase.id else splitListOpen = true
                }
                // What the shown rows add up to, directly above the filter bar.
                if (heroVisible) {
                    Box(
                        Modifier
                            .clipToBounds()
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                heroScrollBehavior.state.heightOffsetLimit = -placeable.height.toFloat()
                                val heroFraction = heroScrollBehavior.state.collapsedFraction.coerceIn(0f, 1f)
                                val visibleHeight = collapsedVisibleHeight(placeable.height, heroFraction)
                                layout(placeable.width, visibleHeight) {
                                    placeable.placeRelative(0, visibleHeight - placeable.height)
                                }
                            }
                            .graphicsLayer { alpha = 1f - heroScrollBehavior.state.collapsedFraction },
                    ) {
                        HeroSpendSummaryCard(
                            state = spendSummary,
                            rangeLabel = dateRangeChipLabel(
                                state.filters.dateRange,
                                TransactionFilterEngine.activeAccount(state.filters.account, state.accounts)?.statementCycleDay,
                                rememberSay(),
                            ),
                            onSetBudget = onOpenBudgets,
                        )
                    }
                }
                Box(
                    Modifier
                        .clipToBounds()
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            collapse.updateRange(placeable.height.toFloat())
                            val visibleHeight = collapsedVisibleHeight(placeable.height, collapseFraction)
                            layout(placeable.width, visibleHeight) {
                                placeable.placeRelative(0, visibleHeight - placeable.height)
                            }
                        }
                        .graphicsLayer { alpha = 1f - collapseFraction },
                ) {
                    Column {
                    TransactionFilterBar(
                        state = state.copy(filters = filters),
                        onQuery = viewModel::setQuery,
                        onDateRange = viewModel::setDateRange,
                        onDirectionFilter = viewModel::setDirectionFilter,
                        onAccountFilter = viewModel::setAccountFilter,
                        onPersonFilter = viewModel::setPersonFilter,
                        onTriageOnly = viewModel::setTriageOnly,
                        onAmountRange = viewModel::setAmountRange,
                        onSourceFilter = viewModel::setSourceFilter,
                        onAnalyticsStatus = viewModel::setAnalyticsStatus,
                        onClear = viewModel::clearFilters,
                        onKindFilter = viewModel::setKindFilter,
                        labels = labels,
                        onToggleLabel = viewModel::toggleLabelFilter,
                        onExport = { exportDialogSelectedOnly = false },
                    )
                    // The category filter has no picker in either bar, so it
                    // is always shown here while active, with a way out.
                    filters.categoryIds?.let { ids ->
                        CategoryFilterRow(
                            label = categoryFilterLabel(ids, state.categories, rememberSay()),
                            onClear = { viewModel.setCategoryFilter(null) },
                        )
                    }
                    }
                }
            }

            if (!state.loaded) {
                LoadingState(Modifier.padding(16.dp))
            } else if (state.transactions.isEmpty()) {
                // Scrolls, so the button stays reachable in a short window or with large text.
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.Center,
                ) {
                    if (state.hasAnyTransactions) {
                        EmptyState(
                            title = stringResource(R.string.activity_no_transactions_match_your_filters),
                            icon = Icons.Filled.Search,
                            actionLabel = stringResource(R.string.activity_clear_filters),
                            onAction = viewModel::clearFilters,
                        )
                    } else {
                        EmptyState(
                            title = stringResource(R.string.activity_empty_title),
                            body = stringResource(R.string.activity_empty_body),
                        )
                    }
                }
            } else {
                // Floating day pills (spec 5.3): a sticky label floats over each day's section.
                val today = rememberCurrentDate()
                val dayTotals by viewModel.dayTotals.collectAsStateWithLifecycle()
                val hideBalances by viewModel.hideBalances.collectAsStateWithLifecycle()
                val categoriesById = remember(state.categories) { state.categories.associateBy { it.id } }
                // Rows fade/slide in on first show and animate as filters add or remove them.
                val reveal = rememberListReveal()
                val listHaptic = LocalHapticFeedback.current
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    // Bottom clearance so the "+" never floats over the last row.
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = com.xemmy.mmbank.ui.theme.MMSpacing.fabClearance),
                ) {
                    state.days.forEach { (day, dayTransactions) ->
                        stickyHeader(key = "day-$day") {
                            DayPill(day = day, today = today, total = dayTotals[day], currency = state.defaultCurrency, hidden = hideBalances)
                        }
                        items(dayTransactions, key = { it.id }) { tx ->
                            Column(motionItem().revealIn(reveal, tx.id).padding(bottom = 8.dp)) {
                                SwipeToActionBox(
                                    tx = tx,
                                    enabled = !state.isInBulkMode,
                                    onToggleExcluded = { viewModel.toggleExcludeFromStats(tx) },
                                    onCategorize = { categoryPickerFor = tx },
                                ) {
                                    ActivityRow(
                                        tx = tx,
                                        accounts = state.accounts,
                                        // Active people only, plus this row's own person if it is an inactive one.
                                        knownPersons = PersonLists.withCurrent(state.assignablePersons, tx.person),
                                        category = categoriesById[tx.categoryId],
                                        bankName = viewModel.bankNameFor(tx.sender, state.senderLabels),
                                        accountFilterTint = activeAccountGlow,
                                        isInBulkMode = state.isInBulkMode,
                                        isSelected = tx.id in state.selectedTransactionIds,
                                        onAssignAccount = { accountId -> viewModel.assignAccount(tx, accountId) },
                                        onAssignPerson = { person -> viewModel.setPerson(tx.id, person) },
                                        onOpenCategoryPicker = { categoryPickerFor = tx },
                                        onToggleExcluded = { viewModel.toggleExcludeFromStats(tx) },
                                        onClick = { selectedId = tx.id },
                                        onLongPress = {
                                            listHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            viewModel.enterBulkMode(tx.id)
                                        },
                                        onToggleSelected = { viewModel.toggleSelected(tx.id) },
                                        labelNames = labelNamesByTx[tx.id].orEmpty(),
                                        arrival = state.arrivals[tx.id],
                                        onAskWhere = { moveFor = arrayListOf(tx.id) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    moveFor?.let { ids ->
        MoveDialog(
            ids = ids,
            transactions = viewModel,
            onCancel = { moveFor = null },
            onDone = { moveFor = null },
            // "Someone else" is spending: its category is the next question.
            onSomeoneElse = {
                moveFor = null
                if (ids.size == 1) categoryPickerFor = state.transactions.firstOrNull { it.id == ids.first() }
            },
        )
    }

    categoryPickerFor?.let { tx ->
        CategoryPickerBottomSheet(
            categories = state.categories,
            currency = state.defaultCurrency,
            onSelect = { category ->
                viewModel.setCategoryId(tx, category.id)
                categoryPickerFor = null
            },
            onCreateNew = { name, colorHex, icon, cap, parentId ->
                viewModel.createAndAssignCategory(tx, name, colorHex, icon, cap, parentId)
                categoryPickerFor = null
            },
            onDismiss = { categoryPickerFor = null },
            preferIncome = tx.direction == TransactionDirection.CREDIT,
        )
    }

    if (bulkCategoryPickerOpen) {
        CategoryPickerBottomSheet(
            categories = state.categories,
            currency = state.defaultCurrency,
            onSelect = { category ->
                viewModel.bulkSetCategoryId(category.id)
                bulkCategoryPickerOpen = false
            },
            onCreateNew = { name, colorHex, icon, cap, parentId ->
                viewModel.bulkCreateAndAssignCategory(name, colorHex, icon, cap, parentId)
                bulkCategoryPickerOpen = false
            },
            onDismiss = { bulkCategoryPickerOpen = false },
        )
    }

    if (duplicatesOpen && captureDuplicates.isNotEmpty()) {
        CaptureDuplicatesDialog(
            matches = captureDuplicates,
            bankName = { sender -> viewModel.bankNameFor(sender, state.senderLabels) },
            onMerge = duplicatesReview::merge,
            onMergeAll = duplicatesReview::mergeAll,
            onNotADuplicate = duplicatesReview::dismiss,
            onDismiss = { duplicatesOpen = false },
        )
    }

    val reviewedSplit = splitReviewId?.let { id -> splitCandidates.firstOrNull { it.purchase.id == id } }
    if (reviewedSplit != null) {
        com.xemmy.mmbank.ui.screens.paylater.TabbySplitReviewDialog(
            candidate = reviewedSplit,
            accountNames = splitAccountNames,
            plans = splitPlans,
            onCreate = { count, mode, markMissingPaid, paidFrom ->
                splitReviewId = null
                splitReview.create(reviewedSplit, count, mode, markMissingPaid, paidFrom)
            },
            onNotASplit = { splitReviewId = null; splitReview.dismiss(reviewedSplit) },
            onDismiss = { splitReviewId = null },
        )
    } else if (splitListOpen && splitCandidates.isNotEmpty()) {
        com.xemmy.mmbank.ui.screens.paylater.TabbySplitListDialog(
            candidates = splitCandidates,
            onOpen = { splitReviewId = it.purchase.id },
            onCreateAll = { mode -> splitListOpen = false; splitReview.createAll(splitCandidates, mode) },
            onDismiss = { splitListOpen = false },
        )
    }

    selectedId?.let { id ->
        TransactionDetailHost(
            transactionId = id,
            onClose = { selectedId = null },
            onOpenEditor = onOpenEditor,
            onOpenMerchant = onOpenMerchant,
            onSplitWithPayLater = onSplitWithPayLater,
            viewModel = viewModel,
        )
    }
}

/**
 * Floating sticky-header day pill (spec 5.3): a small translucent pill that
 * hovers over its section while scrolling, labeling the calendar day below it.
 */
@Composable
private fun DayPill(
    day: LocalDate,
    today: LocalDate,
    total: com.xemmy.mmbank.domain.report.DayTotal? = null,
    currency: String = "",
    hidden: Boolean = false,
) {
    val colors = MMTheme.colors
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(colors.surfaceRaised, CircleShape)
                .border(1.dp, colors.borderSubtle, CircleShape)
                .padding(horizontal = 12.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                dayPillLabel(day, today, rememberSay()),
                color = colors.textSecondary,
                style = MaterialTheme.typography.labelSmall,
            )
            if (total != null && total.netSign != 0) {
                Text(
                    com.xemmy.mmbank.ui.util.dayTotalLabel(total, currency, hidden),
                    color = colors.textPrimary,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

/**
 * Contextual bar shown in place of the filter header while the Transactions
 * screen is in bulk-edit mode: selection count, Select All, and the bulk
 * actions (Categorize / Account / Person, plus Exclude / Delete tucked into
 * a "More" overflow), plus a close button to drop back to the normal filter
 * header.
 */
@Composable
private fun BulkModeBar(
    selectedCount: Int,
    accounts: List<Account>,
    knownPersons: List<String>,
    onSelectAll: () -> Unit,
    onAskWhere: () -> Unit,
    onCategorize: () -> Unit,
    onAssignAccount: (Long?) -> Unit,
    onAssignPerson: (String?) -> Unit,
    onExclude: () -> Unit,
    onHistoryOnly: () -> Unit,
    onDelete: () -> Unit,
    onDeleteIgnoreSimilar: () -> Unit,
    onExport: () -> Unit,
    onClose: () -> Unit,
) {
    var accountMenuOpen by remember { mutableStateOf(false) }
    var personMenuOpen by remember { mutableStateOf(false) }
    var newPersonOpen by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var deleteConfirmOpen by remember { mutableStateOf(false) }
    val hasSelection = selectedCount > 0
    Surface(color = MMTheme.colors.canvas, modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_exit_bulk_mode))
            }
            Text(
                stringResource(R.string.activity_selected, selectedCount),
                style = MaterialTheme.typography.labelLarge,
                color = MMTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onSelectAll) {
                Icon(Icons.Filled.DoneAll, contentDescription = stringResource(R.string.cd_select_all))
            }
            IconButton(onClick = onCategorize, enabled = hasSelection) {
                Icon(Icons.Filled.CategoryIcon, contentDescription = stringResource(R.string.cd_categorize_selected))
            }
            Box {
                IconButton(onClick = { accountMenuOpen = true }, enabled = hasSelection) {
                    Icon(Icons.Filled.AccountBalanceWallet, contentDescription = stringResource(R.string.cd_assign_account_to_selected))
                }
                DropdownMenu(expanded = accountMenuOpen, onDismissRequest = { accountMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.transactions_unassigned)) },
                        onClick = { accountMenuOpen = false; onAssignAccount(null) },
                    )
                    accounts.forEach { account ->
                        DropdownMenuItem(
                            text = { Text(account.name) },
                            onClick = { accountMenuOpen = false; onAssignAccount(account.id) },
                        )
                    }
                }
            }
            Box {
                IconButton(onClick = { personMenuOpen = true }, enabled = hasSelection) {
                    Icon(Icons.Filled.Person, contentDescription = stringResource(R.string.cd_assign_person_to_selected))
                }
                DropdownMenu(expanded = personMenuOpen, onDismissRequest = { personMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.transactions_nobody)) },
                        onClick = { personMenuOpen = false; onAssignPerson(null) },
                    )
                    knownPersons.forEach { person ->
                        DropdownMenuItem(
                            text = { Text(person) },
                            onClick = { personMenuOpen = false; onAssignPerson(person) },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.transactions_new_person)) },
                        onClick = { personMenuOpen = false; newPersonOpen = true },
                    )
                }
            }
            Box {
                IconButton(onClick = { moreMenuOpen = true }, enabled = hasSelection) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.cd_more_bulk_actions))
                }
                DropdownMenu(expanded = moreMenuOpen, onDismissRequest = { moreMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.move_title_to)) },
                        onClick = { moreMenuOpen = false; onAskWhere() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.transactions_export_selected)) },
                        onClick = { moreMenuOpen = false; onExport() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.transaction_editor_exclude_from_analytics)) },
                        onClick = { moreMenuOpen = false; onExclude() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.transactions_mark_as_history_only)) },
                        onClick = { moreMenuOpen = false; onHistoryOnly() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bills_delete)) },
                        onClick = { moreMenuOpen = false; deleteConfirmOpen = true },
                    )
                }
            }
        }
    }
    if (newPersonOpen) {
        NewPersonDialog(
            onDismiss = { newPersonOpen = false },
            onSave = { person -> newPersonOpen = false; onAssignPerson(person) },
        )
    }
    if (deleteConfirmOpen) {
        DeleteWithIgnoreDialog(
            title = pluralStringResource(R.plurals.delete_transactions_title, selectedCount.toInt(), selectedCount.toInt()),
            // Bulk can't know which messages are captured, so the option is
            // always offered; manual entries simply have no text to mute.
            rawMessage = "bulk",
            merchant = null,
            onDelete = { deleteConfirmOpen = false; onDelete() },
            onDeleteIgnoreSimilar = { deleteConfirmOpen = false; onDeleteIgnoreSimilar() },
            onDeleteIgnoreKeyword = null,
            onDismiss = { deleteConfirmOpen = false },
        )
    }
}

/**
 * The compact top app bar the filter header crossfades into on scroll: a thin
 * tappable strip echoing the active query/filters. Its height and alpha track
 * the collapse [fraction], so it grows in exactly as the full bar compresses
 * out; tapping it snaps the full bar back open.
 */
@Composable
private fun CompactFilterBar(
    query: String,
    filtersActive: Boolean,
    fraction: Float,
    onExpand: () -> Unit,
) {
    if (fraction <= 0f) return
    Surface(
        color = MMTheme.colors.canvas,
        modifier = Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val visibleHeight = (placeable.height * fraction).roundToInt()
                layout(placeable.width, visibleHeight) {
                    placeable.placeRelative(0, visibleHeight - placeable.height)
                }
            }
            .graphicsLayer { alpha = fraction },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .clickable(onClick = onExpand)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Icon(
                Icons.Filled.Search,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                when {
                    query.isNotBlank() -> "“$query”"
                    filtersActive -> stringResource(R.string.activity_filters_active)
                    else -> stringResource(R.string.activity_search_filters)
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.Filled.ExpandMore,
                contentDescription = stringResource(R.string.cd_expand_filters),
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Asks which format to export in, and warns the file is plain text. [count] is how many rows go
 * out: the filtered list, or just the bulk selection.
 */
@Composable
private fun ExportDialog(
    count: Int,
    selectedOnly: Boolean,
    initialFormat: com.xemmy.mmbank.domain.export.ExportFormat,
    onDismiss: () -> Unit,
    onConfirm: (com.xemmy.mmbank.domain.export.ExportFormat) -> Unit,
) {
    var format by remember { mutableStateOf(initialFormat) }
    MMAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluralStringResource(R.plurals.export_transactions_title, count, count)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (selectedOnly) stringResource(R.string.activity_only_the_rows_you_ticked) else stringResource(R.string.activity_exactly_what_activity_shows_now_with_you),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                com.xemmy.mmbank.domain.export.ExportFormat.entries.forEach { option ->
                    MMRadioRow(
                        label = option.label,
                        selected = format == option,
                        onClick = { format = option },
                        supporting = when (option) {
                            com.xemmy.mmbank.domain.export.ExportFormat.CSV -> stringResource(R.string.export_csv_about)
                            com.xemmy.mmbank.domain.export.ExportFormat.JSON -> stringResource(R.string.export_json_about)
                        },
                    )
                }
                Text(
                    stringResource(R.string.activity_the_file_is_not_encrypted_or_password_pr),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(format) }) { Text(stringResource(R.string.transactions_choose_where_to_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

/**
 * "Dining" / "Food + 1 more" -- the parent first when a sub-category tree was selected. The "no
 * category" id reads as "Uncategorized", and adds nothing when a category of that name is in the set.
 */
internal fun categoryFilterLabel(ids: Set<Long>, categories: List<com.xemmy.mmbank.domain.model.Category>, say: Say = Say.English): String {
    val chosen = categories.filter { it.id in ids }
    val noCategory = ActivityFilters.NO_CATEGORY_ID in ids
    if (chosen.isEmpty()) {
        return if (noCategory) say("transaction_detail_uncategorized", "Uncategorized") else say("activity_selected_categories", "Selected categories")
    }
    val root = chosen.firstOrNull { c -> c.parentCategoryId == null || c.parentCategoryId !in ids } ?: chosen.first()
    val noCategoryIsCovered = chosen.any { it.name.equals("Uncategorized", ignoreCase = true) }
    val others = chosen.size - 1 + if (noCategory && !noCategoryIsCovered) 1 else 0
    return if (others == 0) root.name else say("activity_category_and_more", "%1\$s + %2\$s more", root.name, others)
}

@Composable
private fun CategoryFilterRow(label: String, onClear: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterBarChip(
            selected = true,
            onClick = onClear,
            label = stringResource(R.string.activity_category, label),
            icon = Icons.Filled.CategoryIcon,
        )
    }
}

/**
 * Filter chip of the Activity filter header: at least 32dp tall, growing with the text size.
 * Hand-rolled, rather than MMFilterChip, so the 48dp touch target doesn't add its own spacing.
 */
@Composable
internal fun FilterBarChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    val colors = MMTheme.colors
    val shape = MaterialTheme.shapes.extraSmall
    val background = if (selected) colors.secondaryContainer else Color.Transparent
    val border = if (selected) colors.secondaryContainer else colors.borderControl
    val labelColor = if (selected) colors.onSecondaryContainer else colors.textSecondary
    Row(
        modifier = Modifier
            .heightIn(min = 32.dp)
            .clip(shape)
            .background(background, shape)
            .border(1.dp, border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp), tint = labelColor)
        }
        Text(
            label,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = labelColor,
            maxLines = 1,
        )
    }
}

/**
 * Glass search field, 48dp tall and taller with large text. A BasicTextField with a hand-built decoration
 * box, because OutlinedTextField's 56dp minimum and 16dp vertical padding
 * can't be reduced without clipping.
 */
@Composable
internal fun CompactSearchField(
    query: String,
    onQuery: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MMTheme.colors
    val shape = MaterialTheme.shapes.small
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    BasicTextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        // The list follows every letter, so the key only puts the keyboard away.
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.textPrimary),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(colors.surface, shape)
            .border(
                1.dp,
                if (focused) colors.accent else colors.borderControl,
                shape,
            )
            .onFocusChanged { focused = it.isFocused },
        decorationBox = { innerTextField ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(start = 12.dp, end = if (query.isEmpty()) 12.dp else 0.dp),
            ) {
                Icon(
                    Icons.Filled.Search,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = colors.textSecondary,
                )
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            stringResource(R.string.activity_search_merchant_bank_amount),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
                if (query.isNotEmpty()) {
                    Box(
                        Modifier.size(48.dp).clickable(role = Role.Button) { onQuery("") },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = stringResource(R.string.cd_clear_search),
                            modifier = Modifier.size(18.dp),
                            tint = colors.textSecondary,
                        )
                    }
                }
            }
        },
    )
}

/** Field colors: surface fill, control/accent border — shared by every OutlinedTextField in the glass dialogs. */
@Composable
internal fun glassFieldColors() = OutlinedTextFieldDefaults.colors(
    unfocusedContainerColor = MMTheme.colors.surface,
    focusedContainerColor = MMTheme.colors.surface,
    unfocusedBorderColor = MMTheme.colors.borderControl,
    focusedBorderColor = MMTheme.colors.accent,
)

/** Short human label for a capture source in the filter UI. */
@Composable
internal fun sourceLabel(source: TransactionSource): String = stringResource(sourceLabelRes(source))

/** Min/max amount bounds; either side may be left blank for an open threshold. */
@Composable
internal fun AmountRangeDialog(
    currentMin: java.math.BigDecimal?,
    currentMax: java.math.BigDecimal?,
    onDismiss: () -> Unit,
    onApply: (java.math.BigDecimal?, java.math.BigDecimal?) -> Unit,
) {
    var minText by remember { mutableStateOf(currentMin?.let(AmountInput::fieldText).orEmpty()) }
    var maxText by remember { mutableStateOf(currentMax?.let(AmountInput::fieldText).orEmpty()) }
    val min = AmountInput.parse(minText)
    val max = AmountInput.parse(maxText)
    val minValid = minText.isBlank() || min != null
    val maxValid = maxText.isBlank() || max != null

    MMAlertDialog(
        onDismissRequest = onDismiss,
        form = true,
        title = { Text(stringResource(R.string.transactions_filter_by_amount)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.activity_leave_a_field_blank_for_an_open_bound_e),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = minText,
                        onValueChange = { minText = sanitizeMoneyInput(it) },
                        label = { Text(stringResource(R.string.transactions_min)) },
                        singleLine = true,
                        keyboardOptions = MMKeyboard.Decimal,
                        isError = !minValid,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = maxText,
                        onValueChange = { maxText = sanitizeMoneyInput(it) },
                        label = { Text(stringResource(R.string.transactions_max)) },
                        singleLine = true,
                        keyboardOptions = MMKeyboard.Decimal.last(),
                        isError = !maxValid,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = minValid && maxValid,
                onClick = { onApply(min, max) },
            ) { Text(stringResource(R.string.transactions_apply)) }
        },
        dismissButton = {
            TextButton(onClick = { onApply(null, null) }) { Text(stringResource(R.string.backup_diagnostics_clear)) }
        },
    )
}

/** Sign-based tone of a row's amount, deciding which color the figure renders in. */
internal enum class AmountTone { NEGATIVE, POSITIVE, NEUTRAL }

/**
 * Amounts store magnitude and [TransactionDirection] carries the sign, so a
 * DEBIT reads as negative money and a CREDIT as positive; a zero amount is
 * neutral either way and keeps the default text color.
 */
internal fun amountTone(amount: java.math.BigDecimal, direction: TransactionDirection): AmountTone = when {
    amount.signum() == 0 -> AmountTone.NEUTRAL
    direction == TransactionDirection.CREDIT -> AmountTone.POSITIVE
    else -> AmountTone.NEGATIVE
}

/** Which design-system money tone an [AmountTone] renders in: out / in / neutral. */
internal fun AmountTone.toMoneyTone(): MoneyTone = when (this) {
    AmountTone.NEGATIVE -> MoneyTone.OUT
    AmountTone.POSITIVE -> MoneyTone.IN
    AmountTone.NEUTRAL -> MoneyTone.NEUTRAL
}

/** Visible height of a collapsing section; never negative (Compose rejects negative layout sizes). */
internal fun collapsedVisibleHeight(fullHeight: Int, fraction: Float): Int {
    val f = if (fraction.isNaN()) 0f else fraction.coerceIn(0f, 1f)
    return (fullHeight * (1f - f)).roundToInt().coerceIn(0, fullHeight.coerceAtLeast(0))
}

/** Quick actions (split with Tabby, add to subscription) apply to saved spending debits. */
internal fun isSplittable(tx: Transaction): Boolean =
    tx.direction == TransactionDirection.DEBIT && tx.kind == TransactionKind.SPEND && tx.id != 0L

/**
 * Whether [tx] offers "Split with Pay Later": not a row that is in a split already ([splitLine]), and
 * never one of Tabby's own payments, which is part of a split, not something to split.
 */
internal fun offersSplit(tx: Transaction, splitLine: String?): Boolean =
    isSplittable(tx) && splitLine == null &&
        PayLaterCapture.of(tx.rawMessage, tx.sender) != PayLaterCapture.Message.PAYMENT

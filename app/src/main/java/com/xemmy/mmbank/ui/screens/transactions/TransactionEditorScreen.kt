package com.xemmy.mmbank.ui.screens.transactions

import com.xemmy.mmbank.domain.paylater.PayLaterCapture
import com.xemmy.mmbank.ui.components.PickDateDialog
import com.xemmy.mmbank.ui.designsystem.DialogKind
import com.xemmy.mmbank.ui.designsystem.MMAlertDialog
import com.xemmy.mmbank.ui.designsystem.MMButtonRow
import com.xemmy.mmbank.ui.designsystem.MMDialog
import com.xemmy.mmbank.ui.designsystem.MMKeyboard
import com.xemmy.mmbank.ui.designsystem.MMSwitchRow
import com.xemmy.mmbank.ui.designsystem.MMTextDialog
import com.xemmy.mmbank.ui.designsystem.last
import com.xemmy.mmbank.ui.designsystem.sanitizeMoneyInput
import com.xemmy.mmbank.ui.theme.MMSpacing
import androidx.compose.foundation.layout.PaddingValues
import com.xemmy.mmbank.ui.util.assignmentReason
import com.xemmy.mmbank.ui.util.repeatLabel
import com.xemmy.mmbank.ui.util.kindLabel
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.ui.util.messageText
import com.xemmy.mmbank.R
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.domain.usecase.ShopSuggestions
import com.xemmy.mmbank.ui.designsystem.MMAssistChip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.domain.categorize.TypedCategory
import com.xemmy.mmbank.domain.ledger.TransferLegs
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.AssignmentSource
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.people.PersonLists
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.components.AiParsingIndicator
import com.xemmy.mmbank.ui.components.CategoryPickerBottomSheet
import com.xemmy.mmbank.ui.components.CurrencyField
import com.xemmy.mmbank.ui.designsystem.ListRow
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMFieldPair
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.AmountInput
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.launch

/**
 * One full-screen page to add a transaction (`id` null / -1) or edit a saved one. Replaces the two
 * stacked pop-ups: real date and time pickers, input that survives rotation, and a discard prompt.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionEditorScreen(
    transactionId: Long?,
    onClose: () -> Unit,
    /** Set by "Log payment" on a bill: prefills the form, and saving also advances that bill. */
    billId: Long? = null,
    /** "Split with Pay Later" on a saved purchase: opens the plan form prefilled from it. */
    onSplitWithPayLater: (Long) -> Unit = {},
    viewModel: TransactionsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.detailContext.collectAsStateWithLifecycle()
    val isEdit = transactionId != null && transactionId > 0
    // For an edit, wait for the saved row; a row deleted meanwhile just closes the page.
    val loaded by produceState<LoadState>(LoadState.Loading, transactionId) {
        value = if (!isEdit) {
            LoadState.Ready(null, emptySet(), billId?.let { viewModel.loadBill(it) }, viewModel.defaultAccountId())
        } else {
            viewModel.loadTransaction(transactionId!!)?.let { LoadState.Ready(it, viewModel.labelIdsOf(it.id), null) } ?: LoadState.Missing
        }
    }
    when (val l = loaded) {
        LoadState.Loading -> MMScaffold(title = stringResource(R.string.activity_transaction), onBack = onClose) { }
        LoadState.Missing -> LaunchedEffect(Unit) { onClose() }
        is LoadState.Ready -> EditorBody(l.transaction, l.labelIds, l.bill, l.defaultAccountId, state, viewModel, onClose, onSplitWithPayLater)
    }
}

private sealed interface LoadState {
    data object Loading : LoadState
    data object Missing : LoadState
    data class Ready(
        val transaction: Transaction?,
        val labelIds: Set<Long>,
        val bill: com.xemmy.mmbank.domain.model.Bill?,
        val defaultAccountId: Long? = null,
    ) : LoadState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorBody(
    existing: Transaction?,
    existingLabelIds: Set<Long>,
    bill: com.xemmy.mmbank.domain.model.Bill?,
    defaultAccountId: Long?,
    state: DetailSheetContext,
    viewModel: TransactionsViewModel,
    onClose: () -> Unit,
    onSplitWithPayLater: (Long) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val isEdit = existing != null
    val allLabels by viewModel.labels.collectAsStateWithLifecycle()
    val initial = remember(existing) {
        TransactionEditorForm.initial(
            existing, viewModel.defaultCurrency, zone, LocalDateTime.now(), existingLabelIds,
            prefill = bill?.let(com.xemmy.mmbank.domain.bills.RepeatPlanner::prefillFor),
            defaultAccountId = defaultAccountId,
            defaultPerson = viewModel.defaultPerson,
        )
    }
    var form by rememberSaveable(
        stateSaver = listSaver<TransactionEditorForm, Any?>(
            save = { it.toSaveable() },
            restore = { TransactionEditorForm.fromSaveable(it) ?: initial },
        ),
    ) { mutableStateOf(initial) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    var saving by remember { mutableStateOf(false) }
    var discardOpen by rememberSaveable { mutableStateOf(false) }
    var datePickerOpen by rememberSaveable { mutableStateOf(false) }
    var timePickerOpen by rememberSaveable { mutableStateOf(false) }
    var categorySheetOpen by rememberSaveable { mutableStateOf(false) }
    var deleteOpen by rememberSaveable { mutableStateOf(false) }
    var subscriptionPickerOpen by rememberSaveable { mutableStateOf(false) }

    val accounts = state.accounts
    val transferMode = form.transferMode(isEdit)
    val valid = form.valid(accounts, isEdit, zone)
    val dirty = form != initial
    val persons = if (existing != null) PersonLists.withCurrent(state.people, existing.person) else state.people

    val suggestedCategory by produceState<TypedCategory.Found?>(null, form.merchant, state.categories) {
        value = viewModel.categoryFor(form.merchant)
    }
    val effectiveCategoryId = form.categoryOverride ?: suggestedCategory?.categoryId
    val effectiveCategory = state.categories.firstOrNull { it.id == effectiveCategoryId }

    val amountFocus = remember { FocusRequester() }
    val merchantFocus = remember { FocusRequester() }
    // A new payment opens ready for its amount; one logged from a bill comes with it.
    LaunchedEffect(Unit) { if (!isEdit && form.amount.isBlank()) runCatching { amountFocus.requestFocus() } }
    var typingShop by remember { mutableStateOf(false) }
    val shops by produceState(emptyList<ShopSuggestions.Shop>(), form.direction(existing)) {
        value = viewModel.shopsUsed(form.direction(existing))
    }

    fun close() {
        if (dirty && !saving) discardOpen = true else onClose()
    }
    BackHandler(enabled = true) { close() }

    /** Runs [write] and leaves once it worked. After a failure the page stays, with everything typed on it. */
    fun leaveAfter(write: () -> kotlinx.coroutines.Deferred<Result<Unit>>) {
        if (saving) return
        saving = true
        scope.launch {
            if (write().await().isSuccess) onClose() else saving = false
        }
    }

    fun save() {
        if (!valid || saving) return
        saving = true
        val value = form.amountValue ?: return
        scope.launch {
            // Asked again rather than read off the page: Save can come right after the last letter.
            val suggested = if (form.categoryOverride == null) viewModel.categoryFor(form.merchant) else null
            val categoryId = form.categoryOverride ?: suggested?.categoryId
            val draft = form.transferDraft(accounts, isEdit, zone)
            val write = if (transferMode && draft != null) {
                viewModel.addTransfer(draft)
            } else if (existing != null) {
                viewModel.updateTransaction(
                    existing, value, form.currency.trim().uppercase(), form.direction(existing),
                    form.merchant.trim().takeIf { it.isNotBlank() }, form.accountId, form.person, categoryId,
                    form.timestamp(zone), form.excludeFromStats, form.kind,
                    form.note, form.labelIds,
                )
            } else {
                viewModel.addManual(
                    value, form.currency.trim().uppercase(), form.direction(null),
                    form.merchant.trim().takeIf { it.isNotBlank() }, form.accountId, form.person, categoryId,
                    form.timestamp(zone), form.excludeFromStats, form.kind,
                    form.note, form.labelIds,
                    categorySource = suggested?.source ?: AssignmentSource.USER,
                )
            }
            if (write.await().isFailure) {
                saving = false
                return@launch
            }
            // A repeat is a reminder only; it never writes ledger rows (captured payments would count twice).
            if (!isEdit && !transferMode) {
                com.xemmy.mmbank.domain.bills.RepeatPlanner.billFor(
                    repeat = form.repeat, name = form.merchant, fallbackName = form.kind.label, amount = value,
                    currency = form.currency, date = form.date, zone = zone, createdAtMillis = System.currentTimeMillis(),
                )?.let { viewModel.createRepeatBill(it) }
            }
            if (bill != null) viewModel.markBillPaid(bill.id, form.timestamp(zone))
            // A short confirm tick: the save landed (haptics follow the phone's touch-feedback setting).
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            onClose()
        }
    }

    MMScaffold(
        title = if (isEdit) stringResource(R.string.cd_edit_transaction) else stringResource(R.string.cd_add_transaction),
        onBack = { close() },
        actions = { TextButton(enabled = valid && !saving, onClick = ::save) { Text(stringResource(R.string.preferences_save)) } },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!isEdit && viewModel.aiParsingConfigured) {
                AiPasteSection(viewModel) { amount, currency, merchant, kind ->
                    form = form.copy(amount = amount, currency = currency, merchant = merchant, kind = kind)
                }
            }

            if (existing != null && isSplittable(existing)) {
                // Tabby's own purchase is split from its sheet, where the review finds its payments.
                val splitLine by produceState<String?>(null, existing.id) { value = viewModel.payLaterLineFor(existing) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (offersSplit(existing, splitLine) && PayLaterCapture.of(existing.rawMessage, existing.sender) == null) {
                        MMOutlinedButton(onClick = { onSplitWithPayLater(existing.id) }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.transaction_editor_split_with_pay_later))
                        }
                    }
                    MMOutlinedButton(onClick = { subscriptionPickerOpen = true }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.subscription_manual_ui_add_to_subscription))
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                editorKindsFor(existing?.kind).forEach { entry ->
                    MMFilterChip(
                        label = kindLabel(entry),
                        selected = form.kind == entry,
                        onClick = { form = if (isEdit) form.copy(kind = entry) else form.choose(entry, accounts) },
                    )
                }
            }
            Text(kindHint(form.kind, transferMode, rememberSay()), style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.textSecondary)

            val amountField: @Composable (Modifier) -> Unit = { fieldModifier ->
                OutlinedTextField(
                    value = form.amount,
                    onValueChange = { form = form.copy(amount = sanitizeMoneyInput(it)) },
                    label = { Text(stringResource(R.string.subscription_manual_ui_amount)) },
                    textStyle = MaterialTheme.typography.headlineSmall,
                    singleLine = true,
                    keyboardOptions = MMKeyboard.Decimal,
                    // Next goes past the currency to the shop, which is what comes after the amount.
                    keyboardActions = KeyboardActions(
                        onNext = { if (transferMode) defaultKeyboardAction(ImeAction.Next) else runCatching { merchantFocus.requestFocus() } },
                    ),
                    isError = form.amount.isNotBlank() && form.amountValue == null,
                    modifier = fieldModifier.fillMaxWidth().focusRequester(amountFocus),
                )
            }
            if (transferMode) {
                amountField(Modifier)
            } else {
                MMFieldPair(
                    first = amountField,
                    second = { CurrencyField(form.currency, onPick = { code -> form = form.copy(currency = code) }, modifier = it) },
                    firstWeight = 0.62f,
                )
            }
            OutlinedTextField(
                value = form.merchant,
                onValueChange = { form = form.copy(merchant = it) },
                label = { Text(if (transferMode) stringResource(R.string.activity_description_optional) else stringResource(R.string.activity_merchant_description_optional)) },
                singleLine = true,
                keyboardOptions = MMKeyboard.Name.last(),
                modifier = Modifier.fillMaxWidth().focusRequester(merchantFocus).onFocusChanged { typingShop = it.isFocused },
            )
            if (typingShop && !transferMode) {
                val offered = remember(shops, form.merchant) { ShopSuggestions.matching(shops, form.merchant) }
                ShopSuggestionChips(offered) { name ->
                    form = form.copy(merchant = name)
                    focusManager.clearFocus()
                }
            }

            if (transferMode) {
                TransferSection(form, accounts, isEdit, zone) { form = it }
            }

            OutlinedTextField(
                value = form.note,
                onValueChange = { form = form.copy(note = it) },
                label = { Text(stringResource(R.string.transaction_editor_note_optional)) },
                minLines = 2,
                keyboardOptions = MMKeyboard.Sentence,
                modifier = Modifier.fillMaxWidth(),
            )
            if (!transferMode) {
                LabelPicker(
                    allLabels = allLabels,
                    selected = form.labelIds,
                    onToggle = { id -> form = form.copy(labelIds = if (id in form.labelIds) form.labelIds - id else form.labelIds + id) },
                    onCreate = { name ->
                        scope.launch { viewModel.createLabel(name)?.let { created -> form = form.copy(labelIds = form.labelIds + created.id) } }
                    },
                )
            }

            MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = MMSpacing.xs)) {
                if (!transferMode) {
                    PickerRow(
                        title = stringResource(R.string.transaction_detail_account),
                        value = accounts.firstOrNull { it.id == form.accountId }?.name ?: stringResource(R.string.transactions_unassigned),
                        options = listOf<Account?>(null) + accounts,
                        label = { it?.name ?: stringResource(R.string.transactions_unassigned) },
                        onPick = { form = form.copy(accountId = it?.id) },
                    )
                    ListRow(
                        title = stringResource(R.string.transaction_detail_category),
                        subtitle = effectiveCategory?.let {
                            joinText(
                                listOfNotNull(
                                    "${it.icon} ${it.name}",
                                    stringResource(R.string.activity_auto).takeIf { form.categoryOverride == null },
                                ),
                            )
                        } ?: stringResource(R.string.transaction_detail_uncategorized),
                        onClick = { categorySheetOpen = true },
                    )
                }
                if (!isEdit && !transferMode) {
                    PickerRow(
                        title = stringResource(R.string.activity_repeat),
                        value = repeatLabel(form.repeat),
                        options = com.xemmy.mmbank.domain.bills.Repeat.entries,
                        label = { repeatLabel(it) },
                        onPick = { form = form.copy(repeat = it) },
                    )
                }
                ListRow(title = stringResource(R.string.activity_date), subtitle = rememberDateText().weekdayDate(form.date), onClick = { datePickerOpen = true })
                ListRow(title = stringResource(R.string.activity_time), subtitle = rememberDateText().time(form.time), onClick = { timePickerOpen = true })
                PickerRow(
                    title = stringResource(R.string.transaction_detail_person),
                    value = form.person ?: stringResource(R.string.transactions_nobody),
                    options = listOf<String?>(null) + persons,
                    label = { it ?: stringResource(R.string.transactions_nobody) },
                    onPick = { form = form.copy(person = it) },
                )
            }
            if (!transferMode && form.categoryOverride != null) {
                TextButton(onClick = { form = form.copy(categoryOverride = null) }) { Text(stringResource(R.string.transaction_editor_reset_category_to_auto)) }
            }
            if (existing != null && existing.categoryId != null && form.categoryOverride == existing.categoryId) {
                assignmentReason(existing.categorySource, rememberSay())?.let {
                    Text(stringResource(R.string.editor_category_reason, it), style = MaterialTheme.typography.labelSmall, color = MMTheme.colors.textSecondary)
                }
            }
            if (existing != null && form.person != null && form.person == existing.person) {
                assignmentReason(existing.personSource, rememberSay())?.let {
                    Text(stringResource(R.string.editor_person_reason, it), style = MaterialTheme.typography.labelSmall, color = MMTheme.colors.textSecondary)
                }
            }
            if (existing != null && existing.refundOfId != null && existing.kind == TransactionKind.REFUND) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.activity_matched_to_an_earlier_purchase_from_this),
                        style = MaterialTheme.typography.labelSmall,
                        color = MMTheme.colors.textSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { leaveAfter { viewModel.unlinkRefund(existing) } }) { Text(stringResource(R.string.transaction_editor_not_a_refund)) }
                }
            }

            if (!transferMode) {
                HorizontalDivider(color = MMTheme.colors.borderSubtle)
                MMSwitchRow(
                    stringResource(R.string.transaction_editor_exclude_from_analytics),
                    checked = form.excludeFromStats,
                    onCheckedChange = { form = form.copy(excludeFromStats = it) },
                    supporting = stringResource(R.string.transaction_editor_kept_in_the_ledger_hidden),
                )
            }

            if (existing != null) {
                existing.rawMessage?.takeIf { it.isNotBlank() }?.let { raw ->
                    HorizontalDivider(color = MMTheme.colors.borderSubtle)
                    Text(stringResource(R.string.transaction_editor_original_message), style = MaterialTheme.typography.labelLarge, color = MMTheme.colors.textSecondary)
                    Text(messageText(raw, LocalHideBalances.current), style = MaterialTheme.typography.bodySmall)
                }
                MMOutlinedButton(onClick = { deleteOpen = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.transaction_editor_delete_transaction), color = MMTheme.colors.danger)
                }
            }
        }
    }

    if (subscriptionPickerOpen && existing != null) {
        com.xemmy.mmbank.ui.screens.subscriptions.SubscriptionPickerDialog(
            charge = existing,
            onDismiss = { subscriptionPickerOpen = false },
        )
    }

    if (datePickerOpen) {
        PickDateDialog(date = form.date, onPick = { form = form.copy(date = it) }, onDismiss = { datePickerOpen = false })
    }
    if (timePickerOpen) {
        val timeState = rememberTimePickerState(initialHour = form.time.hour, initialMinute = form.time.minute, is24Hour = true)
        MMAlertDialog(
            onDismissRequest = { timePickerOpen = false },
            text = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(state = timeState) } },
            confirmButton = {
                TextButton(onClick = { form = form.copy(time = LocalTime.of(timeState.hour, timeState.minute)); timePickerOpen = false }) { Text(stringResource(R.string.transaction_editor_ok)) }
            },
            dismissButton = { TextButton(onClick = { timePickerOpen = false }) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
        )
    }
    if (categorySheetOpen) {
        CategoryPickerBottomSheet(
            categories = state.categories,
            currency = form.currency.trim().ifBlank { state.defaultCurrency },
            onSelect = { form = form.copy(categoryOverride = it.id); categorySheetOpen = false },
            onCreateNew = { name, colorHex, icon, cap, parentId ->
                scope.launch {
                    viewModel.createCategoryFor(name, colorHex, icon, cap, parentId)?.let { created ->
                        form = form.copy(categoryOverride = created.id)
                        categorySheetOpen = false
                    }
                }
            },
            onDismiss = { categorySheetOpen = false },
            preferIncome = form.direction(existing) == com.xemmy.mmbank.domain.model.TransactionDirection.CREDIT,
        )
    }
    if (discardOpen) {
        MMDialog(
            title = stringResource(R.string.transaction_editor_discard_changes),
            text = stringResource(R.string.transaction_editor_what_you_entered_here_has),
            confirmLabel = stringResource(R.string.transaction_editor_discard),
            onConfirm = { discardOpen = false; onClose() },
            onDismiss = { discardOpen = false },
            kind = DialogKind.DESTRUCTIVE,
            dismissLabel = stringResource(R.string.transaction_editor_keep_editing),
        )
    }
    if (deleteOpen && existing != null) {
        DeleteWithIgnoreDialog(
            title = stringResource(R.string.transaction_delete_title),
            rawMessage = existing.rawMessage,
            merchant = existing.merchant,
            onDelete = { deleteOpen = false; leaveAfter { viewModel.delete(existing.id) } },
            onDeleteIgnoreSimilar = { deleteOpen = false; leaveAfter { viewModel.deleteAndIgnoreSimilar(existing) } },
            onDeleteIgnoreKeyword = { kw -> deleteOpen = false; leaveAfter { viewModel.deleteAndIgnoreKeyword(existing, kw) } },
            onDismiss = { deleteOpen = false },
        )
    }
}

/** Shops used before that fit what is being typed; a tap fills the field. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ShopSuggestionChips(names: List<String>, onPick: (String) -> Unit) {
    if (names.isEmpty()) return
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        names.forEach { name -> MMAssistChip(label = name, onClick = { onPick(name) }, singleLine = true) }
    }
}

/** Label chips for the row plus "+ New label". Several labels per transaction. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun LabelPicker(
    allLabels: List<com.xemmy.mmbank.domain.model.Label>,
    selected: Set<Long>,
    onToggle: (Long) -> Unit,
    onCreate: (String) -> Unit,
    /** False inside a dialog that already carries the title. */
    showTitle: Boolean = true,
) {
    var creating by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (showTitle) {
            Text(stringResource(R.string.transaction_editor_labels), style = MaterialTheme.typography.labelLarge, color = MMTheme.colors.textSecondary)
        }
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            allLabels.forEach { label ->
                MMFilterChip(label = label.name, selected = label.id in selected, onClick = { onToggle(label.id) })
            }
            MMFilterChip(label = stringResource(R.string.activity_new_label), selected = false, onClick = { creating = true })
        }
    }
    if (creating) {
        MMTextDialog(
            title = stringResource(R.string.transaction_editor_new_label),
            confirmLabel = stringResource(R.string.categories_and_people_add),
            onConfirm = { onCreate(it); creating = false },
            onDismiss = { creating = false },
        )
    }
}

/** A list row whose value is picked from a dropdown. */
@Composable
private fun <T> PickerRow(title: String, value: String, options: List<T>, label: @Composable (T) -> String, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        ListRow(title = title, subtitle = value, onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(label(option)) }, onClick = { open = false; onPick(option) })
            }
        }
    }
}

@Composable
private fun TransferSection(
    form: TransactionEditorForm,
    accounts: List<Account>,
    isEdit: Boolean,
    zone: ZoneId,
    onChange: (TransactionEditorForm) -> Unit,
) {
    val from = accounts.firstOrNull { it.id == form.fromAccountId }
    val to = accounts.firstOrNull { it.id == form.toAccountId }
    MMCard(Modifier.fillMaxWidth()) {
        PickerRow(
            title = stringResource(R.string.activity_from),
            value = from?.let { "${it.name} · ${it.currencyCode}" } ?: stringResource(R.string.transaction_editor_dialogs_outside_not_tracked),
            options = listOf<Account?>(null) + accounts,
            label = { it?.let { a -> "${a.name} · ${a.currencyCode}" } ?: stringResource(R.string.transaction_editor_dialogs_outside_not_tracked) },
            onPick = { onChange(form.copy(fromAccountId = it?.id, currency = it?.currencyCode ?: form.currency)) },
        )
        PickerRow(
            title = stringResource(R.string.activity_to),
            value = to?.let { "${it.name} · ${it.currencyCode}" } ?: stringResource(R.string.transaction_editor_dialogs_outside_not_tracked),
            options = listOf<Account?>(null) + accounts,
            label = { it?.let { a -> "${a.name} · ${a.currencyCode}" } ?: stringResource(R.string.transaction_editor_dialogs_outside_not_tracked) },
            onPick = { picked ->
                var next = form.copy(toAccountId = picked?.id)
                // Paying onto a card reads as a card payment.
                if (picked?.type == AccountType.CREDIT_CARD) next = next.copy(kind = TransactionKind.CARD_PAYMENT)
                if (form.fromAccountId == null) picked?.let { next = next.copy(currency = it.currencyCode) }
                onChange(next)
            },
        )
    }
    if (form.crossCurrency(accounts, isEdit)) {
        OutlinedTextField(
            value = form.toAmount,
            onValueChange = { onChange(form.copy(toAmount = sanitizeMoneyInput(it))) },
            label = { Text(stringResource(R.string.activity_amount_received, to?.currencyCode.orEmpty())) },
            singleLine = true,
            keyboardOptions = MMKeyboard.Decimal.last(),
            isError = form.toAmount.isNotBlank() && form.toAmountValue == null,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    if (from == null || to == null) {
        Text(stringResource(R.string.transaction_editor_whose_account_is_the_other), style = MaterialTheme.typography.labelLarge)
        MMButtonRow {
            MMFilterChip(
                label = stringResource(R.string.activity_mine_not_tracked),
                selected = form.outside == TransferLegs.OutsideParty.MY_OTHER_ACCOUNT,
                onClick = { onChange(form.copy(outside = TransferLegs.OutsideParty.MY_OTHER_ACCOUNT)) },
            )
            MMFilterChip(
                label = stringResource(R.string.activity_someone_else_s),
                selected = form.outside == TransferLegs.OutsideParty.SOMEONE_ELSE,
                onClick = { onChange(form.copy(outside = TransferLegs.OutsideParty.SOMEONE_ELSE)) },
            )
        }
        Text(
            if (form.outside == TransferLegs.OutsideParty.SOMEONE_ELSE) {
                stringResource(R.string.activity_counted_as_spent_or_received_so_it_shows)
            } else {
                stringResource(R.string.activity_a_move_of_your_own_money_not_counted_as)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MMTheme.colors.textSecondary,
        )
    }
    form.transferError(accounts, isEdit, zone, rememberSay())?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

/** Add mode only: paste a bank message and let the on-device AI fill the form. */
@Composable
private fun AiPasteSection(
    viewModel: TransactionsViewModel,
    onFill: (amount: String, currency: String, merchant: String, kind: TransactionKind) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var raw by rememberSaveable { mutableStateOf("") }
    var parsing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val parseFailed = stringResource(R.string.activity_ai_parse_failed)
    if (!open) {
        TextButton(onClick = { open = true }) { Text(stringResource(R.string.transaction_editor_paste_a_bank_message)) }
        return
    }
    OutlinedTextField(
        value = raw, onValueChange = { raw = it }, label = { Text(stringResource(R.string.transaction_editor_paste_bank_message)) },
        minLines = 2, modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        MMOutlinedButton(
            enabled = raw.isNotBlank() && !parsing,
            onClick = {
                parsing = true
                error = null
                scope.launch {
                    val fill = viewModel.parseWithAi(raw)
                    if (fill != null) {
                        onFill(AmountInput.fieldText(fill.amount), fill.currency, fill.merchant.orEmpty(), TransactionKind.defaultFor(fill.direction))
                    } else {
                        error = parseFailed
                    }
                    parsing = false
                }
            },
        ) { Text(if (parsing) stringResource(R.string.activity_ai_parsing) else stringResource(R.string.activity_ai_parse)) }
        if (parsing) AiParsingIndicator(modifier = Modifier.size(18.dp))
    }
    error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
}

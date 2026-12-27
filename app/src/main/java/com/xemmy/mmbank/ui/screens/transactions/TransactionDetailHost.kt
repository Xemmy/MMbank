package com.xemmy.mmbank.ui.screens.transactions

import kotlinx.coroutines.flow.flowOf
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.ledger.OwnMove
import androidx.compose.runtime.Composable
import com.xemmy.mmbank.R
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.domain.intelligence.SpendAnomalyDetector
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.paylater.PayLaterCapture
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.components.CategoryPickerBottomSheet
import com.xemmy.mmbank.ui.util.stringResource
import kotlinx.coroutines.flow.map

/** What the host shows over the screen: the sheet, or one of the dialogs it opens. */
private enum class DetailMode { SHEET, CATEGORY, NEW_PERSON, NOTE, LABELS, RENAME_BANK, DELETE, SPLIT, SUBSCRIPTION, MOVE }

/** The saved row while it loads ([Loading]) and after: [Loaded.row] is null once it is deleted. */
private sealed interface LiveRow {
    data object Loading : LiveRow
    data class Loaded(val row: Transaction?) : LiveRow
}

/**
 * One payment's detail sheet with everything it opens (0.181.0): the in-place category, account
 * and person pickers with their Undo, note, labels, the bank's name, delete, "Split with Tabby" and "Add to subscription".
 *
 * Activity, Home's recent rows and Search all host this, so a payment opens the same way from
 * each and its category is fixed in two taps (row, then category) instead of five through the
 * full editor. It watches the saved row, so a change made here shows at once, and closes itself
 * when the row is deleted. What the changes teach (the merchant's category or account rule) is
 * learned when the sheet closes ([TransactionsViewModel.commitQuickEdits]).
 */
@Composable
fun TransactionDetailHost(
    transactionId: Long,
    onClose: () -> Unit,
    onOpenEditor: (Long) -> Unit,
    onOpenMerchant: (String) -> Unit,
    onSplitWithPayLater: (Long) -> Unit,
    viewModel: TransactionsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val context by viewModel.detailContext.collectAsStateWithLifecycle()
    val quickEdits by viewModel.quickEdits.collectAsStateWithLifecycle()
    val live by remember(transactionId) {
        viewModel.observeTransaction(transactionId).map<Transaction?, LiveRow> { LiveRow.Loaded(it) }
    }.collectAsStateWithLifecycle(LiveRow.Loading)
    val labels by viewModel.labels.collectAsStateWithLifecycle()
    val labelLinks by viewModel.labelLinks.collectAsStateWithLifecycle()
    var mode by rememberSaveable(transactionId) { mutableStateOf(DetailMode.SHEET) }
    // The sheet's "Remember for …" choice, carried into "Where did it go?".
    var rememberKind by rememberSaveable(transactionId) { mutableStateOf(false) }
    val close by rememberUpdatedState(onClose)

    // Closing the sheet (or leaving the screen with it open) learns from what changed on it.
    DisposableEffect(transactionId) {
        onDispose { viewModel.commitQuickEdits() }
    }

    val tx = when (val state = live) {
        LiveRow.Loading -> return
        is LiveRow.Loaded -> state.row
    }
    if (tx == null) {
        LaunchedEffect(transactionId) { close() }
        return
    }

    val bankName = viewModel.bankNameFor(tx.sender, context.senderLabels)
    val labelIds = remember(labelLinks, tx.id) { labelLinks.filter { it.transactionId == tx.id }.map { it.labelId }.toSet() }

    when (mode) {
        DetailMode.SHEET -> {
            val anomaly by produceState<SpendAnomalyDetector.Anomaly?>(null, tx.id, tx.amount) {
                value = viewModel.anomalyFor(tx)
            }
            val typeRuleOffer = remember(tx.id, tx.categoryId, context.categories) {
                viewModel.typeRuleOfferFor(tx, context.categories)
            }
            val payLaterLine by produceState<String?>(null, tx.id) { value = viewModel.payLaterLineFor(tx) }
            val partner by remember(tx.linkedTransactionId) {
                tx.linkedTransactionId?.let(viewModel::observeTransaction) ?: flowOf(null)
            }.collectAsStateWithLifecycle(null)
            val hidden = LocalHideBalances.current
            val otherSide = partner?.takeIf { tx.kind.isInternalMove }?.let { other ->
                joinText(
                    listOfNotNull(
                        context.accounts.firstOrNull { it.id == other.accountId }?.name ?: other.merchant,
                        moneyLabel(other.amount, other.currencyCode, hidden),
                    ),
                )
            }
            TransactionDetailSheet(
                transaction = tx,
                accountName = context.accounts.firstOrNull { it.id == tx.accountId }?.name,
                bankName = bankName,
                categories = context.categories,
                anomaly = anomaly,
                payLaterLine = payLaterLine,
                typeRuleOffer = typeRuleOffer,
                onTypeRuleClick = typeRuleOffer?.let { offer ->
                    {
                        viewModel.fileTypeAlways(offer)
                        onClose()
                    }
                },
                onEditClick = {
                    onClose()
                    onOpenEditor(tx.id)
                },
                onDeleteClick = { mode = DetailMode.DELETE },
                onDismiss = onClose,
                onMerchantClick = { merchant ->
                    onClose()
                    onOpenMerchant(merchant)
                },
                onAskWhere = { rememberKind = false; mode = DetailMode.MOVE }.takeIf { OwnMove.asks(tx) },
                otherSide = otherSide,
                onKindChange = { kind, remember ->
                    // "Transfer" asks where to, so the other side can be kept too.
                    if (kind == TransactionKind.TRANSFER && OwnMove.canAnswer(tx)) {
                        rememberKind = remember
                        mode = DetailMode.MOVE
                    } else {
                        viewModel.setKind(tx, kind, remember)
                        onClose()
                    }
                },
                onHistoryOnlyChange = { historyOnly ->
                    viewModel.setHistoryOnly(tx, historyOnly)
                    onClose()
                },
                onSplitClick = if (offersSplit(tx, payLaterLine)) { { mode = DetailMode.SPLIT } } else null,
                onAddToSubscriptionClick = if (isSplittable(tx)) { { mode = DetailMode.SUBSCRIPTION } } else null,
                onCategoryClick = { mode = DetailMode.CATEGORY },
                accounts = context.accounts,
                onAccountChange = { accountId -> viewModel.quickAssignAccount(tx, accountId) },
                people = context.people,
                onPersonChange = { person -> viewModel.quickSetPerson(tx, person) },
                onNewPersonClick = { mode = DetailMode.NEW_PERSON },
                labelNames = remember(labels, labelIds) { labels.filter { it.id in labelIds }.map { it.name }.sorted() },
                onLabelsClick = { mode = DetailMode.LABELS },
                onNoteClick = { mode = DetailMode.NOTE },
                onRenameBankClick = if (tx.sender != null) { { mode = DetailMode.RENAME_BANK } } else null,
                undoable = quickEdits.undoable(tx.id),
                onUndo = { field -> viewModel.undoQuickEdit(tx.id, field) },
            )
        }
        DetailMode.CATEGORY -> CategoryPickerBottomSheet(
            categories = context.categories,
            currency = context.defaultCurrency,
            onSelect = { category ->
                if (category.id != tx.categoryId) viewModel.quickSetCategory(tx, category.id)
                mode = DetailMode.SHEET
            },
            onCreateNew = { name, colorHex, icon, cap, parentId ->
                viewModel.quickCreateCategory(tx, name, colorHex, icon, cap, parentId)
                mode = DetailMode.SHEET
            },
            onDismiss = { mode = DetailMode.SHEET },
            preferIncome = tx.direction == TransactionDirection.CREDIT,
        )
        DetailMode.NEW_PERSON -> NewPersonDialog(
            onDismiss = { mode = DetailMode.SHEET },
            onSave = { name ->
                viewModel.quickSetPerson(tx, name)
                mode = DetailMode.SHEET
            },
        )
        DetailMode.NOTE -> NoteDialog(
            current = tx.note.orEmpty(),
            onDismiss = { mode = DetailMode.SHEET },
            onSave = { note ->
                viewModel.setNote(tx.id, note)
                mode = DetailMode.SHEET
            },
        )
        DetailMode.LABELS -> LabelsDialog(
            allLabels = labels,
            current = labelIds,
            onDismiss = { mode = DetailMode.SHEET },
            onCreate = viewModel::createLabel,
            onSave = { ids ->
                viewModel.setLabels(tx.id, ids)
                mode = DetailMode.SHEET
            },
        )
        DetailMode.RENAME_BANK -> tx.sender?.let { sender ->
            RenameSenderDialog(
                sender = sender,
                current = bankName ?: sender,
                onDismiss = { mode = DetailMode.SHEET },
                onSave = { name ->
                    viewModel.setSenderLabel(sender, name)
                    mode = DetailMode.SHEET
                },
                onReset = {
                    viewModel.clearSenderLabel(sender)
                    mode = DetailMode.SHEET
                },
            )
        }
        DetailMode.MOVE -> MoveDialog(
            ids = listOf(tx.id),
            transactions = viewModel,
            onCancel = { mode = DetailMode.SHEET },
            // Closed, so the message with Undo is seen.
            onDone = onClose,
            onSomeoneElse = { mode = DetailMode.CATEGORY },
            rememberKind = rememberKind,
        )
        DetailMode.DELETE -> DeleteWithIgnoreDialog(
            title = stringResource(R.string.transaction_delete_title),
            rawMessage = tx.rawMessage,
            merchant = tx.merchant,
            onDelete = { onClose(); viewModel.delete(tx.id) },
            onDeleteIgnoreSimilar = { onClose(); viewModel.deleteAndIgnoreSimilar(tx) },
            onDeleteIgnoreKeyword = { keyword -> onClose(); viewModel.deleteAndIgnoreKeyword(tx, keyword) },
            onDismiss = { mode = DetailMode.SHEET },
        )
        DetailMode.SPLIT -> {
            val quickSplit: @Composable () -> Unit = {
                com.xemmy.mmbank.ui.screens.paylater.QuickSplitDialog(
                    charge = tx,
                    onDismiss = onClose,
                    onMoreOptions = {
                        onClose()
                        onSplitWithPayLater(tx.id)
                    },
                )
            }
            if (PayLaterCapture.of(tx.rawMessage, tx.sender) == PayLaterCapture.Message.PURCHASE) {
                // A Tabby purchase counts through its payments: the review finds the ones already there.
                com.xemmy.mmbank.ui.screens.paylater.TabbyPurchaseSplit(
                    purchaseId = tx.id,
                    onDone = onClose,
                    onLater = { mode = DetailMode.SHEET },
                    nothingToReview = quickSplit,
                )
            } else {
                quickSplit()
            }
        }
        DetailMode.SUBSCRIPTION -> com.xemmy.mmbank.ui.screens.subscriptions.SubscriptionPickerDialog(
            charge = tx,
            onDismiss = onClose,
        )
    }
}

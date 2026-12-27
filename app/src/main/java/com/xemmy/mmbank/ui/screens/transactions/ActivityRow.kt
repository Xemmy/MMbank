package com.xemmy.mmbank.ui.screens.transactions

import com.xemmy.mmbank.domain.ledger.OwnMove
import com.xemmy.mmbank.domain.paylater.PayLaterCapture
import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.R
import com.xemmy.mmbank.domain.advice.DataHealth
import com.xemmy.mmbank.domain.label.LabelRules
import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.ui.designsystem.MoneyTone
import com.xemmy.mmbank.ui.designsystem.SideOrBelow
import com.xemmy.mmbank.ui.designsystem.moneyColor
import com.xemmy.mmbank.ui.designsystem.moneyContentDescription
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.screens.dashboard.homeRowAmount
import com.xemmy.mmbank.ui.screens.dashboard.homeRowKind
import com.xemmy.mmbank.ui.theme.GlowTone
import com.xemmy.mmbank.ui.theme.GlowTones
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.theme.RowAvatar
import com.xemmy.mmbank.ui.theme.rowEdgeGlow
import com.xemmy.mmbank.ui.util.AmountText
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.kindLabel
import com.xemmy.mmbank.ui.util.messageText
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.Digits

/** Linked moves as one line each: [rows] to show, and the other side of each shown paying row. */
internal data class FoldedMoves(val rows: List<Transaction>, val arrivals: Map<Long, Transaction>)

/** The paying side of a linked move stands for both, when both are among [rows]. */
internal fun foldMoves(rows: List<Transaction>): FoldedMoves {
    val byId = rows.associateBy { it.id }
    val arrivals = HashMap<Long, Transaction>()
    val hidden = HashSet<Long>()
    for (row in rows) {
        if (row.direction != TransactionDirection.DEBIT || !row.kind.isInternalMove) continue
        val other = row.linkedTransactionId?.let(byId::get) ?: continue
        if (other.direction != TransactionDirection.CREDIT || other.linkedTransactionId != row.id || !other.kind.isInternalMove) continue
        arrivals[row.id] = other
        hidden += other.id
    }
    return FoldedMoves(if (hidden.isEmpty()) rows else rows.filter { it.id !in hidden }, arrivals)
}

/** "ADCB ••1234" when the account has a bank and a number, else its own name: a row has little room. */
internal fun shortAccountName(account: Account): String {
    val bank = account.bankName?.trim().orEmpty()
    val digits = Digits.only(account.accountNumber)
    return if (bank.isNotEmpty() && digits.length >= 3) "$bank ••${digits.takeLast(4)}" else account.name
}

/** What one Activity row says: its [title], and the [details] after its chips. */
internal data class ActivityRowText(
    val title: String,
    val details: List<String>,
    /** The bank's own message is shown only when no shop was recognised, so the row still says what it was. */
    val showsMessage: Boolean,
)

/**
 * Words one Activity row. The title is the shop, else the bank, else the sender. The details
 * name each thing once: the [time] (the day is in the heading above), what kind of payment it is
 * when that isn't plain spending or income, and the account. A payment in no account says which
 * card or bank it came from instead, because that is what decides where it belongs.
 */
internal fun activityRowText(
    tx: Transaction,
    accountName: String?,
    bankName: String?,
    sourceName: String,
    kindName: String,
    historyOnlyName: String,
    time: String,
    /** A linked move shown as one line: "Current → Savings". */
    moveTitle: String? = null,
    /** What arrived on the other side, when it is in another currency. */
    arrived: String? = null,
): ActivityRowText {
    fun String?.orNone() = this?.trim()?.takeIf { it.isNotEmpty() }
    if (moveTitle != null) return ActivityRowText(moveTitle, listOfNotNull(time, kindName, arrived), showsMessage = false)
    val merchant = tx.merchant.orNone()
    val bank = bankName.orNone() ?: tx.sender.orNone()
    val title = merchant ?: bank ?: sourceName
    // Tabby's own message set aside says where the money was by name; "Tabby" beside it adds nothing.
    val tabbySetAside = tx.historyOnly && PayLaterCapture.of(tx.rawMessage, tx.sender) != null
    val place = accountName.orNone()?.let(::listOf) ?: listOfNotNull(
        bank?.takeIf { it != title && !tabbySetAside },
        tx.accountNumberSuffix?.trimStart('X', 'x', '*', '•', ' ').orNone()?.let { "••$it" },
        historyOnlyName.takeIf { tx.historyOnly },
    )
    val kind = kindName.takeIf { tx.kind != TransactionKind.defaultFor(tx.direction) && !title.startsWith(it, ignoreCase = true) }
    return ActivityRowText(
        title = title,
        details = listOfNotNull(time, kind) + place,
        showsMessage = merchant == null && !tx.rawMessage.isNullOrBlank(),
    )
}

/** What a payment set aside in no account is called: Tabby's own say where the money was. */
@StringRes
internal fun setAsideNameRes(tx: Transaction): Int = when (PayLaterCapture.of(tx.rawMessage, tx.sender)) {
    PayLaterCapture.Message.PAYMENT -> R.string.tabby_balance
    PayLaterCapture.Message.PURCHASE -> R.string.tabby_paid_through
    null -> R.string.transaction_filter_bar_history_only
}

/** "+" for money in, "−" for money out, nothing for zero. */
internal fun signOf(tx: Transaction): String = when (amountTone(tx.amount, tx.direction)) {
    AmountTone.POSITIVE -> "+"
    AmountTone.NEGATIVE -> "−"
    AmountTone.NEUTRAL -> ""
}

/** How TalkBack reads a row's amount: "spent 85 dirhams", following the way the money went. */
internal fun rowAmountSpoken(tx: Transaction, hidden: Boolean, say: Say = Say.English): String =
    moneyContentDescription(
        homeRowAmount(tx.amount, tx.kind, tx.direction),
        tx.currencyCode,
        homeRowKind(tx.kind, tx.direction),
        hidden,
        say,
    )

/**
 * The colour a row's amount is drawn in. A transfer, card payment or correction is neither money
 * spent nor received, so it is neutral instead of looking like either.
 */
internal fun rowMoneyTone(tx: Transaction): MoneyTone =
    if (LedgerMath.effect(tx) == LedgerMath.Effect.NONE && !tx.excludeFromStats) {
        MoneyTone.NEUTRAL
    } else {
        amountTone(tx.amount, tx.direction).toMoneyTone()
    }

/**
 * One payment in Activity: what it was and how much on the first line, then its category (always
 * tappable) and the details. Everything else (account, person, note, edit, delete) is one tap
 * away on the detail sheet, so more payments fit on the screen.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ActivityRow(
    tx: Transaction,
    accounts: List<Account>,
    knownPersons: List<String>,
    category: Category?,
    bankName: String?,
    /** Brand accent from the active account filter, or null for the default hairline. */
    accountFilterTint: Color? = null,
    /** True while the screen is in multi-select bulk-edit mode. */
    isInBulkMode: Boolean = false,
    /** True when this row is checked while [isInBulkMode]. */
    isSelected: Boolean = false,
    onAssignAccount: (Long?) -> Unit,
    onAssignPerson: (String?) -> Unit,
    onOpenCategoryPicker: () -> Unit,
    onToggleExcluded: () -> Unit,
    onClick: () -> Unit,
    /** Long-press enters bulk mode, selecting this row as the first pick. */
    onLongPress: () -> Unit,
    /** Tap while already in bulk mode toggles this row's selection instead of opening detail. */
    onToggleSelected: () -> Unit,
    /** Names of the labels on this row, shown under the details as "#Holiday #Tax +1". */
    labelNames: List<String> = emptyList(),
    /** The other side of a linked move shown as this one line. */
    arrival: Transaction? = null,
    /** "Where did it go?" on a bank transfer nobody filed yet. */
    onAskWhere: () -> Unit = {},
) {
    val hidden = LocalHideBalances.current
    val colors = MMTheme.colors
    val shape = MaterialTheme.shapes.medium
    val account = accounts.firstOrNull { it.id == tx.accountId }
    val accountName = account?.name
    val text = activityRowText(
        tx = tx,
        accountName = account?.let(::shortAccountName),
        bankName = bankName,
        sourceName = sourceLabel(tx.source),
        kindName = kindLabel(tx.kind),
        historyOnlyName = stringResource(setAsideNameRes(tx)),
        time = rememberDateText().time(tx.timestampMillis),
        moveTitle = arrival?.let { other ->
            val to = accounts.firstOrNull { it.id == other.accountId }?.name
            when {
                accountName != null && to != null -> stringResource(R.string.activity_move_line, accountName, to)
                to != null -> stringResource(R.string.activity_move_to, to)
                accountName != null -> stringResource(R.string.activity_move_from, accountName)
                else -> null
            }
        },
        arrived = arrival?.takeIf { !it.currencyCode.equals(tx.currencyCode, ignoreCase = true) }
            ?.let { stringResource(R.string.activity_move_arrived, moneyLabel(it.amount, it.currencyCode, hidden)) },
    )
    // Asked once; answered, it is a transfer, or spending with a category like any other.
    val asks = remember(tx) { OwnMove.asks(tx) }
    val originTone = GlowTones.forAccountOrigin(accountName, bankName, tx.sender) ?: GlowTone.SYSTEM_SLATE
    val excludeLabel = excludeActionLabel(tx)
    val categoryLabel = stringResource(R.string.activity_change_category)
    val selectLabel = stringResource(R.string.activity_select)
    // The chips stop being buttons while rows are being selected: any tap ticks the row.
    fun chipClick(action: () -> Unit): () -> Unit = if (isInBulkMode) onToggleSelected else action
    Box(
        Modifier
            .fillMaxWidth()
            // Filter-driven size changes glide instead of snapping.
            .animateContentSize()
            // Rows left out of analytics stay in the list but read as muted.
            .alpha(if (tx.excludeFromStats) 0.55f else 1f)
            .clip(shape)
            .background(colors.surface, shape)
            .border(
                1.dp,
                when {
                    isSelected -> MaterialTheme.colorScheme.primary
                    accountFilterTint != null -> accountFilterTint.copy(alpha = 0.35f)
                    else -> colors.borderSubtle
                },
                shape,
            )
            .rowEdgeGlow(originTone)
            .combinedClickable(
                onClickLabel = if (isInBulkMode) selectLabel else stringResource(R.string.activity_open_details),
                onLongClickLabel = selectLabel,
                onClick = { if (isInBulkMode) onToggleSelected() else onClick() },
                onLongClick = onLongPress,
            )
            // The two swipes, for people who can't swipe.
            .semantics {
                if (!isInBulkMode) {
                    customActions = listOf(
                        CustomAccessibilityAction(categoryLabel) { onOpenCategoryPicker(); true },
                        CustomAccessibilityAction(excludeLabel) { onToggleExcluded(); true },
                    )
                }
            },
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            if (isInBulkMode) {
                Icon(
                    if (isSelected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                    contentDescription = stringResource(if (isSelected) R.string.cd_selected else R.string.activity_not_selected),
                    tint = if (isSelected) MaterialTheme.colorScheme.primary else colors.textSecondary,
                    modifier = Modifier.size(34.dp).padding(4.dp),
                )
            } else {
                RowAvatar(name = tx.merchant ?: accountName ?: text.title, tone = originTone)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SideOrBelow(start = {
                    Text(
                        text.title,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            textDecoration = if (tx.excludeFromStats) TextDecoration.LineThrough else TextDecoration.None,
                        ),
                        color = colors.textPrimary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }, end = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val spoken = rowAmountSpoken(tx, hidden, rememberSay())
                        AmountText(
                            // A move is neither spent nor received: no sign.
                            display = (if (hidden || arrival != null) "" else signOf(tx)) + moneyLabel(tx.amount.toDouble(), tx.currencyCode, hidden),
                            color = moneyColor(rowMoneyTone(tx)),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.semantics { contentDescription = spoken },
                        )
                        if (tx.excludeFromStats) {
                            Icon(
                                Icons.Filled.VisibilityOff,
                                contentDescription = stringResource(R.string.cd_excluded_from_analytics),
                                modifier = Modifier.padding(start = 6.dp).size(14.dp),
                                tint = colors.textSecondary,
                            )
                        }
                    }
                })
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    // A transfer or card payment needs no category, so it isn't asked for one (a swipe still sets it).
                    if (asks) {
                        RowChip(
                            what = kindLabel(TransactionKind.TRANSFER),
                            text = stringResource(
                                if (tx.direction == TransactionDirection.CREDIT) R.string.move_title_from else R.string.move_title_to,
                            ),
                            active = false,
                            emoji = "🔁",
                            onClick = chipClick(onAskWhere),
                        )
                    } else if (arrival == null && (category != null || DataHealth.needsReview(tx))) {
                        RowChip(
                            what = stringResource(R.string.transaction_detail_category),
                            text = category?.name ?: stringResource(R.string.activity_add_category),
                            active = category != null,
                            emoji = category?.icon ?: "🏷️",
                            onClick = chipClick(onOpenCategoryPicker),
                        )
                    }
                    if (tx.needsAccount) AccountChip(accounts, chipClick = ::chipClick, onAssignAccount)
                    tx.person?.trim()?.takeIf { it.isNotEmpty() }?.let { person ->
                        PersonChip(person, knownPersons, chipClick = ::chipClick, onAssignPerson)
                    }
                    Text(
                        joinText(text.details),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (text.showsMessage) {
                    Text(
                        messageText(tx.rawMessage.orEmpty(), hidden),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val extras = listOf(LabelRules.rowSummary(labelNames), tx.note?.trim().orEmpty()).filter { it.isNotEmpty() }
                if (extras.isNotEmpty()) {
                    Text(
                        joinText(extras),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** "Choose account" on a payment that is in no balance yet. */
@Composable
private fun AccountChip(accounts: List<Account>, chipClick: (() -> Unit) -> () -> Unit, onAssignAccount: (Long?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        RowChip(
            what = stringResource(R.string.transaction_detail_account),
            text = stringResource(R.string.activity_choose_account),
            active = false,
            icon = Icons.Filled.AccountBalanceWallet,
            onClick = chipClick { open = true },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            accounts.forEach { account ->
                DropdownMenuItem(text = { Text(account.name) }, onClick = { open = false; onAssignAccount(account.id) })
            }
        }
    }
}

/** Who the payment was for; only shown once someone is set (the detail sheet sets the first one). */
@Composable
private fun PersonChip(
    person: String,
    knownPersons: List<String>,
    chipClick: (() -> Unit) -> () -> Unit,
    onAssignPerson: (String?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        RowChip(what = stringResource(R.string.transaction_detail_person), text = person, active = true, icon = Icons.Filled.Person, onClick = chipClick { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.transactions_nobody)) }, onClick = { open = false; onAssignPerson(null) })
            knownPersons.forEach { name ->
                DropdownMenuItem(text = { Text(name) }, onClick = { open = false; onAssignPerson(name) })
            }
        }
    }
}

/**
 * A tappable word in the row: plain when it holds a value, an outlined pill when it asks for one.
 * Read out as "Category: Dining", since the emoji or the icon that says so on screen isn't.
 */
@Composable
private fun RowChip(
    what: String,
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    emoji: String? = null,
) {
    val colors = MMTheme.colors
    val inkColor = if (active) colors.textPrimary else colors.textSecondary
    val spoken = stringResource(R.string.cd_action_about, what, text)
    val shape = if (active) MaterialTheme.shapes.small else CircleShape
    Row(
        modifier = Modifier
            .clip(shape)
            .then(if (active) Modifier else Modifier.border(1.dp, colors.borderControl, shape))
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = spoken }
            .padding(horizontal = if (active) 0.dp else 10.dp, vertical = if (active) 2.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        when {
            icon != null -> Icon(icon, contentDescription = null, modifier = Modifier.size(12.dp), tint = inkColor)
            emoji != null -> Text(emoji, style = MaterialTheme.typography.labelSmall)
        }
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = inkColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 180.dp),
        )
    }
}

@Composable
private fun excludeActionLabel(tx: Transaction): String =
    stringResource(if (tx.excludeFromStats) R.string.activity_include_in_analytics else R.string.transaction_editor_exclude_from_analytics)

/**
 * Wraps a row in a two-way swipe: start-to-end leaves it out of analytics (or puts it back),
 * end-to-start opens the category picker. Neither dismisses the row: [SwipeToDismissBox]'s
 * change is always refused, so the row snaps back after the action.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SwipeToActionBox(
    tx: Transaction,
    enabled: Boolean,
    onToggleExcluded: () -> Unit,
    onCategorize: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        content()
        return
    }
    val haptic = LocalHapticFeedback.current
    // The swipe state is remembered from the first composition, so it would keep
    // calling that composition's lambdas (a stale row). Always call the latest.
    val currentOnToggleExcluded by rememberUpdatedState(onToggleExcluded)
    val currentOnCategorize by rememberUpdatedState(onCategorize)
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    currentOnToggleExcluded()
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    currentOnCategorize()
                }
                SwipeToDismissBoxValue.Settled -> Unit
            }
            false
        },
    )
    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = { SwipeActionBackground(dismissState.dismissDirection, tx) },
    ) {
        content()
    }
}

/** What letting go will do, in words, on the side the row is sliding away from. */
@Composable
private fun SwipeActionBackground(direction: SwipeToDismissBoxValue, tx: Transaction) {
    if (direction == SwipeToDismissBoxValue.Settled) return
    val colors = MMTheme.colors
    val excluding = direction == SwipeToDismissBoxValue.StartToEnd
    val icon = when {
        !excluding -> Icons.AutoMirrored.Filled.Label
        tx.excludeFromStats -> Icons.Filled.Visibility
        else -> Icons.Filled.VisibilityOff
    }
    Row(
        Modifier
            .fillMaxSize()
            .background((if (excluding) colors.warning else colors.accent).copy(alpha = 0.24f), MaterialTheme.shapes.medium)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, if (excluding) Alignment.Start else Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = colors.textPrimary)
        Text(
            if (excluding) excludeActionLabel(tx) else stringResource(R.string.activity_change_category),
            style = MaterialTheme.typography.labelLarge,
            color = colors.textPrimary,
        )
    }
}

package com.xemmy.mmbank.ui.screens.transactions

import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.paylater.PayLaterCapture
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.xemmy.mmbank.ui.designsystem.MMAlertDialog
import com.xemmy.mmbank.ui.designsystem.MMAlertDialogShape
import com.xemmy.mmbank.ui.designsystem.MMCheckRow
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.kindLabel
import com.xemmy.mmbank.ui.util.messageText
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.R
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.ui.semantics.Role
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.usecase.QuickField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.xemmy.mmbank.domain.model.TransactionKind
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.domain.categorize.MerchantTypeRules
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.ui.theme.GlassDialogBackdrop
import com.xemmy.mmbank.domain.intelligence.SpendAnomalyDetector
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.moneyColor
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.theme.glassSurface
import com.xemmy.mmbank.ui.util.AmountText
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.rowEndAlign
import com.xemmy.mmbank.ui.util.stringResource

/**
 * Detail overlay for a tapped transaction. Built as an [AlertDialog]
 * — a real dialog window — rather than a ModalBottomSheet: only a dialog window
 * lets [GlassDialogBackdrop] apply the API 31+ backdrop blur (its view.parent is
 * a DialogWindowProvider), and the glass panel + hairline read correctly on top.
 * The earlier bottom-sheet incarnation could never blur its backdrop and rendered
 * as a translucent, then empty, panel on some devices; this mirrors the editor
 * dialog's proven treatment exactly.
 *
 * That same separate-window boundary is why this uses a spring scale-in rather
 * than a true `SharedTransitionLayout` element shared with the tapped row:
 * shared elements only resolve within one `LookaheadScope`, and a Dialog's
 * content is composed into its own window, outside the app window's scope.
 * The spring pop (Motion Full only) is the closest same-window-safe stand-in.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionDetailSheet(
    transaction: Transaction,
    accountName: String?,
    /** Friendly bank name resolved from the sender (user label, then built-in map). */
    bankName: String?,
    /** Dynamic categories, to resolve [Transaction.categoryId] for the Category row. */
    categories: List<Category>,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onDismiss: () -> Unit,
    onMerchantClick: (String) -> Unit = {},
    /** Re-classifies the row; the flag asks to remember the kind for its merchant. Null hides the picker. */
    onKindChange: ((TransactionKind, Boolean) -> Unit)? = null,
    /** Set when this charge is far above the merchant's usual (see [SpendAnomalyDetector]). */
    anomaly: SpendAnomalyDetector.Anomaly? = null,
    /** Sets or clears "history only" on a row with no account. Null hides the action. */
    onHistoryOnlyChange: ((Boolean) -> Unit)? = null,
    /** "Split with Tabby" quick action; null hides it. */
    onSplitClick: (() -> Unit)? = null,
    /** "Add to subscription" quick action; null hides it. */
    onAddToSubscriptionClick: (() -> Unit)? = null,
    /** "Always file cafe shops under Coffee"; null hides it (see [MerchantTypeRules.detailOffer]). */
    typeRuleOffer: MerchantTypeRules.DetailOffer? = null,
    onTypeRuleClick: (() -> Unit)? = null,
    /** "Matched to Tabby payment 2 of 4 for Noon"; null hides it. */
    payLaterLine: String? = null,
    /** Opens the category picker for an in-place change (0.181.0); null keeps the row read-only. */
    onCategoryClick: (() -> Unit)? = null,
    /** Accounts offered by the Account row's menu. */
    accounts: List<Account> = emptyList(),
    /** Files the row on an account (null = none) in place; null keeps the row read-only. */
    onAccountChange: ((Long?) -> Unit)? = null,
    /** People offered by the For row's menu. */
    people: List<String> = emptyList(),
    /** Sets who the payment was for (null = nobody) in place; null hides the row when nobody is set. */
    onPersonChange: ((String?) -> Unit)? = null,
    /** "New person…" in the For row's menu; null leaves it out. */
    onNewPersonClick: (() -> Unit)? = null,
    /** Names of the labels on this payment. */
    labelNames: List<String> = emptyList(),
    /** Opens the label picker; null shows the labels read-only. */
    onLabelsClick: (() -> Unit)? = null,
    /** Opens the note editor; null shows the note read-only. */
    onNoteClick: (() -> Unit)? = null,
    /** Renames the bank that sent the message, everywhere; null keeps the row read-only. */
    onRenameBankClick: (() -> Unit)? = null,
    /** "Where did it go?" for a bank transfer nobody filed yet; null hides it. */
    onAskWhere: (() -> Unit)? = null,
    /** The other side of a linked move ("Savings · 135.00 USDT"); null hides it. */
    otherSide: String? = null,
    /** The rows changed on this sheet that can still be undone. */
    undoable: Set<QuickField> = emptySet(),
    onUndo: (QuickField) -> Unit = {},
) {
    val hidden = LocalHideBalances.current
    MMAlertDialog(
        onDismissRequest = onDismiss,
        // Glass overlay: translucent container + hairline border, with a real
        // backdrop blur on API 31+ (falls back to a more opaque surface below).
        modifier = Modifier.glassSurface(MMAlertDialogShape),
        containerColor = Color.Transparent,
        title = {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val merchant = transaction.merchant?.takeIf { it.isNotBlank() }
                var titleModifier = Modifier.weight(1f, fill = false)
                if (merchant != null) {
                    titleModifier = titleModifier
                        .clickable(role = Role.Button) { onMerchantClick(merchant) }
                        .heightIn(min = 48.dp)
                        .wrapContentHeight()
                }
                Text(
                    merchant ?: bankName ?: transaction.sender ?: sourceLabel(transaction.source),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MMTheme.colors.textPrimary,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                    modifier = titleModifier,
                )
                Spacer(Modifier.width(12.dp))
                val spoken = rowAmountSpoken(transaction, hidden, rememberSay())
                AmountText(
                    display = if (hidden) {
                        moneyLabel(0.0, transaction.currencyCode, true)
                    } else {
                        signOf(transaction) + moneyLabel(transaction.amount.toDouble(), transaction.currencyCode, hidden)
                    },
                    color = moneyColor(rowMoneyTone(transaction)),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { contentDescription = spoken },
                )
            }
        },
        text = {
            GlassDialogBackdrop()
            // Only the playful (Full) level bounces; Subtle and Off open at full size.
            val reduceMotion = !MMTheme.motion.springs
            val entranceScale = remember { Animatable(if (reduceMotion) 1f else 0.92f) }
            LaunchedEffect(reduceMotion) {
                if (!reduceMotion) {
                    entranceScale.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                    )
                } else {
                    entranceScale.snapTo(1f)
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = entranceScale.value
                        scaleY = entranceScale.value
                    },
            ) {
                anomaly?.let { a ->
                    Text(
                        stringResource(
                            R.string.activity_anomaly_usual,
                            String.format(java.util.Locale.US, "%.1f×", a.ratio),
                            a.merchant,
                            moneyLabel(a.usual, a.currencyCode, hidden),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MMTheme.colors.warning,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                if (onAskWhere != null || onSplitClick != null || onAddToSubscriptionClick != null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                        onAskWhere?.let {
                            MMOutlinedButton(onClick = it) {
                                Text(
                                    stringResource(
                                        if (transaction.direction == TransactionDirection.CREDIT) R.string.move_title_from else R.string.move_title_to,
                                    ),
                                )
                            }
                        }
                        onSplitClick?.let { MMOutlinedButton(onClick = it) { Text(stringResource(R.string.transaction_detail_sheet_split_with_tabby)) } }
                        onAddToSubscriptionClick?.let { MMOutlinedButton(onClick = it) { Text(stringResource(R.string.subscription_manual_ui_add_to_subscription)) } }
                    }
                }
                val assignedCategory = categories.firstOrNull { it.id == transaction.categoryId }
                EditableDetailRow(
                    label = stringResource(R.string.transaction_detail_category),
                    value = assignedCategory?.let { "${it.icon}  ${it.name}" }
                        ?: "🏷️  " + stringResource(R.string.transaction_detail_uncategorized),
                    onClick = onCategoryClick,
                    canUndo = QuickField.CATEGORY in undoable,
                    onUndo = { onUndo(QuickField.CATEGORY) },
                )
                if (typeRuleOffer != null && onTypeRuleClick != null) {
                    TextButton(onClick = onTypeRuleClick) { Text(typeRuleOffer.label) }
                }
                otherSide?.let {
                    Text(
                        stringResource(R.string.move_other_side, it),
                        style = MaterialTheme.typography.bodySmall,
                        color = MMTheme.colors.textSecondary,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
                payLaterLine?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MMTheme.colors.textSecondary,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
                var accountMenuOpen by remember(transaction.id) { mutableStateOf(false) }
                EditableDetailRow(
                    label = stringResource(R.string.transaction_detail_account),
                    value = accountName ?: stringResource(
                        if (transaction.historyOnly) setAsideNameRes(transaction) else R.string.transactions_unassigned,
                    ),
                    onClick = onAccountChange?.let { { accountMenuOpen = true } },
                    canUndo = QuickField.ACCOUNT in undoable,
                    onUndo = { onUndo(QuickField.ACCOUNT) },
                ) {
                    if (onAccountChange != null) {
                        DropdownMenu(expanded = accountMenuOpen, onDismissRequest = { accountMenuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.transactions_unassigned)) },
                                onClick = {
                                    accountMenuOpen = false
                                    if (transaction.accountId != null) onAccountChange(null)
                                },
                            )
                            accounts.forEach { account ->
                                DropdownMenuItem(
                                    text = { Text(account.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                    onClick = {
                                        accountMenuOpen = false
                                        if (account.id != transaction.accountId) onAccountChange(account.id)
                                    },
                                )
                            }
                        }
                    }
                }
                val person = transaction.person?.trim()?.takeIf { it.isNotEmpty() }
                if (onPersonChange != null || person != null) {
                    var personMenuOpen by remember(transaction.id) { mutableStateOf(false) }
                    EditableDetailRow(
                        label = stringResource(R.string.transaction_detail_person),
                        value = person ?: stringResource(R.string.transactions_nobody),
                        onClick = onPersonChange?.let { { personMenuOpen = true } },
                        canUndo = QuickField.PERSON in undoable,
                        onUndo = { onUndo(QuickField.PERSON) },
                    ) {
                        if (onPersonChange != null) {
                            DropdownMenu(expanded = personMenuOpen, onDismissRequest = { personMenuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.transactions_nobody)) },
                                    onClick = {
                                        personMenuOpen = false
                                        if (person != null) onPersonChange(null)
                                    },
                                )
                                (people + listOfNotNull(person)).distinctBy { it.lowercase() }.forEach { name ->
                                    DropdownMenuItem(
                                        text = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        onClick = {
                                            personMenuOpen = false
                                            if (name != person) onPersonChange(name)
                                        },
                                    )
                                }
                                onNewPersonClick?.let { newPerson ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.transactions_new_person)) },
                                        onClick = {
                                            personMenuOpen = false
                                            newPerson()
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                if (onLabelsClick != null || labelNames.isNotEmpty()) {
                    EditableDetailRow(
                        stringResource(R.string.transaction_editor_labels),
                        labelNames.takeIf { it.isNotEmpty() }?.let { joinText(it) } ?: stringResource(R.string.transaction_detail_none),
                        onLabelsClick,
                    )
                }
                val note = transaction.note?.trim()?.takeIf { it.isNotEmpty() }
                if (onNoteClick != null || note != null) {
                    EditableDetailRow(
                        stringResource(R.string.transaction_detail_note),
                        note ?: stringResource(R.string.transaction_detail_none),
                        onNoteClick,
                        maxLines = 4,
                    )
                }
                // Tabby's own money is set aside by what it is: there is nothing to undo there.
                val tabbySetAside = transaction.historyOnly && PayLaterCapture.of(transaction.rawMessage, transaction.sender) != null
                if (onHistoryOnlyChange != null && transaction.accountId == null && !tabbySetAside) {
                    TextButton(onClick = { onHistoryOnlyChange(!transaction.historyOnly) }) {
                        Text(
                            if (transaction.historyOnly) stringResource(R.string.activity_undo_history_only) else stringResource(R.string.activity_before_i_started_tracking_mark_as_histor),
                        )
                    }
                }
                DetailRow(
                    stringResource(R.string.activity_type),
                    joinText(
                        listOfNotNull(
                            kindLabel(transaction.kind),
                            stringResource(R.string.activity_linked).takeIf { transaction.linkedTransactionId != null },
                        ),
                    ),
                )
                if (onKindChange != null) {
                    KindPicker(transaction, onKindChange)
                }
                DetailRow(stringResource(R.string.activity_date_time), rememberDateText().dateTime(transaction.timestampMillis))
                (bankName ?: transaction.sender)?.let { bank ->
                    EditableDetailRow(stringResource(R.string.transaction_detail_bank), bank, onRenameBankClick)
                }
                DetailRow(
                    stringResource(R.string.activity_source),
                    // The rule that read the message, so a wrongly read payment can be traced to it.
                    joinText(
                        listOfNotNull(
                            sourceLabel(transaction.source),
                            transaction.matchedRuleName?.takeIf { it.isNotBlank() && it != MANUAL_ENTRY_LABEL },
                        ),
                    ),
                )

                transaction.rawMessage?.takeIf { it.isNotBlank() }?.let { message ->
                    HorizontalDivider(color = MMTheme.colors.borderSubtle, modifier = Modifier.padding(vertical = 10.dp))
                    Text(
                        stringResource(R.string.activity_message),
                        style = MaterialTheme.typography.labelMedium,
                        color = MMTheme.colors.textSecondary,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                    Text(
                        messageText(message, hidden),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MMTheme.colors.textPrimary,
                    )
                }

                if (transaction.excludeFromStats) {
                    Text(
                        stringResource(R.string.activity_excluded_from_analytics),
                        style = MaterialTheme.typography.labelMedium,
                        color = MMTheme.colors.textSecondary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            MMOutlinedButton(onClick = onEditClick) {
                Text(stringResource(R.string.subscription_manual_ui_edit))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDeleteClick,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text(stringResource(R.string.bills_delete))
            }
        },
    )
}

/**
 * Re-classify in place: "this isn't spending, it's a card payment". With a
 * merchant, the change is remembered for it by default -- the correction the
 * user is making is almost always about the merchant, not the one row.
 */
@Composable
private fun KindPicker(transaction: Transaction, onKindChange: (TransactionKind, Boolean) -> Unit) {
    // The app names its own balance corrections; a rule for that name would turn the next one into spending.
    val merchant = transaction.merchant?.trim()?.takeIf { it.isNotEmpty() && transaction.kind != TransactionKind.ADJUSTMENT }
    var rememberForMerchant by remember(transaction.id) { mutableStateOf(merchant != null) }
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            editorKindsFor(transaction.kind)
                // A one-sided kind on the wrong side would be coerced away anyway.
                .filter { it.fixedDirection == null || it.fixedDirection == transaction.direction }
                .forEach { kind ->
                    MMFilterChip(
                        selected = transaction.kind == kind,
                        onClick = { if (kind != transaction.kind) onKindChange(kind, rememberForMerchant && merchant != null) },
                        label = kindLabel(kind),
                    )
                }
        }
        if (merchant != null) {
            MMCheckRow(
                stringResource(R.string.activity_remember_for, merchant),
                checked = rememberForMerchant,
                onCheckedChange = { rememberForMerchant = it },
            )
        }
    }
}

/**
 * A row the sheet can change in place (0.181.0): tapping it opens a picker ([onClick]) or the
 * [menu] anchored under it, and a change made here offers an Undo until the sheet closes.
 */
@Composable
private fun EditableDetailRow(
    label: String,
    value: String,
    onClick: (() -> Unit)?,
    canUndo: Boolean = false,
    onUndo: () -> Unit = {},
    maxLines: Int = 3,
    menu: @Composable () -> Unit = {},
) {
    val changeLabel = stringResource(R.string.transaction_detail_change, label)
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .then(
                    if (onClick != null) {
                        Modifier.clickable(onClickLabel = changeLabel, role = Role.Button, onClick = onClick).heightIn(min = 48.dp)
                    } else {
                        Modifier
                    },
                )
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MMTheme.colors.textSecondary,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = if (onClick != null) MMTheme.colors.accent else MMTheme.colors.textPrimary,
                modifier = Modifier.weight(1f),
                textAlign = rowEndAlign(),
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
            )
            if (onClick != null) {
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = null,
                    tint = MMTheme.colors.accent,
                    modifier = Modifier.padding(start = 6.dp).size(16.dp),
                )
            }
        }
        menu()
    }
    if (canUndo) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(
                onClick = onUndo,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) {
                Text(stringResource(R.string.transaction_detail_undo), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MMTheme.colors.textSecondary,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MMTheme.colors.textPrimary,
            modifier = Modifier.weight(1f),
            textAlign = rowEndAlign(),
        )
    }
}

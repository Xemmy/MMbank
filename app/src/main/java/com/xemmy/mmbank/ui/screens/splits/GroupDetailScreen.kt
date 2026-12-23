package com.xemmy.mmbank.ui.screens.splits

import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.model.ExpenseSplit
import com.xemmy.mmbank.domain.model.Friend
import com.xemmy.mmbank.domain.model.GroupExpense
import com.xemmy.mmbank.domain.model.SplitGroup
import com.xemmy.mmbank.domain.model.SplitType
import com.xemmy.mmbank.domain.split.DebtSimplifier
import com.xemmy.mmbank.domain.split.GroupBalances
import com.xemmy.mmbank.domain.split.GroupExpenseForm
import com.xemmy.mmbank.domain.split.SplitAllocator
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MoneySentenceText
import com.xemmy.mmbank.ui.designsystem.money
import com.xemmy.mmbank.ui.designsystem.moneySlot
import com.xemmy.mmbank.ui.designsystem.withMoney
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.stringResource
import java.math.BigDecimal
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.xemmy.mmbank.ui.designsystem.MMScaffold

data class GroupDetailUiState(
    val group: SplitGroup? = null,
    val memberFriends: List<Friend> = emptyList(),
    val expenses: List<GroupExpense> = emptyList(),
    /** An expense's current splits, for pre-filling the edit dialog. */
    val splitsByExpenseId: Map<Long, List<ExpenseSplit>> = emptyMap(),
    /**
     * Net balance per participant within this group only (null = "me"), per currency: an old
     * expense in another currency is never added to the default currency's figures.
     */
    val balancesByCurrency: Map<String, Map<Long?, BigDecimal>> = emptyMap(),
    /** The default currency, for new expenses and the empty balances card. */
    val currency: String = "USD",
    val settlements: List<GroupExpenseForm.CurrencySettlement> = emptyList(),
)

class GroupDetailViewModel(
    savedStateHandle: SavedStateHandle,
    private val container: AppContainer,
) : ViewModel() {

    private val groupId: Long = savedStateHandle.get<Long>("groupId") ?: -1L

    val uiState: StateFlow<GroupDetailUiState> = combine(
        container.splitGroupRepository.observeActive(),
        container.friendRepository.observeActive(),
        container.splitGroupRepository.observeAllExpenses(),
        container.splitGroupRepository.observeAllSplits(),
    ) { groups, friends, allExpenses, allSplits ->
        val group = groups.find { it.id == groupId }
        val memberFriends = friends.filter { it.id in group?.memberFriendIds.orEmpty() }
        val expenses = allExpenses.filter { it.groupId == groupId }.sortedByDescending { it.createdAt }
        val splitsByExpenseId = allSplits.groupBy { it.expenseId }
        val currency = container.preferences.defaultCurrency
        val balancesByCurrency = GroupBalances.byCurrency(expenses, splitsByExpenseId, currency)
        GroupDetailUiState(
            group = group,
            memberFriends = memberFriends,
            expenses = expenses,
            splitsByExpenseId = splitsByExpenseId,
            balancesByCurrency = balancesByCurrency,
            currency = currency,
            settlements = GroupExpenseForm.settlements(balancesByCurrency),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GroupDetailUiState())

    /** Inserts a new expense ([expenseId] = 0) or updates an existing one, replacing its splits wholesale. */
    fun saveExpense(
        expenseId: Long,
        description: String,
        amount: BigDecimal,
        paidByFriendId: Long?,
        splitType: SplitType,
        splits: Map<Long?, BigDecimal>,
    ) {
        val clean = description.trim()
        if (clean.isEmpty() || amount.signum() <= 0 || splits.isEmpty()) return
        // An edit keeps the stored expense's date and currency.
        val stored = if (expenseId == 0L) null else uiState.value.expenses.find { it.id == expenseId }
        viewModelScope.launch {
            runCatching {
                val expense = GroupExpenseForm.expenseToSave(
                    stored = stored,
                    groupId = groupId,
                    description = clean,
                    amount = amount,
                    paidByFriendId = paidByFriendId,
                    splitType = splitType,
                    defaultCurrency = container.preferences.defaultCurrency,
                    now = System.currentTimeMillis(),
                ).copy(id = expenseId)
                val splitRows = splits.map { (id, owed) -> ExpenseSplit(expenseId = expenseId, friendId = id, owedAmount = owed) }
                container.splitGroupRepository.saveExpense(expense, splitRows)
            }.onFailure { container.recordError("GroupDetailViewModel.saveExpense", it) }
        }
    }

    fun deleteExpense(expenseId: Long) {
        viewModelScope.launch {
            runCatching { container.splitGroupRepository.deleteExpense(expenseId) }
                .onFailure { container.recordError("GroupDetailViewModel.deleteExpense", it) }
        }
    }

    private val recordOnce = com.xemmy.mmbank.util.WriteOnce<GroupExpenseForm.RecordKey>()

    /**
     * Records one of [GroupDetailUiState.settlements] as an actual paid-and-recorded expense, in
     * its own currency. A double tap is ignored ([recordOnce]): recording it twice reversed the debt.
     */
    fun recordSettlement(item: GroupExpenseForm.CurrencySettlement) {
        val key = GroupExpenseForm.RecordKey(item, uiState.value.expenses.size)
        if (!recordOnce.claim(key)) return
        val settlement = item.settlement
        viewModelScope.launch {
            runCatching {
                val expense = GroupExpense(
                    groupId = groupId,
                    description = "Settlement",
                    amount = settlement.amount,
                    currencyCode = item.currency,
                    paidByFriendId = settlement.from,
                    splitType = SplitType.SETTLEMENT,
                )
                val split = ExpenseSplit(expenseId = 0, friendId = settlement.to, owedAmount = settlement.amount)
                container.splitGroupRepository.saveExpense(expense, listOf(split))
            }.onFailure {
                recordOnce.release(key)
                container.recordError("GroupDetailViewModel.recordSettlement", it)
            }
        }
    }
}

/** A [SplitGroup]'s member balances, expenses, settle-up suggestions, and the add-expense flow. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupDetailScreen(
    onBack: () -> Unit,
    viewModel: GroupDetailViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var addExpenseOpen by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<GroupExpense?>(null) }

    MMScaffold(
        title = state.group?.let { "${it.icon} ${it.name}" } ?: stringResource(R.string.group_untitled),
        onBack = onBack,
        floatingActionButton = {
            FloatingActionButton(onClick = { addExpenseOpen = true }) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.cd_add_expense))
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = MMSpacing.fabClearance),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.balancesByCurrency.isEmpty()) {
                item(key = "balances") {
                    BalancesCard(emptyMap(), state.memberFriends, state.currency, showCurrency = false)
                }
            }
            state.balancesByCurrency.forEach { (code, balances) ->
                item(key = "balances_$code") {
                    BalancesCard(
                        balances, state.memberFriends, code,
                        showCurrency = state.balancesByCurrency.size > 1,
                    )
                }
            }
            if (state.settlements.isNotEmpty()) {
                item(key = "settle_up_header") {
                    Text(stringResource(R.string.group_detail_settle_up), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                items(state.settlements, key = { "settle_${it.currency}_${it.settlement.from}_${it.settlement.to}" }) { item ->
                    SettlementRow(
                        settlement = item.settlement,
                        friends = state.memberFriends,
                        currency = item.currency,
                        onRecord = { viewModel.recordSettlement(item) },
                    )
                }
            }
            item(key = "expenses_header") {
                Text(stringResource(R.string.group_detail_expenses), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            if (state.expenses.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.group_no_expenses),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(state.expenses, key = { it.id }) { expense ->
                ExpenseRow(
                    expense = expense,
                    friends = state.memberFriends,
                    currency = expense.currencyCode,
                    onEdit = { editingExpense = expense },
                    onDelete = { viewModel.deleteExpense(expense.id) },
                )
            }
        }
    }

    if (addExpenseOpen) {
        ExpenseDialog(
            memberFriends = state.memberFriends,
            currency = state.currency,
            existing = null,
            existingSplits = emptyList(),
            onDismiss = { addExpenseOpen = false },
            onSave = { id, description, amount, paidBy, splitType, splits ->
                viewModel.saveExpense(id, description, amount, paidBy, splitType, splits)
                addExpenseOpen = false
            },
        )
    }

    editingExpense?.let { expense ->
        ExpenseDialog(
            memberFriends = state.memberFriends,
            currency = expense.currencyCode,
            existing = expense,
            existingSplits = state.splitsByExpenseId[expense.id].orEmpty(),
            onDismiss = { editingExpense = null },
            onSave = { id, description, amount, paidBy, splitType, splits ->
                viewModel.saveExpense(id, description, amount, paidBy, splitType, splits)
                editingExpense = null
            },
        )
    }
}

@Composable
private fun friendName(id: Long?, friends: List<Friend>): String =
    if (id == null) stringResource(R.string.group_me) else friends.find { it.id == id }?.name ?: stringResource(R.string.unknown_name)

@Composable
private fun splitTypeName(type: SplitType): String = stringResource(
    when (type) {
        SplitType.EXACT -> R.string.group_split_exact
        SplitType.PERCENTAGE -> R.string.group_split_percentage
        SplitType.ADJUSTMENT -> R.string.group_split_adjustment
        SplitType.EQUAL, SplitType.SETTLEMENT -> R.string.group_split_equal
    },
)

@Composable
private fun BalancesCard(
    balances: Map<Long?, BigDecimal>,
    friends: List<Friend>,
    currency: String,
    showCurrency: Boolean,
) {
    MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (showCurrency) stringResource(R.string.group_balances_in, currency) else stringResource(R.string.group_balances),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            val participants = (listOf<Long?>(null) + friends.map { it.id }).distinct()
            participants.forEach { id ->
                val balance = balances[id] ?: BigDecimal.ZERO
                Row(Modifier.fillMaxWidth()) {
                    Text(friendName(id, friends), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    BalanceSentence(
                        balance = balance,
                        currency = currency,
                        owed = stringResource(if (id == null) R.string.splits_you_are_owed else R.string.group_is_owed, moneySlot(0)),
                        owes = stringResource(if (id == null) R.string.splits_you_owe else R.string.group_owes, moneySlot(0)),
                        settled = stringResource(R.string.splits_settled),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettlementRow(
    settlement: DebtSimplifier.Settlement<Long?>,
    friends: List<Friend>,
    currency: String,
    onRecord: () -> Unit,
) {
    MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MoneySentenceText(
                withMoney(
                    when {
                        settlement.to == null -> stringResource(R.string.group_pays_you, friendName(settlement.from, friends), moneySlot(0))
                        settlement.from == null -> stringResource(R.string.group_you_pay, friendName(settlement.to, friends), moneySlot(0))
                        else -> stringResource(
                            R.string.group_pays,
                            friendName(settlement.from, friends),
                            friendName(settlement.to, friends),
                            moneySlot(0),
                        )
                    },
                    money(settlement.amount.toDouble(), currency),
                ),
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRecord) { Text(stringResource(R.string.group_detail_record)) }
        }
    }
}

@Composable
private fun ExpenseRow(
    expense: GroupExpense,
    friends: List<Friend>,
    currency: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Row(
            Modifier.padding(16.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(expense.description, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                MoneySentenceText(
                    withMoney(
                        if (expense.paidByFriendId == null) {
                            stringResource(R.string.group_paid_by_you, moneySlot(0))
                        } else {
                            stringResource(R.string.group_paid_by, moneySlot(0), friendName(expense.paidByFriendId, friends))
                        },
                        money(expense.amount.toDouble(), currency),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MMTheme.colors.textSecondary,
                )
            }
            // A settlement's one split is implicit in how it was recorded (see
            // recordSettlement) rather than something the split-type picker
            // below can reconstruct, so it's delete-only, like before.
            if (expense.splitType != SplitType.SETTLEMENT) {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.cd_edit_named, expense.description))
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.cd_delete_named, expense.description))
            }
        }
    }
}

@Composable
private fun ExpenseDialog(
    memberFriends: List<Friend>,
    currency: String,
    /** Null for a brand-new expense; the expense being edited otherwise. */
    existing: GroupExpense?,
    /** [existing]'s current splits, for pre-filling the form -- ignored when [existing] is null. */
    existingSplits: List<ExpenseSplit>,
    onDismiss: () -> Unit,
    onSave: (
        id: Long,
        description: String,
        amount: BigDecimal,
        paidByFriendId: Long?,
        splitType: SplitType,
        splits: Map<Long?, BigDecimal>,
    ) -> Unit,
) {
    var description by remember { mutableStateOf(existing?.description ?: "") }
    var amountText by remember { mutableStateOf(existing?.amount?.toPlainString() ?: "") }
    var paidBy by remember { mutableStateOf(existing?.paidByFriendId) }
    var paidByMenuOpen by remember { mutableStateOf(false) }
    // A settlement isn't offered as a pick below (see the dropdown's fixed
    // list), so editing one starts from EQUAL like a brand-new expense would.
    var splitType by remember {
        mutableStateOf(existing?.splitType?.takeIf { it != SplitType.SETTLEMENT } ?: SplitType.EQUAL)
    }
    var splitTypeMenuOpen by remember { mutableStateOf(false) }

    // Union in any participant from the existing splits even if they're no
    // longer a group member, so editing an old expense never silently drops
    // a former member's share.
    val participants = remember(memberFriends, existingSplits) {
        (listOf<Long?>(null) + memberFriends.map { it.id } + existingSplits.map { it.friendId }).distinct()
    }
    val existingSplitByParticipant = remember(existingSplits) { existingSplits.associateBy { it.friendId } }

    // Which participants are included in an EQUAL split; per-participant text
    // for EXACT (amount)/PERCENTAGE (percent)/ADJUSTMENT (+/- amount) --
    // entering nothing (or 0) for a participant just leaves them out.
    var includedInEqual by remember(participants) {
        mutableStateOf(if (existing != null) existingSplitByParticipant.keys else participants.toSet())
    }
    // Only pre-fills from the split type the expense actually used -- picking
    // a different type while editing starts that type's fields blank, same
    // as a brand-new expense, rather than guessing at a cross-type mapping.
    var fieldValues by remember(participants, splitType) {
        mutableStateOf(
            if (existing != null && splitType == existing.splitType) {
                val derived = when (splitType) {
                    SplitType.PERCENTAGE -> SplitAllocator.derivePercentages(
                        existing.amount,
                        existingSplitByParticipant.mapValues { it.value.owedAmount },
                    ).mapValues { it.value.toString() }
                    SplitType.ADJUSTMENT -> SplitAllocator.deriveAdjustments(
                        existing.amount,
                        participants,
                        existingSplitByParticipant.mapValues { it.value.owedAmount },
                    ).mapValues { it.value.toPlainString() }
                    else -> existingSplitByParticipant.mapValues { it.value.owedAmount.toPlainString() }
                }
                participants.associateWith { derived[it] ?: "" }
            } else {
                participants.associateWith { "" }
            }
        )
    }

    val amount = com.xemmy.mmbank.util.AmountInput.parse(amountText)?.takeIf { it.signum() > 0 }

    val splits: Map<Long?, BigDecimal>? = amount?.let { total ->
        when (splitType) {
            SplitType.EQUAL -> {
                val chosen = participants.filter { it in includedInEqual }
                if (chosen.isEmpty()) null else SplitAllocator.splitEqually(total, chosen)
            }
            // Read like every other amount field ("12,50"); a filled-in field that doesn't parse
            // leaves splits null, so Save stays off instead of saving an equal split.
            SplitType.EXACT -> GroupExpenseForm.parseFields(fieldValues)?.let { parsed ->
                SplitAllocator.splitByExactAmounts(total, parsed.filterValues { it.signum() > 0 })
            }
            SplitType.PERCENTAGE -> GroupExpenseForm.parseFields(fieldValues)?.let { parsed ->
                SplitAllocator.splitByPercentages(
                    total,
                    parsed.filterValues { it.signum() > 0 }.mapValues { it.value.toDouble() },
                )
            }
            SplitType.ADJUSTMENT -> GroupExpenseForm.parseFields(fieldValues)?.let { parsed ->
                SplitAllocator.splitByAdjustments(total, participants, parsed)
            }
            SplitType.SETTLEMENT -> null // never offered here -- settlements are recorded from the Settle up section
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing != null) R.string.group_edit_expense else R.string.group_new_expense)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.group_detail_description)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text(stringResource(R.string.group_detail_screen_amount, currency)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                PickerRow(
                    label = stringResource(R.string.group_paid_by_label, friendName(paidBy, memberFriends)),
                    expanded = paidByMenuOpen,
                    onOpen = { paidByMenuOpen = true },
                    onDismiss = { paidByMenuOpen = false },
                ) {
                    participants.forEach { id ->
                        DropdownMenuItem(
                            text = { Text(friendName(id, memberFriends)) },
                            onClick = { paidBy = id; paidByMenuOpen = false },
                        )
                    }
                }
                PickerRow(
                    label = stringResource(R.string.group_split_label, splitTypeName(splitType)),
                    expanded = splitTypeMenuOpen,
                    onOpen = { splitTypeMenuOpen = true },
                    onDismiss = { splitTypeMenuOpen = false },
                ) {
                    listOf(SplitType.EQUAL, SplitType.EXACT, SplitType.PERCENTAGE, SplitType.ADJUSTMENT).forEach { option ->
                        DropdownMenuItem(
                            text = { Text(splitTypeName(option)) },
                            onClick = { splitType = option; splitTypeMenuOpen = false },
                        )
                    }
                }
                when (splitType) {
                    SplitType.EQUAL -> participants.forEach { id ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = id in includedInEqual,
                                onCheckedChange = { checked ->
                                    includedInEqual = if (checked) includedInEqual + id else includedInEqual - id
                                },
                            )
                            Text(friendName(id, memberFriends))
                        }
                    }
                    else -> participants.forEach { id ->
                        OutlinedTextField(
                            value = fieldValues[id].orEmpty(),
                            onValueChange = { fieldValues = fieldValues + (id to it) },
                            label = {
                                val name = friendName(id, memberFriends)
                                Text(
                                    when (splitType) {
                                        SplitType.PERCENTAGE -> stringResource(R.string.group_field_percent, name)
                                        SplitType.ADJUSTMENT -> stringResource(R.string.group_field_adjustment, name)
                                        else -> stringResource(R.string.group_field_amount, name, currency)
                                    },
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = description.isNotBlank() && amount != null && splits != null,
                onClick = { onSave(existing?.id ?: 0L, description, amount!!, paidBy, splitType, splits!!) },
            ) { Text(stringResource(if (existing != null) R.string.preferences_save else R.string.categories_and_people_add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

@Composable
private fun PickerRow(
    label: String,
    expanded: Boolean,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    menuContent: @Composable ColumnScope.() -> Unit,
) {
    Box {
        MMCard(Modifier.fillMaxWidth(), onClick = onOpen, contentPadding = PaddingValues(0.dp)) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, modifier = Modifier.weight(1f))
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, content = menuContent)
    }
}

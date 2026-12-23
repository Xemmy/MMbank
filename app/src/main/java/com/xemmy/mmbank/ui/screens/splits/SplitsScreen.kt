package com.xemmy.mmbank.ui.screens.splits

import androidx.compose.foundation.text.KeyboardActions
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.model.Friend
import com.xemmy.mmbank.domain.model.SplitGroup
import com.xemmy.mmbank.domain.split.GroupBalances
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.EmptyState
import com.xemmy.mmbank.ui.designsystem.LoadingState
import com.xemmy.mmbank.ui.designsystem.MMAlertDialog
import com.xemmy.mmbank.ui.designsystem.MMCheckRow
import com.xemmy.mmbank.ui.designsystem.MMKeyboard
import com.xemmy.mmbank.ui.designsystem.last
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.EmojiInput
import java.math.BigDecimal
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.SideOrBelow
import com.xemmy.mmbank.ui.designsystem.moneySlot
import com.xemmy.mmbank.ui.util.rememberNewRowSpotlight
import com.xemmy.mmbank.ui.util.spotlight

data class SplitsUiState(
    val groups: List<SplitGroup> = emptyList(),
    val friends: List<Friend> = emptyList(),
    val currency: String = "USD",
    /** groupId -> currency -> "me"'s net balance (positive = the group owes me); settled ones are absent. */
    val myBalanceByGroup: Map<Long, Map<String, BigDecimal>> = emptyMap(),
    /** The same across every group, each currency on its own. */
    val netOverall: Map<String, BigDecimal> = emptyMap(),
    /** False until the groups were read once, so "no groups yet" never flashes on opening. */
    val loaded: Boolean = false,
)

class SplitsViewModel(private val container: AppContainer) : ViewModel() {

    val uiState: StateFlow<SplitsUiState> = combine(
        container.splitGroupRepository.observeActive(),
        container.friendRepository.observeActive(),
        container.splitGroupRepository.observeAllExpenses(),
        container.splitGroupRepository.observeAllSplits(),
    ) { groups, friends, expenses, splits ->
        val splitsByExpenseId = splits.groupBy { it.expenseId }
        val currency = container.preferences.defaultCurrency
        val byGroup = expenses.groupBy { it.groupId }
        val myBalanceByGroup = groups.associate { group ->
            group.id to GroupBalances.mine(byGroup[group.id].orEmpty(), splitsByExpenseId, currency)
        }
        SplitsUiState(
            groups = groups,
            friends = friends,
            currency = currency,
            myBalanceByGroup = myBalanceByGroup,
            netOverall = GroupBalances.mine(groups.flatMap { byGroup[it.id].orEmpty() }, splitsByExpenseId, currency),
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SplitsUiState())

    /** Adds a friend and hands back the id to tick; a name that is there already is just ticked. */
    fun addFriend(name: String, onAdded: (Long) -> Unit) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        uiState.value.friends.firstOrNull { it.name.equals(clean, ignoreCase = true) }?.let {
            onAdded(it.id)
            return
        }
        container.userAction("SplitsViewModel.addFriend") { onAdded(container.friendRepository.save(Friend(name = clean))) }
    }

    fun addGroup(name: String, icon: String, memberFriendIds: List<Long>) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        container.userAction("SplitsViewModel.addGroup") {
            container.splitGroupRepository.save(
                SplitGroup(name = clean, icon = icon.trim().ifBlank { "👥" }, memberFriendIds = memberFriendIds)
            )
        }
    }

    fun archiveGroup(groupId: Long) {
        container.userAction("SplitsViewModel.archiveGroup") { container.splitGroupRepository.archive(groupId) }
    }
}

/**
 * Splits & Groups: shared-expense groups (Roommates, a trip, …) with a net
 * owed/owing header and a card per group. Expenses, splits and settle-up
 * suggestions live one level down in [com.xemmy.mmbank.ui.screens.splits.GroupDetailScreen].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitsScreen(
    onBack: () -> Unit,
    onOpenGroup: (Long) -> Unit,
    viewModel: SplitsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var addGroupOpen by rememberSaveable { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val newRow = rememberNewRowSpotlight(listState, state.groups.map { it.id }.takeIf { state.loaded })

    MMScaffold(
        title = stringResource(R.string.splits_title),
        onBack = onBack,
        addLabel = stringResource(R.string.cd_add_group),
        onAdd = { addGroupOpen = true },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.groups.isNotEmpty()) NetBalanceHeader(state.netOverall, state.currency)

            if (!state.loaded) {
                LoadingState()
            } else if (state.groups.isEmpty()) {
                EmptyState(
                    title = stringResource(R.string.splits_empty_title),
                    icon = Icons.Filled.Groups,
                    body = stringResource(R.string.splits_empty_body),
                    actionLabel = stringResource(R.string.cd_add_group),
                    onAction = { addGroupOpen = true },
                )
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = MMSpacing.fabClearance),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(state.groups, key = { it.id }) { group ->
                        GroupRow(
                            group = group,
                            balances = state.myBalanceByGroup[group.id].orEmpty(),
                            currency = state.currency,
                            onClick = { onOpenGroup(group.id) },
                            modifier = Modifier.spotlight(group.id in newRow.lit),
                        )
                    }
                }
            }
        }
    }

    if (addGroupOpen) {
        AddGroupDialog(
            friends = state.friends,
            onDismiss = { addGroupOpen = false },
            onAddFriend = viewModel::addFriend,
            onAdd = { name, icon, memberIds ->
                newRow.expect()
                viewModel.addGroup(name, icon, memberIds)
                addGroupOpen = false
            },
        )
    }
}

@Composable
private fun NetBalanceHeader(netOverall: Map<String, BigDecimal>, currency: String) {
    MMCard(Modifier.fillMaxWidth().padding(16.dp)) {
        MyBalances(
            netOverall,
            currency,
            settled = stringResource(R.string.splits_all_settled),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        )
    }
}

/** What "me" is owed or owes, one line per currency: 100 USD and 50 AED are never added up. */
@Composable
private fun MyBalances(balances: Map<String, BigDecimal>, defaultCurrency: String, settled: String, style: TextStyle) {
    balances.ifEmpty { mapOf(defaultCurrency to BigDecimal.ZERO) }.forEach { (currency, balance) ->
        BalanceSentence(
            balance = balance,
            currency = currency,
            owed = stringResource(R.string.splits_you_are_owed, moneySlot(0)),
            owes = stringResource(R.string.splits_you_owe, moneySlot(0)),
            settled = settled,
            style = style,
        )
    }
}

@Composable
private fun GroupRow(group: SplitGroup, balances: Map<String, BigDecimal>, currency: String, onClick: () -> Unit, modifier: Modifier) {
    MMCard(modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(group.icon, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.width(12.dp))
            SideOrBelow(modifier = Modifier.weight(1f), start = {
                Column {
                    Text(group.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        (group.memberFriendIds.size + 1).let { pluralStringResource(R.plurals.splits_people, it, it.toString()) },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }, end = {
                Column(horizontalAlignment = Alignment.End) {
                    MyBalances(
                        balances,
                        currency,
                        settled = stringResource(R.string.splits_settled),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            })
        }
    }
}

@Composable
private fun AddGroupDialog(
    friends: List<Friend>,
    onDismiss: () -> Unit,
    onAddFriend: (name: String, onAdded: (Long) -> Unit) -> Unit,
    onAdd: (name: String, icon: String, memberFriendIds: List<Long>) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var icon by rememberSaveable { mutableStateOf("👥") }
    var newFriendName by rememberSaveable { mutableStateOf("") }
    var selectedFriendIds by rememberSaveable { mutableStateOf(setOf<Long>()) }

    MMAlertDialog(
        onDismissRequest = onDismiss,
        form = true,
        title = { Text(stringResource(R.string.splits_new_group)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.splits_group_name)) },
                    singleLine = true,
                    keyboardOptions = MMKeyboard.Name,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = icon,
                    onValueChange = { icon = EmojiInput.lastSymbol(it) },
                    label = { Text(stringResource(R.string.goals_icon_emoji)) },
                    singleLine = true,
                    keyboardOptions = MMKeyboard.Name,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.splits_members), style = MaterialTheme.typography.labelLarge)
                friends.forEach { friend ->
                    MMCheckRow(
                        friend.name,
                        checked = friend.id in selectedFriendIds,
                        onCheckedChange = { checked -> selectedFriendIds = if (checked) selectedFriendIds + friend.id else selectedFriendIds - friend.id },
                    )
                }
                // Added to be in this group, so ticked at once.
                val addFriend = {
                    onAddFriend(newFriendName) { selectedFriendIds = selectedFriendIds + it }
                    newFriendName = ""
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newFriendName,
                        onValueChange = { newFriendName = it },
                        label = { Text(stringResource(R.string.splits_add_a_new_friend)) },
                        singleLine = true,
                        keyboardOptions = MMKeyboard.Name.last(),
                        keyboardActions = KeyboardActions(onDone = { addFriend() }),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(enabled = newFriendName.isNotBlank(), onClick = addFriend) {
                        Text(stringResource(R.string.categories_and_people_add))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    // A friend typed but not added yet belongs to the group too.
                    if (newFriendName.isBlank()) {
                        onAdd(name, icon, selectedFriendIds.toList())
                    } else {
                        onAddFriend(newFriendName) { onAdd(name, icon, (selectedFriendIds + it).toList()) }
                    }
                },
            ) { Text(stringResource(R.string.splits_create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

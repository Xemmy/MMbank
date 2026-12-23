package com.xemmy.mmbank.ui.screens.rules

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.input.ImeAction
import com.xemmy.mmbank.ui.designsystem.DialogKind
import com.xemmy.mmbank.ui.designsystem.MMDialog
import com.xemmy.mmbank.ui.designsystem.MMKeyboard
import com.xemmy.mmbank.ui.designsystem.last
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.screens.settings.rememberMessageSnackbar
import com.xemmy.mmbank.ui.util.directionLabel
import com.xemmy.mmbank.ui.util.kindLabel
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.util.Digits
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.ParsedTransaction
import com.xemmy.mmbank.domain.model.ParsingRule
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.parser.RuleCompiler
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class RuleEditorViewModel(
    savedStateHandle: SavedStateHandle,
    private val container: AppContainer,
) : ViewModel() {

    private val ruleId: Long = savedStateHandle["ruleId"] ?: -1L
    val isEditing: Boolean get() = ruleId > 0

    var draft by mutableStateOf(RuleDraft())
    var accounts by mutableStateOf<List<Account>>(emptyList())
        private set
    var loaded by mutableStateOf(false)
        private set

    /** True from the tap on Save or Delete until it is done, so a second tap can't write twice. */
    var busy by mutableStateOf(false)
        private set

    /** Why the last Save or Delete didn't happen, until it was shown. */
    var message by mutableStateOf<String?>(null)
        private set

    fun messageShown() { message = null }

    /** The draft as opened; anything different is an unsaved change. */
    private var opened by mutableStateOf(RuleDraft())
    val hasUnsavedChanges: Boolean get() = loaded && draft != opened

    /** The stored rule being edited; Save copies onto it so fields the editor doesn't show (enabled, createdAt...) survive. */
    private var original: ParsingRule? = null

    init {
        viewModelScope.launch {
            // Real accounts only: a rule pinned to a demo account would dangle
            // when Demo mode is switched off and its accounts are deleted.
            runCatching { accounts = container.accountRepository.observeActiveReal().first() }
            if (isEditing) {
                container.parsingRuleRepository.getById(ruleId)?.let { rule ->
                    original = rule
                    draft = RuleDraft.of(rule)
                    opened = draft
                }
            }
            loaded = true
        }
    }

    val assignedAccountName: String?
        get() = accounts.firstOrNull { it.id == draft.assignAccountId }?.name

    /** Runs the current pattern against the sample text exactly as the live pipeline would. */
    fun testAgainstSample(draft: RuleDraft): ParsedTransaction? =
        runCatching { draft.preview(container.preferences.defaultCurrency, System.currentTimeMillis()) }.getOrNull()

    fun save(onDone: () -> Unit) {
        val rule = draft.toRule(original, id = if (isEditing) ruleId else 0) ?: return
        write("save", onDone) {
            container.parsingRuleRepository.save(rule)
            // Pin the account onto the transactions this rule already captured
            // but left unassigned (e.g. Tabby messages carry no card number),
            // so setting "Assign matches to" fixes history, not just new capture.
            rule.assignAccountId?.let { accountId ->
                runCatching { container.transactionRepository.assignAccountForRule(rule.name, accountId) }
                    .onFailure { container.recordError("RuleEditor.backfillAssign", it) }
            }
        }
    }

    fun delete(onDone: () -> Unit) {
        if (!isEditing) return onDone()
        write("delete", onDone) { container.parsingRuleRepository.delete(ruleId) }
    }

    private fun write(what: String, onDone: () -> Unit, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            runCatching { block() }
                .onSuccess { onDone() }
                .onFailure {
                    busy = false
                    container.recordError("RuleEditor.$what", it)
                    message = container.say("paid_failed", "That didn't work. Please try again.")
                }
        }
    }
}

@Composable
fun RuleEditorScreen(
    onDone: () -> Unit,
    viewModel: RuleEditorViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val hidden = LocalHideBalances.current
    val mono = TextStyle(fontFamily = FontFamily.Monospace)
    val say = rememberSay()
    val draft = viewModel.draft
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    var askDelete by rememberSaveable { mutableStateOf(false) }

    fun close() {
        if (viewModel.hasUnsavedChanges && !viewModel.busy) askDiscard = true else onDone()
    }
    BackHandler { close() }

    MMScaffold(
        title = stringResource(if (viewModel.isEditing) R.string.rule_editor_edit_rule else R.string.rule_editor_new_rule),
        onBack = ::close,
        snackbarHost = { SnackbarHost(rememberMessageSnackbar(viewModel.message, viewModel::messageShown)) },
    ) { padding ->
    if (!viewModel.loaded) return@MMScaffold
    Column(
        Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = draft.name,
            onValueChange = { viewModel.draft = draft.copy(name = it) },
            label = { Text(stringResource(R.string.rule_editor_rule_name)) },
            singleLine = true,
            keyboardOptions = MMKeyboard.Sentence.copy(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )

        val patternError = RuleCompiler.validate(draft.pattern, say)?.takeIf { draft.pattern.isNotBlank() }
        OutlinedTextField(
            value = draft.pattern,
            onValueChange = { viewModel.draft = draft.copy(pattern = it) },
            label = { Text(stringResource(R.string.rule_editor_pattern)) },
            textStyle = mono,
            minLines = 3,
            isError = patternError != null,
            supportingText = {
                if (patternError != null) {
                    Text(patternError, color = MaterialTheme.colorScheme.error)
                } else {
                    Text(stringResource(R.string.rule_editor_pattern_hint))
                }
            },
            keyboardOptions = MMKeyboard.Exact.copy(imeAction = ImeAction.Default),
            modifier = Modifier.fillMaxWidth(),
        )

        val senderError = RuleCompiler.validateSender(draft.senderPattern, say)
        OutlinedTextField(
            value = draft.senderPattern,
            onValueChange = { viewModel.draft = draft.copy(senderPattern = it) },
            label = { Text(stringResource(R.string.rule_editor_sender)) },
            textStyle = mono,
            singleLine = true,
            keyboardOptions = MMKeyboard.Exact.last(),
            isError = senderError != null,
            supportingText = {
                if (senderError != null) {
                    Text(senderError, color = MaterialTheme.colorScheme.error)
                } else {
                    Text(stringResource(R.string.rule_editor_sender_hint))
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransactionDirection.entries.forEach { entry ->
                MMFilterChip(
                    label = directionLabel(entry),
                    selected = draft.direction == entry,
                    onClick = { viewModel.draft = draft.withDirection(entry) },
                )
            }
        }

        // Default assign: pin every match of this rule to one account. Wins
        // over the card-number detection — made for messages that never carry
        // an account number (e.g. Tabby Card vs Tabby Cash).
        var accountMenuOpen by remember { mutableStateOf(false) }
        Box {
            MMOutlinedButton(onClick = { accountMenuOpen = true }) {
                Text(
                    viewModel.assignedAccountName?.let { stringResource(R.string.rule_editor_files_under, it) }
                        ?: stringResource(R.string.rule_editor_files_under_auto),
                )
            }
            DropdownMenu(expanded = accountMenuOpen, onDismissRequest = { accountMenuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.rule_editor_detect_from_message_default)) },
                    onClick = {
                        accountMenuOpen = false
                        viewModel.draft = draft.copy(assignAccountId = null)
                    },
                )
                viewModel.accounts.forEach { account ->
                    DropdownMenuItem(
                        text = { Text(account.name) },
                        onClick = {
                            accountMenuOpen = false
                            viewModel.draft = draft.copy(assignAccountId = account.id)
                        },
                    )
                }
            }
        }

        // Default kind: e.g. a rule written for the bank's "card payment"
        // message marks every match as a card payment, so it never counts as
        // spending. Wins over the automatic classification.
        var kindMenuOpen by remember { mutableStateOf(false) }
        Box {
            MMOutlinedButton(onClick = { kindMenuOpen = true }) {
                Text(
                    draft.assignKind?.let { stringResource(R.string.rule_editor_recorded_as, kindLabel(it)) }
                        ?: stringResource(R.string.rule_editor_recorded_as_auto),
                )
            }
            DropdownMenu(expanded = kindMenuOpen, onDismissRequest = { kindMenuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.rule_editor_detect_automatically_default)) },
                    onClick = {
                        kindMenuOpen = false
                        viewModel.draft = draft.copy(assignKind = null)
                    },
                )
                TransactionKind.entries
                    .filter { it.fixedDirection == null || it.fixedDirection == draft.direction }
                    .forEach { kind ->
                        DropdownMenuItem(
                            text = { Text(kindLabel(kind)) },
                            onClick = {
                                kindMenuOpen = false
                                viewModel.draft = draft.copy(assignKind = kind)
                            },
                        )
                    }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = draft.defaultCurrency,
                onValueChange = { viewModel.draft = draft.copy(defaultCurrency = it.uppercase().take(3)) },
                label = { Text(stringResource(R.string.rule_editor_fallback_currency)) },
                singleLine = true,
                keyboardOptions = MMKeyboard.Code,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = draft.priorityText,
                onValueChange = { viewModel.draft = draft.copy(priorityText = Digits.only(it).take(4)) },
                label = { Text(stringResource(R.string.rule_editor_priority)) },
                singleLine = true,
                keyboardOptions = MMKeyboard.Whole.last(),
                modifier = Modifier.weight(1f),
            )
        }

        Text(stringResource(R.string.rule_editor_rule_tester), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        OutlinedTextField(
            value = draft.sampleText,
            onValueChange = { viewModel.draft = draft.copy(sampleText = it) },
            label = { Text(stringResource(R.string.rule_editor_paste_a_real_bank_message)) },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )

        // Live preview: recompiled on every keystroke, same code path as the services.
        val result = remember(draft) { viewModel.testAgainstSample(draft) }

        if (draft.sampleText.isNotBlank()) {
            MMCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (result == null) {
                        Text(stringResource(R.string.rule_editor_no_match), color = MaterialTheme.colorScheme.error)
                    } else {
                        Text(stringResource(R.string.rule_editor_match), color = MMTheme.colors.moneyIn, style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.rule_editor_result_amount, moneyLabel(result.amount, result.currencyCode, hidden)))
                        Text(stringResource(R.string.rule_editor_screen_direction, directionLabel(result.direction)))
                        Text(stringResource(R.string.rule_editor_result_merchant, result.merchant ?: "—"))
                        Text(
                            stringResource(
                                R.string.rule_editor_result_account,
                                viewModel.assignedAccountName ?: stringResource(R.string.rule_editor_result_account_auto),
                            ),
                        )
                    }
                    if (draft.senderPattern.isNotBlank()) {
                        Text(
                            stringResource(R.string.rule_editor_sender_not_tested),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = { viewModel.save(onDone) },
                enabled = draft.canSave && !viewModel.busy,
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(R.string.rule_editor_save_rule)) }
            if (viewModel.isEditing) {
                MMOutlinedButton(
                    onClick = { askDelete = true },
                    enabled = !viewModel.busy,
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.bills_delete)) }
            } else {
                MMOutlinedButton(onClick = ::close, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.backup_diagnostics_cancel)) }
            }
        }
    }
    }

    if (askDiscard) {
        MMDialog(
            title = stringResource(R.string.transaction_editor_discard_changes),
            text = stringResource(R.string.transaction_editor_what_you_entered_here_has),
            confirmLabel = stringResource(R.string.transaction_editor_discard),
            onConfirm = { askDiscard = false; onDone() },
            onDismiss = { askDiscard = false },
            kind = DialogKind.DESTRUCTIVE,
            dismissLabel = stringResource(R.string.transaction_editor_keep_editing),
        )
    }
    if (askDelete) {
        MMDialog(
            title = stringResource(R.string.rule_editor_delete_question),
            text = stringResource(R.string.rule_editor_delete_body),
            confirmLabel = stringResource(R.string.bills_delete),
            onConfirm = { askDelete = false; viewModel.delete(onDone) },
            onDismiss = { askDelete = false },
            kind = DialogKind.DESTRUCTIVE,
        )
    }
}

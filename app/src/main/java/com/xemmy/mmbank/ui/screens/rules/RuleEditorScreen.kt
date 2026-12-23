package com.xemmy.mmbank.ui.screens.rules

import androidx.compose.foundation.layout.PaddingValues
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.AmountInput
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
import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.ParsedTransaction
import com.xemmy.mmbank.domain.model.ParsingRule
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.parser.RuleCompiler
import com.xemmy.mmbank.domain.parser.TransactionParser
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.theme.LedgerColors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class RuleEditorViewModel(
    savedStateHandle: SavedStateHandle,
    private val container: AppContainer,
) : ViewModel() {

    private val ruleId: Long = savedStateHandle["ruleId"] ?: -1L
    val isEditing: Boolean get() = ruleId > 0

    var name by mutableStateOf("")
    var pattern by mutableStateOf("")
    var senderPattern by mutableStateOf("")
    var direction by mutableStateOf(TransactionDirection.DEBIT)
    var defaultCurrency by mutableStateOf("")
    var priorityText by mutableStateOf("100")
    var sampleText by mutableStateOf("")
    /** Account matched transactions are pinned to; null = detect from the message. */
    var assignAccountId by mutableStateOf<Long?>(null)
    /** Kind matched transactions get; null = classify automatically. */
    var assignKind by mutableStateOf<TransactionKind?>(null)
    var accounts by mutableStateOf<List<Account>>(emptyList())
        private set
    var loaded by mutableStateOf(false)
        private set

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
                    name = rule.name
                    pattern = rule.pattern
                    senderPattern = rule.senderPattern.orEmpty()
                    direction = rule.direction
                    defaultCurrency = rule.defaultCurrency.orEmpty()
                    priorityText = rule.priority.toString()
                    sampleText = rule.sampleText.orEmpty()
                    assignAccountId = rule.assignAccountId
                    assignKind = rule.assignKind
                }
            }
            loaded = true
        }
    }

    val assignedAccountName: String?
        get() = accounts.firstOrNull { it.id == assignAccountId }?.name

    val patternError: String? get() = RuleCompiler.validate(pattern)
    val senderError: String? get() = RuleCompiler.validateSender(senderPattern)

    /** Runs the current pattern against the sample text exactly as the live pipeline would. */
    fun testAgainstSample(): ParsedTransaction? {
        val rule = buildRule() ?: return null
        val compiled = RuleCompiler.compile(rule) ?: return null
        return TransactionParser(listOf(compiled), container.preferences.defaultCurrency).parse(
            CapturedMessage(
                source = TransactionSource.MANUAL,
                sender = null,
                title = null,
                body = sampleText,
                timestampMillis = System.currentTimeMillis(),
            )
        )
    }

    private fun buildRule(): ParsingRule? {
        if (name.isBlank() || patternError != null || senderError != null) return null
        return RuleEditorMerge.apply(
            original = original,
            id = if (isEditing) ruleId else 0,
            name = name.trim(),
            pattern = pattern,
            senderPattern = senderPattern.trim().takeIf { it.isNotEmpty() },
            direction = direction,
            defaultCurrency = defaultCurrency.trim().uppercase().takeIf { it.isNotEmpty() },
            priority = AmountInput.wholeNumber(priorityText) ?: 100,
            sampleText = sampleText.takeIf { it.isNotBlank() },
            assignAccountId = assignAccountId,
            assignKind = assignKind,
        )
    }

    fun save(onDone: () -> Unit) {
        val rule = buildRule() ?: return
        viewModelScope.launch {
            container.parsingRuleRepository.save(rule)
            // Pin the account onto the transactions this rule already captured
            // but left unassigned (e.g. Tabby messages carry no card number),
            // so setting "Assign matches to" fixes history, not just new capture.
            rule.assignAccountId?.let { accountId ->
                runCatching { container.transactionRepository.assignAccountForRule(rule.name, accountId) }
                    .onFailure { container.recordError("RuleEditor.backfillAssign", it) }
            }
            onDone()
        }
    }

    fun delete(onDone: () -> Unit) {
        if (!isEditing) return onDone()
        viewModelScope.launch {
            container.parsingRuleRepository.delete(ruleId)
            onDone()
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

    MMScaffold(
        title = stringResource(if (viewModel.isEditing) R.string.rule_editor_edit_rule else R.string.rule_editor_new_rule),
        onBack = onDone,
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
            value = viewModel.name,
            onValueChange = { viewModel.name = it },
            label = { Text(stringResource(R.string.rule_editor_rule_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = viewModel.pattern,
            onValueChange = { viewModel.pattern = it },
            label = { Text(stringResource(R.string.rule_editor_regex_pattern_must_contain_amount)) },
            textStyle = mono,
            minLines = 3,
            isError = viewModel.pattern.isNotBlank() && viewModel.patternError != null,
            supportingText = {
                val error = viewModel.patternError
                if (viewModel.pattern.isNotBlank() && error != null) {
                    Text(error, color = MaterialTheme.colorScheme.error)
                } else {
                    Text(stringResource(R.string.rule_editor_optional_groups_currency_and_merchant))
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = viewModel.senderPattern,
            onValueChange = { viewModel.senderPattern = it },
            label = { Text(stringResource(R.string.rule_editor_sender_filter_regex_optional_sms)) },
            textStyle = mono,
            singleLine = true,
            isError = viewModel.senderError != null,
            supportingText = viewModel.senderError?.let { e -> { Text(e, color = MaterialTheme.colorScheme.error) } },
            modifier = Modifier.fillMaxWidth(),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransactionDirection.entries.forEach { entry ->
                MMFilterChip(
                    label = entry.name,
                    selected = viewModel.direction == entry,
                    onClick = { viewModel.direction = entry },
                )
            }
        }

        // Default assign: pin every match of this rule to one account. Wins
        // over the card-number detection — made for messages that never carry
        // an account number (e.g. Tabby Card vs Tabby Cash).
        var accountMenuOpen by remember { mutableStateOf(false) }
        Box {
            MMOutlinedButton(onClick = { accountMenuOpen = true }) {
                Text("Assign matches to: " + (viewModel.assignedAccountName ?: "detect from message"))
            }
            DropdownMenu(expanded = accountMenuOpen, onDismissRequest = { accountMenuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.rule_editor_detect_from_message_default)) },
                    onClick = {
                        accountMenuOpen = false
                        viewModel.assignAccountId = null
                    },
                )
                viewModel.accounts.forEach { account ->
                    DropdownMenuItem(
                        text = { Text(account.name) },
                        onClick = {
                            accountMenuOpen = false
                            viewModel.assignAccountId = account.id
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
                Text("Matches are: " + (viewModel.assignKind?.label ?: "detect automatically"))
            }
            DropdownMenu(expanded = kindMenuOpen, onDismissRequest = { kindMenuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.rule_editor_detect_automatically_default)) },
                    onClick = {
                        kindMenuOpen = false
                        viewModel.assignKind = null
                    },
                )
                TransactionKind.entries
                    .filter { it.fixedDirection == null || it.fixedDirection == viewModel.direction }
                    .forEach { kind ->
                        DropdownMenuItem(
                            text = { Text(kind.label) },
                            onClick = {
                                kindMenuOpen = false
                                viewModel.assignKind = kind
                            },
                        )
                    }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = viewModel.defaultCurrency,
                onValueChange = { viewModel.defaultCurrency = it.uppercase().take(3) },
                label = { Text(stringResource(R.string.rule_editor_fallback_currency)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = viewModel.priorityText,
                onValueChange = { viewModel.priorityText = it },
                label = { Text(stringResource(R.string.rule_editor_priority)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }

        Text(stringResource(R.string.rule_editor_rule_tester), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        OutlinedTextField(
            value = viewModel.sampleText,
            onValueChange = { viewModel.sampleText = it },
            label = { Text(stringResource(R.string.rule_editor_paste_a_real_bank_message)) },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )

        // Live preview: recompiled on every keystroke, same code path as the services.
        val result = remember(
            viewModel.pattern, viewModel.sampleText, viewModel.direction,
            viewModel.defaultCurrency, viewModel.name,
        ) {
            if (viewModel.sampleText.isBlank()) null else runCatching { viewModel.testAgainstSample() }.getOrNull()
        }

        if (viewModel.sampleText.isNotBlank()) {
            MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (result == null) {
                        Text(stringResource(R.string.rule_editor_no_match), color = MaterialTheme.colorScheme.error)
                    } else {
                        Text(stringResource(R.string.rule_editor_match), color = LedgerColors.credit, style = MaterialTheme.typography.titleSmall)
                        Text("Amount: ${moneyLabel(result.amount, result.currencyCode, hidden)}")
                        Text(stringResource(R.string.rule_editor_screen_direction, result.direction.name))
                        Text("Merchant: ${result.merchant ?: "—"}")
                        Text("Account: ${viewModel.assignedAccountName ?: "detected from message"}")
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = { viewModel.save(onDone) },
                enabled = viewModel.name.isNotBlank() && viewModel.patternError == null && viewModel.senderError == null,
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(R.string.rule_editor_save_rule)) }
            if (viewModel.isEditing) {
                MMOutlinedButton(
                    onClick = { viewModel.delete(onDone) },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.bills_delete)) }
            } else {
                MMOutlinedButton(onClick = onDone, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.backup_diagnostics_cancel)) }
            }
        }
    }
    }
}

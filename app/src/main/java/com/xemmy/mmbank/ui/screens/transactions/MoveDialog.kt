package com.xemmy.mmbank.ui.screens.transactions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.R
import com.xemmy.mmbank.domain.ledger.OwnMove
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.ui.designsystem.MMAlertDialog
import com.xemmy.mmbank.ui.designsystem.MoneyField
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.designsystem.parseMoneyInput
import com.xemmy.mmbank.ui.screens.accounts.AccountsViewModel
import com.xemmy.mmbank.ui.screens.accounts.QuickAddAccountDialog
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.AmountInput
import kotlinx.coroutines.launch

/** The account picked in the question, kept while its amount is typed. */
internal data class MoveTarget(
    val id: Long,
    val name: String,
    val currency: String,
    /** Just made for this move, with no balance of its own. */
    val blank: Boolean,
) : java.io.Serializable

/**
 * "Where did it go?" / "Where did it come from?" for one payment or several ([OwnMove]). Picking an
 * account that is in another currency asks for the amount that arrived, filled in from the rate.
 * [onDone] runs after an answer, except "Someone else", which runs [onSomeoneElse] so that a category
 * can be picked next; [onCancel] when nothing was answered.
 */
@Composable
fun MoveDialog(
    ids: List<Long>,
    transactions: TransactionsViewModel,
    onCancel: () -> Unit,
    onDone: () -> Unit,
    onSomeoneElse: () -> Unit,
    /** Count this shop's payments as transfers from now on (the sheet's "Remember for …"). */
    rememberKind: Boolean = false,
) {
    val hidden = LocalHideBalances.current
    val say = rememberSay()
    val dates = rememberDateText()
    val scope = rememberCoroutineScope()
    var loaded by remember(ids) { mutableStateOf(false) }
    val choices by produceState<OwnMove.Choices?>(null, ids) {
        value = transactions.moveChoices(ids)
        loaded = true
    }
    var amountFor by rememberSaveable { mutableStateOf<MoveTarget?>(null) }
    var amountText by rememberSaveable { mutableStateOf("") }
    var creating by rememberSaveable { mutableStateOf(false) }

    if (!loaded) return
    val ask = choices
    if (ask == null) {
        LaunchedEffect(ids) { onCancel() }
        return
    }
    val single = ask.rows.singleOrNull()
    val title = stringResource(
        when {
            single == null -> if (ask.incoming) R.string.move_title_many_from else R.string.move_title_many_to
            ask.incoming -> R.string.move_title_from
            else -> R.string.move_title_to
        },
    )

    fun finish(answer: OwnMove.Answer, place: String?) {
        transactions.answerMove(ask, answer, place, rememberKind)
        if (answer == OwnMove.Answer.SomeoneElse) onSomeoneElse() else onDone()
    }

    fun move(target: MoveTarget, arrived: Map<Long, java.math.BigDecimal> = emptyMap()) {
        transactions.moveToAccount(ask, target.id, target.name, target.currency, arrived, target.id.takeIf { target.blank }, rememberKind)
        onDone()
    }

    fun pick(target: MoveTarget) {
        // A matching payment already there is the other side: linked, never added twice.
        val there = ask.candidates.firstOrNull { it.accountId == target.id }
        when {
            there != null -> finish(OwnMove.Answer.Existing(there.id), target.name)
            single != null && !single.currencyCode.equals(target.currency, ignoreCase = true) -> {
                amountText = ""
                amountFor = target
                scope.launch {
                    transactions.converted(single.amount, single.currencyCode, target.currency)?.let { amountText = AmountInput.fieldText(it) }
                }
            }
            else -> move(target)
        }
    }

    val asked = amountFor
    if (asked != null && single != null) {
        val amount = parseMoneyInput(amountText)?.takeIf { it.signum() > 0 }
        MMAlertDialog(
            onDismissRequest = onCancel,
            form = true,
            title = { Text(title) },
            text = {
                MoneyField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    currencyCode = asked.currency,
                    supporting = stringResource(if (ask.incoming) R.string.move_amount_left else R.string.move_amount_arrived, asked.name),
                    required = true,
                    imeAction = ImeAction.Done,
                )
            },
            confirmButton = {
                TextButton(enabled = amount != null, onClick = { amount?.let { move(asked, mapOf(single.id to it)) } }) {
                    Text(stringResource(R.string.preferences_save))
                }
            },
            dismissButton = { TextButton(onClick = { amountFor = null }) { Text(stringResource(R.string.move_back)) } },
        )
        return
    }

    if (creating) {
        NewAccountForMove(
            hidden = hidden,
            onDismiss = { creating = false },
            onCreate = { account ->
                // In this pop-up's scope: the form closes as soon as it has sent the account.
                scope.launch {
                    transactions.saveMoveAccount(account)?.let { id ->
                        pick(MoveTarget(id, account.name, account.currencyCode, blank = account.openingBalance.signum() == 0))
                    }
                }
            },
            onExisting = { account -> pick(MoveTarget(account.id, account.name, account.currencyCode, blank = false)) },
        )
        return
    }

    val names = remember(ask) { ask.accounts.associate { it.id to it.name } }
    val summary = if (single == null) {
        pluralStringResource(R.plurals.move_payments, ask.rows.size, ask.rows.size.toString())
    } else {
        joinText(
            listOfNotNull(
                moneyLabel(single.amount, single.currencyCode, hidden),
                single.merchant?.takeIf { it.isNotBlank() } ?: single.sender,
                dates.shortDateTime(single.timestampMillis),
            ),
        )
    }
    MMAlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column {
                Text(
                    summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MMTheme.colors.textSecondary,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                if (ask.candidates.isNotEmpty()) {
                    Heading(stringResource(R.string.move_already_in_activity))
                    ask.candidates.take(MAX_CANDIDATES).forEach { other ->
                        val place = other.accountId?.let(names::get)
                        ChoiceRow(
                            title = joinText(
                                listOfNotNull(
                                    place ?: stringResource(R.string.transactions_unassigned),
                                    other.merchant?.takeIf { it.isNotBlank() },
                                ),
                            ),
                            detail = joinText(
                                listOf(moneyLabel(other.amount, other.currencyCode, hidden), dates.shortDateTime(other.timestampMillis)),
                            ),
                            onClick = { finish(OwnMove.Answer.Existing(other.id), place ?: other.merchant) },
                        )
                    }
                    HorizontalDivider(color = MMTheme.colors.borderSubtle, modifier = Modifier.padding(vertical = 4.dp))
                }
                ChoiceRow(
                    title = stringResource(R.string.move_someone_else),
                    detail = stringResource(if (ask.incoming) R.string.move_counts_income else R.string.move_counts_spending),
                    onClick = { finish(OwnMove.Answer.SomeoneElse, null) },
                )
                Heading(stringResource(R.string.move_my_accounts))
                ask.accounts.forEach { account ->
                    val there = ask.candidates.firstOrNull { it.accountId == account.id }
                    ChoiceRow(
                        title = account.name,
                        detail = when {
                            there != null -> say("move_there", "Already there at %1\$s: it will be linked", dates.time(there.timestampMillis))
                            single != null && !single.currencyCode.equals(account.currencyCode, ignoreCase = true) -> account.currencyCode
                            else -> null
                        },
                        onClick = { pick(MoveTarget(account.id, account.name, account.currencyCode, blank = false)) },
                    )
                }
                ask.exchange?.let { exchange ->
                    ChoiceRow(
                        title = exchange,
                        detail = stringResource(R.string.move_exchange_about, exchange),
                        onClick = { finish(OwnMove.Answer.Exchange(exchange), exchange) },
                    )
                }
                ChoiceRow(title = stringResource(R.string.move_new_account), detail = null, onClick = { creating = true })
                ChoiceRow(
                    title = stringResource(R.string.move_not_in_app),
                    detail = stringResource(if (ask.incoming) R.string.move_not_income else R.string.move_not_spending),
                    onClick = { finish(OwnMove.Answer.NotInApp, null) },
                )
            }
        },
        confirmButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

/** The Accounts page's quick form, with its "you already have this one" check. */
@Composable
private fun NewAccountForMove(
    hidden: Boolean,
    onDismiss: () -> Unit,
    onCreate: (Account) -> Unit,
    onExisting: (Account) -> Unit,
) {
    val accounts: AccountsViewModel = viewModel(factory = AppViewModelProvider.Factory)
    // Read, so that the form's check for an account that exists already sees them.
    accounts.uiState.collectAsStateWithLifecycle().value
    QuickAddAccountDialog(
        defaultCurrency = accounts.defaultCurrency,
        hidden = hidden,
        plan = accounts::planQuickAdd,
        onCreate = onCreate,
        onUpdate = { plan, updateBalance ->
            accounts.applyUpdate(plan, updateBalance)
            onExisting(plan.existing)
        },
        planUpdateOf = accounts::planUpdateOf,
        onMoreDetails = null,
        onDismiss = onDismiss,
    )
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MMTheme.colors.textSecondary,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() },
    )
}

/** One answer to tap. */
@Composable
private fun ChoiceRow(title: String, detail: String?, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MMTheme.colors.textPrimary)
        detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.textSecondary) }
    }
}

/** A short list to pick from, nearest in time first. */
private const val MAX_CANDIDATES = 3

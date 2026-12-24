package com.xemmy.mmbank.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.R
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.model.Currencies
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.DialogList
import com.xemmy.mmbank.ui.designsystem.MMAlertDialog
import com.xemmy.mmbank.ui.designsystem.SearchField
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.joinText
import com.xemmy.mmbank.ui.util.offMain
import com.xemmy.mmbank.ui.util.recoverAndRetry
import com.xemmy.mmbank.ui.util.stringResource
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/**
 * The one way to say which currency something is in (0.197.0, DesignLintTest): the field shows the code
 * and opens a list with names, found by code, name or country in either language. Seven forms used to
 * take a typed code; a slip ("ADE") was saved and then never converted.
 */
@Composable
fun CurrencyField(
    code: String,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = stringResource(R.string.subscription_manual_ui_currency),
    /** Write the currency's name below the field: for a field as wide as the form. */
    named: Boolean = false,
    /** Shown in place of the name, in the error colour. */
    error: String? = null,
    /** Offers "no currency of its own" first in the list, picked as "": it then follows this code, the main currency. */
    follows: String? = null,
    /** Leaves out coins and codes that are not in the list: for the currency every total is shown in. */
    moneyOnly: Boolean = false,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val locale = appLocale()
    val shown = code.ifBlank { follows.orEmpty() }
    val name = if (code.isBlank() && follows != null) stringResource(R.string.preferences_default_currency) else remember(code, locale) { Currencies.name(code, locale) }
    val below = error ?: name.takeIf { named }
    val spoken = joinText(listOfNotNull(label, shown.takeIf { it.isNotBlank() }, name, error), ", ")
    Box(modifier) {
        OutlinedTextField(
            value = shown,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label, maxLines = 1) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
            isError = error != null,
            supportingText = below?.let { { Text(it) } },
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
        )
        // Over the field: a read-only field takes the focus and shows a cursor instead of being a button.
        Box(
            Modifier
                .matchParentSize()
                .padding(top = 8.dp)
                .clip(MaterialTheme.shapes.small)
                .clickable(role = Role.DropdownList) {
                    focus.clearFocus()
                    open = true
                }
                .semantics { contentDescription = spoken },
        )
    }
    if (open) {
        CurrencyPickerDialog(
            selected = code,
            follows = follows,
            moneyOnly = moneyOnly,
            onPick = {
                open = false
                onPick(it)
            },
            onDismiss = { open = false },
        )
    }
}

@Composable
private fun CurrencyPickerDialog(
    selected: String,
    follows: String?,
    moneyOnly: Boolean,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    viewModel: CurrencyPickerViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val known by viewModel.known.collectAsStateWithLifecycle()
    val locale = appLocale()
    var query by rememberSaveable { mutableStateOf("") }
    // The chosen one is always near the top, and in the list even when only an old payment knows it.
    val mine = remember(known, selected, moneyOnly) {
        (listOf(selected) + known?.mine.orEmpty()).filter { Currencies.isCode(it) && !(moneyOnly && it in Currencies.CRYPTO) }.distinct()
    }
    val catalogue by produceState<List<Currencies.Entry>?>(null, locale, mine, moneyOnly) {
        value = offMain { Currencies.catalogue(locale, also = mine).filter { !moneyOnly || it.code !in Currencies.CRYPTO } }
    }

    MMAlertDialog(
        onDismissRequest = onDismiss,
        scrolls = false,
        title = { Text(stringResource(R.string.currency_choose)) },
        text = {
            // As tall as there is room for from the start: the pop-up doesn't change size with every letter.
            Column(Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
                SearchField(query, { query = it }, Modifier.padding(bottom = MMSpacing.sm), stringResource(R.string.currency_search))
                val entries = catalogue
                val state = known
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (entries != null && state != null) {
                        CurrencyList(entries, mine, state, query, selected, follows, offerTyped = !moneyOnly, onPick = onPick)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

@Composable
private fun CurrencyList(
    catalogue: List<Currencies.Entry>,
    mine: List<String>,
    known: CurrencyPickerViewModel.Known,
    query: String,
    selected: String,
    follows: String?,
    offerTyped: Boolean,
    onPick: (String) -> Unit,
) {
    val found = remember(catalogue, mine, query) { Currencies.search(catalogue, mine, query) }
    val typed = remember(catalogue, found, query, offerTyped) { if (offerTyped) Currencies.unlisted(catalogue, found, query) else null }
    val groups = remember(catalogue, mine) { Currencies.groups(catalogue, mine) }
    val list = rememberLazyListState()
    // Another search starts at its best match, not where the last one was scrolled to.
    LaunchedEffect(query) { list.scrollToItem(0) }

    DialogList(state = list) {
        if (query.isBlank()) {
            if (follows != null) {
                item(key = "follows") {
                    CurrencyRow(code = null, name = stringResource(R.string.currency_default, follows), note = null, selected = selected.isBlank()) { onPick("") }
                }
            }
            groups.forEach { (group, entries) ->
                item(key = group.listKey) { GroupTitle(group) }
                items(entries, key = { it.code }) { entry -> EntryRow(entry, known, selected, onPick) }
            }
        } else {
            items(found, key = { it.code }) { entry -> EntryRow(entry, known, selected, onPick) }
            if (typed != null) {
                item(key = "typed") {
                    CurrencyRow(
                        code = typed,
                        name = stringResource(R.string.currency_use_typed, typed),
                        note = stringResource(R.string.currency_use_typed_about),
                        selected = false,
                    ) { onPick(typed) }
                }
            } else if (found.isEmpty()) {
                item(key = "nothing") {
                    Text(
                        stringResource(R.string.currency_none_found, query.trim()),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = MMSpacing.md),
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupTitle(group: Currencies.Group) {
    Text(
        stringResource(
            when (group) {
                Currencies.Group.YOURS -> R.string.currency_group_yours
                Currencies.Group.COMMON -> R.string.currency_group_common
                Currencies.Group.ALL -> R.string.currency_group_all
            },
        ),
        style = MaterialTheme.typography.labelMedium,
        color = MMTheme.colors.textSecondary,
        modifier = Modifier.padding(top = MMSpacing.md, bottom = MMSpacing.xs).semantics { heading() },
    )
}

@Composable
private fun EntryRow(entry: Currencies.Entry, known: CurrencyPickerViewModel.Known, selected: String, onPick: (String) -> Unit) {
    CurrencyRow(
        code = entry.code,
        name = entry.name.orEmpty(),
        note = if (known.converts(entry.code)) null else stringResource(R.string.currency_no_rate),
        selected = entry.code == selected,
    ) { onPick(entry.code) }
}

@Composable
private fun CurrencyRow(code: String?, name: String, note: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(vertical = MMSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(MMSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (code != null) {
            Text(
                code,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MMTheme.colors.textPrimary,
                modifier = Modifier.widthIn(min = 52.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, color = MMTheme.colors.textPrimary)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MMTheme.colors.textSecondary)
        }
        if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}

/** The app's language, not the phone's: the two differ when the user set a language for this app. */
@Composable
private fun appLocale(): Locale {
    val tag = stringResource(R.string.date_language)
    return remember(tag) { Locale.forLanguageTag(tag) }
}

/** What the list needs to know about the user's money. */
class CurrencyPickerViewModel(container: AppContainer) : ViewModel() {

    /** [mine]: the default currency, then those in use, the most used first. [rated]: those with a rate; empty = none stored. */
    data class Known(val mine: List<String>, val rated: Set<String>) {
        /** Before the first fetch nothing has a rate, and saying so on every row would help nobody. */
        fun converts(code: String): Boolean = rated.isEmpty() || code in rated
    }

    val known: StateFlow<Known?> = combine(
        container.defaultCurrency,
        container.ratesRepository.observeCurrenciesInUse(),
        container.ratesRepository.observeRates(),
    ) { base, inUse, rates ->
        val rated = rates.filter { it.baseCode == base }.mapTo(mutableSetOf()) { it.quoteCode }
        Known(mine = (listOf(base) + inUse).distinct(), rated = if (rated.isEmpty()) emptySet() else rated + base)
    }.flowOn(Dispatchers.Default)
        .recoverAndRetry("CurrencyPickerViewModel", container) { Known(listOf(container.defaultCurrency.value), emptySet()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

package com.xemmy.mmbank.ui.quickadd

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.xemmy.mmbank.MMBankApp
import com.xemmy.mmbank.R
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.usecase.QuickAdd
import com.xemmy.mmbank.domain.usecase.ShopSuggestions
import com.xemmy.mmbank.ui.screens.transactions.ShopSuggestionChips
import com.xemmy.mmbank.ui.util.offMain
import com.xemmy.mmbank.ui.designsystem.MMButtonRow
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMKeyboard
import com.xemmy.mmbank.ui.designsystem.last
import com.xemmy.mmbank.ui.designsystem.sanitizeMoneyInput
import com.xemmy.mmbank.ui.theme.MMbankTheme
import com.xemmy.mmbank.ui.util.stringResource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The quick-add sheet (backlog B.5 #1): an amount, an optional merchant, Save.
 * Opened from the launcher shortcut or the Quick Settings tile
 * ([QuickAddTileService]) so a cash purchase is recorded without opening the
 * app. It only ever *adds* one manual spend -- it shows no ledger data -- so
 * it needs no app-lock gate of its own; the tile asks the phone to be
 * unlocked first.
 */
class QuickAddActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as MMBankApp).container
        setContent {
            val themeMode by container.themeMode.collectAsStateWithLifecycle()
            val colorPalette by container.colorPalette.collectAsStateWithLifecycle()
            val motionLevel by container.motionLevel.collectAsStateWithLifecycle()
            MMbankTheme(darkTheme = themeMode.resolve(androidx.compose.foundation.isSystemInDarkTheme()), palette = colorPalette, motion = motionLevel) {
                // Shop names are the user's history, and this sheet opens past the app lock.
                val shops by produceState(emptyList<ShopSuggestions.Shop>()) {
                    if (!container.preferences.appLockEnabled) {
                        value = runCatching {
                            offMain { ShopSuggestions.index(container.transactionRepository.getAllShown(), TransactionDirection.DEBIT) }
                        }.getOrDefault(emptyList())
                    }
                }
                QuickAddSheet(
                    currency = container.preferences.defaultCurrency,
                    shops = shops,
                    onCancel = { finish() },
                    onSave = { amount, merchant, report ->
                        lifecycleScope.launch {
                            val accounts = runCatching { container.accountRepository.observeActive().first() }.getOrDefault(emptyList())
                            val category = runCatching { container.typedCategory.of(merchant) }.getOrNull()
                            when (val result = QuickAdd.build(
                                amount, merchant, container.preferences.defaultCurrency, accounts, System.currentTimeMillis(),
                                fallbackAccountId = com.xemmy.mmbank.domain.account.DefaultAccount.pick(container.shownPreferences.lastManualAccountId, accounts),
                                category = category,
                                person = container.shownPreferences.defaultPerson,
                                say = container.say,
                            )) {
                                is QuickAdd.Result.Invalid -> report(result.reason)
                                // Finished even if the sheet is closed meanwhile.
                                is QuickAdd.Result.Ok -> container.userAction("QuickAddActivity.save") {
                                    container.transactionRepository.recordManual(result.transaction)
                                }.await()
                                    .onSuccess {
                                        val saved = QuickAdd.savedText(category?.name, container.demoModeEnabled.value, container.say)
                                        Toast.makeText(this@QuickAddActivity, saved, Toast.LENGTH_SHORT).show()
                                        finish()
                                    }
                                    .onFailure { report(container.say("action_failed", "That didn't work. Please try again.")) }
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun QuickAddSheet(
    currency: String,
    shops: List<ShopSuggestions.Shop>,
    onCancel: () -> Unit,
    onSave: (amount: String, merchant: String, report: (String) -> Unit) -> Unit,
) {
    // Saveable: rotating the phone mid-entry keeps what was typed.
    var amount by rememberSaveable { mutableStateOf("") }
    var merchant by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    // True from the tap until the save fails (success closes the sheet): a double tap saved two spends.
    var saving by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val save = {
        if (!saving) {
            saving = true
            onSave(amount, merchant) { error = it; saving = false }
        }
    }

    // A scrim over the launcher: tapping outside the card dismisses it, unless something was typed.
    val empty = amount.isBlank() && merchant.isBlank()
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(enabled = empty, onClick = onCancel),
        contentAlignment = Alignment.Center,
    ) {
        // Clear of the keyboard: on Android 15 the window no longer shrinks for it by itself,
        // and on a small phone Save would sit underneath.
        MMCard(
            Modifier
                .systemBarsPadding()
                .imePadding()
                .fillMaxWidth()
                .padding(24.dp)
                .clickable(enabled = false) {},
            contentPadding = PaddingValues(0.dp),
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.quick_add_long_label), style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = sanitizeMoneyInput(it); error = null },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    singleLine = true,
                    label = { Text(stringResource(R.string.bills_screen_amount, currency)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                )
                OutlinedTextField(
                    value = merchant,
                    onValueChange = { merchant = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.activity_merchant_description_optional)) },
                    keyboardOptions = MMKeyboard.Name.last(),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                )
                val offered = remember(shops, merchant) { ShopSuggestions.matching(shops, merchant) }
                ShopSuggestionChips(offered) { merchant = it; error = null }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                MMButtonRow(atEnd = true) {
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.backup_diagnostics_cancel)) }
                    Button(enabled = !saving, onClick = save) { Text(stringResource(R.string.preferences_save)) }
                }
            }
        }
    }
}

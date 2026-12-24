package com.xemmy.mmbank.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.model.MerchantAlias
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.util.stringResource
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class MerchantRenamesViewModel(private val container: AppContainer) : ViewModel() {
    val aliases: StateFlow<List<MerchantAlias>> = container.merchantAliasRepository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun delete(alias: MerchantAlias) {
        container.userAction("MerchantRenamesViewModel.delete") { container.merchantAliasRepository.delete(alias.fromKey) }
    }
}

/** Settings > Merchant renames: the "also rename future messages" rules, each deletable. */
@Composable
fun MerchantRenamesSettingsScreen(
    onBack: () -> Unit,
    viewModel: MerchantRenamesViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val aliases by viewModel.aliases.collectAsStateWithLifecycle()
    SettingsSubpage(SettingsEntry.MERCHANT_RENAMES, onBack = onBack) {
        HiddenInDemo {
            Text(
                stringResource(R.string.renames_about),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (aliases.isEmpty()) {
                Text(
                    stringResource(R.string.renames_empty),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            aliases.forEach { alias ->
                MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
                    Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(alias.toName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                stringResource(R.string.renames_from, alias.fromKey),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { viewModel.delete(alias) }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.cd_delete_rename_of, alias.fromKey))
                        }
                    }
                }
            }
        }
    }
}

package com.xemmy.mmbank.ui.screens.settings

import androidx.compose.foundation.layout.PaddingValues
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.auth.BiometricAuthManagerImpl
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.util.stringResource
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Subpage: Demo mode (biometric-gated sample-data toggle)
// ---------------------------------------------------------------------------

@Composable
fun DemoSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    SettingsSubpage(SettingsEntry.DEMO, onBack = onBack, message = viewModel.statusMessage, onMessageShown = viewModel::clearStatus) {
        DemoModeSection(viewModel)
    }
}

/**
 * Switch that swaps the real ledger, rules and people for disposable sample
 * data. Turning it ON is immediate. Turning it OFF — revealing the real data —
 * requires passing the biometric/device-credential prompt, so someone handed
 * the phone mid-demo can't get back to the real accounts. Real data is never
 * modified, only hidden; the whole feature needs a device lock so demo mode can
 * always be exited.
 */
@Composable
private fun DemoModeSection(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val scope = rememberCoroutineScope()
    val canAuthenticate = remember { BiometricAuthManagerImpl.canAuthenticate(context) }
    var disabling by remember { mutableStateOf(false) }

    val promptTitle = stringResource(R.string.demo_prompt_title)
    val promptSubtitle = stringResource(R.string.demo_prompt_subtitle)
    Text(
        stringResource(R.string.demo_about),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
        SettingsSwitchRow(
            title = stringResource(R.string.demo_demo_mode),
            description = stringResource(
                when {
                    !canAuthenticate -> R.string.demo_unavailable
                    viewModel.demoModeEnabled -> R.string.demo_is_on
                    else -> R.string.demo_is_off
                },
            ),
            checked = viewModel.demoModeEnabled,
            enabled = canAuthenticate && !viewModel.busy && !disabling && activity != null,
            onCheckedChange = { wantEnabled ->
                if (wantEnabled) {
                    viewModel.enableDemoMode()
                } else if (activity != null) {
                    disabling = true
                    scope.launch {
                        try {
                            val ok = BiometricAuthManagerImpl(activity).promptAuth(title = promptTitle, subtitle = promptSubtitle)
                            if (ok) viewModel.disableDemoMode()
                        } finally {
                            disabling = false
                        }
                    }
                }
            },
        )
    }
}

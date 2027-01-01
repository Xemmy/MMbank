package com.xemmy.mmbank.ui.screens.settings

import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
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
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Subpage: Security (biometric app lock)
// ---------------------------------------------------------------------------

@Composable
fun SecuritySettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    SettingsSubpage(SettingsEntry.SECURITY, onBack = onBack, message = viewModel.statusMessage, onMessageShown = viewModel::clearStatus) {
        MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) { AppLockSection(viewModel) }
        SecurityPinSection(
            hasAppPin = viewModel.hasAppPin,
            secureScreen = viewModel.secureScreen,
            onSetPin = viewModel::setAppPin,
            onRemovePin = viewModel::removeAppPin,
            onSecureScreen = viewModel::updateSecureScreen,
        )
    }
}

/**
 * Opt-in biometric app lock: the switch, and the idle-timeout picker while it
 * is on. ENABLING requires passing the biometric/device-credential prompt
 * right there — both to prove the prompt works on this device before it can
 * gate the app, and so a passer-by with the phone in hand can't silently arm
 * a lock. Disabling is immediate (the user already authenticated to be here).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppLockSection(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val scope = rememberCoroutineScope()
    val canAuthenticate = remember { BiometricAuthManagerImpl.canAuthenticate(context) }
    // An app PIN can open the lock on its own (see AppPinGate.lockUsable).
    val lockUsable = canAuthenticate || viewModel.hasAppPin
    var enabling by remember { mutableStateOf(false) }

    val promptTitle = stringResource(R.string.security_prompt_title)
    val promptSubtitle = stringResource(R.string.security_prompt_subtitle)
    SettingsSwitchRow(
        title = stringResource(R.string.security_app_lock),
        description = when {
            canAuthenticate -> stringResource(R.string.security_app_lock_about)
            viewModel.hasAppPin -> stringResource(R.string.security_app_lock_about_pin)
            else -> stringResource(R.string.security_app_lock_unavailable)
        },
        checked = viewModel.appLockEnabled,
        enabled = lockUsable && !enabling && activity != null,
        onCheckedChange = { wantEnabled ->
            if (!wantEnabled) {
                viewModel.updateAppLockEnabled(false)
            } else if (!canAuthenticate && viewModel.hasAppPin) {
                // No system prompt on this phone: the app PIN set below opens the lock.
                viewModel.updateAppLockEnabled(true)
            } else if (activity != null) {
                enabling = true
                scope.launch {
                    try {
                        val ok = BiometricAuthManagerImpl(activity).promptAuth(title = promptTitle, subtitle = promptSubtitle)
                        if (ok) viewModel.updateAppLockEnabled(true)
                    } finally {
                        enabling = false
                    }
                }
            }
        },
    )

    if (viewModel.appLockEnabled) {
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(stringResource(R.string.security_ask_again), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.security_ask_again_about),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val say = rememberSay()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                APP_LOCK_TIMEOUT_OPTIONS_MIN.forEach { minutes ->
                    MMFilterChip(
                        label = appLockTimeoutLabel(minutes, say),
                        selected = viewModel.appLockTimeoutMinutes == minutes,
                        onClick = { viewModel.updateAppLockTimeout(minutes) },
                    )
                }
            }
        }
    }
}

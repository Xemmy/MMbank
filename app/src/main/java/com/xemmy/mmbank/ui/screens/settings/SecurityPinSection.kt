package com.xemmy.mmbank.ui.screens.settings

import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.ui.auth.PinPad
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.util.stringResource

/**
 * App PIN and screenshot blocking, under Security.
 *
 * - **App PIN**: the lock's own 4-8 digit secret. It works on phones with no
 *   screen lock, is separate from the phone's unlock PIN, and keeps the lock
 *   openable if the phone's screen lock is later removed.
 * - **Block screenshots**: `FLAG_SECURE` app-wide, which also blanks MMbank's
 *   thumbnail in Recents.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SecurityPinSection(
    hasAppPin: Boolean,
    secureScreen: Boolean,
    onSetPin: (String) -> Unit,
    onRemovePin: () -> Unit,
    onSecureScreen: (Boolean) -> Unit,
) {
    var settingPin by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }

    SettingsSection(stringResource(R.string.security_pin_section_app_pin)) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(if (hasAppPin) R.string.security_pin_set_about else R.string.security_pin_none_about),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MMOutlinedButton(onClick = { settingPin = true }) {
                    Text(stringResource(if (hasAppPin) R.string.security_change_pin else R.string.security_set_pin))
                }
                if (hasAppPin) {
                    TextButton(onClick = { confirmRemove = true }) { Text(stringResource(R.string.security_pin_section_remove_pin)) }
                }
            }
        }
    }

    SettingsSection(stringResource(R.string.security_privacy)) {
        SettingsSwitchRow(
            title = stringResource(R.string.security_pin_section_block_screenshots),
            description = stringResource(R.string.security_screenshots_about),
            checked = secureScreen,
            onCheckedChange = onSecureScreen,
        )
    }

    if (settingPin) {
        SetPinDialog(
            onDone = { pin ->
                settingPin = false
                onSetPin(pin)
            },
            onDismiss = { settingPin = false },
        )
    }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.security_pin_section_remove_the_app_pin)) },
            text = {
                Text(stringResource(R.string.security_remove_pin_about))
            },
            confirmButton = {
                TextButton(onClick = { confirmRemove = false; onRemovePin() }) { Text(stringResource(R.string.categories_and_people_remove)) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
        )
    }
}

/** Enter the new PIN, then again to confirm. */
@Composable
private fun SetPinDialog(onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var first by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val mismatch = stringResource(R.string.security_pin_mismatch)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
        text = {
            PinPad(
                title = stringResource(if (first == null) R.string.security_choose_pin else R.string.security_enter_again),
                message = message,
                messageIsError = message != null,
                onSubmit = { pin ->
                    val chosen = first
                    when {
                        chosen == null -> {
                            first = pin
                            message = null
                        }
                        chosen == pin -> onDone(pin)
                        else -> {
                            first = null
                            message = mismatch
                        }
                    }
                },
            )
        },
    )
}

package com.xemmy.mmbank.ui.screens.settings

import androidx.compose.foundation.layout.PaddingValues
import com.xemmy.mmbank.R
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.util.stringResource
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Subpage: Capture & permissions
// ---------------------------------------------------------------------------

@Composable
fun CaptureSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    var notificationAccessGranted by remember { mutableStateOf(isNotificationAccessGranted(context)) }
    var smsGranted by remember { mutableStateOf(isSmsGranted(context)) }
    var batteryExempt by remember { mutableStateOf(isBatteryExempt(context)) }

    fun refreshPermissionState() {
        notificationAccessGranted = isNotificationAccessGranted(context)
        smsGranted = isSmsGranted(context)
        batteryExempt = isBatteryExempt(context)
    }

    // Re-check whenever the user comes back from system settings.
    LifecycleResumeEffect(Unit) {
        refreshPermissionState()
        onPauseOrDispose { }
    }

    val smsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshPermissionState() }

    SettingsSubpage(SettingsEntry.CAPTURE, onBack = onBack) {
        PermissionCard(
            title = stringResource(R.string.capture_notifications),
            granted = notificationAccessGranted,
            description = stringResource(R.string.capture_notifications_about),
            buttonLabel = stringResource(R.string.capture_open_settings),
            onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
        )

        if (!notificationAccessGranted) {
            MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(R.string.capture_greyed_out),
                        style = MaterialTheme.typography.titleSmall,
                                            )
                    Text(
                        stringResource(R.string.capture_greyed_out_steps),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    MMOutlinedButton(onClick = {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null),
                            )
                        )
                    }) { Text(stringResource(R.string.capture_open_this_app_s_settings)) }
                }
            }
        }

        PermissionCard(
            title = stringResource(R.string.capture_sms),
            granted = smsGranted,
            description = stringResource(R.string.capture_sms_about),
            buttonLabel = stringResource(R.string.capture_sms_allow),
            onClick = { smsPermissionLauncher.launch(Manifest.permission.RECEIVE_SMS) },
        )

        PermissionCard(
            title = stringResource(R.string.capture_battery),
            granted = batteryExempt,
            description = stringResource(R.string.capture_battery_about),
            buttonLabel = stringResource(R.string.capture_battery_allow),
            onClick = {
                runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.fromParts("package", context.packageName, null),
                        )
                    )
                }.recoverCatching {
                    // Some OEM builds don't handle the direct request intent.
                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            },
        )
    }
}

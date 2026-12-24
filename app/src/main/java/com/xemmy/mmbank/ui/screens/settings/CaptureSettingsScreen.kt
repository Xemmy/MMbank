package com.xemmy.mmbank.ui.screens.settings

import androidx.compose.foundation.layout.PaddingValues
import com.xemmy.mmbank.R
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
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.PhoneSettings

// ---------------------------------------------------------------------------
// Subpage: Capture & permissions
// ---------------------------------------------------------------------------

/**
 * The three things capture needs from the phone, each with the way to allow it. Android shows its
 * own question about SMS twice at most and hides some switches from apps installed outside the Play
 * Store, so every refusal is answered here with the way round it.
 */
@Composable
fun CaptureSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val context = LocalContext.current

    var notificationAccessGranted by remember { mutableStateOf(isNotificationAccessGranted(context)) }
    var notificationsStopped by remember { mutableStateOf(viewModel.notificationsStoppedArriving()) }
    var smsGranted by remember { mutableStateOf(isSmsGranted(context)) }
    var batteryExempt by remember { mutableStateOf(isBatteryExempt(context)) }

    fun refreshPermissionState() {
        notificationAccessGranted = isNotificationAccessGranted(context)
        notificationsStopped = viewModel.notificationsStoppedArriving()
        smsGranted = isSmsGranted(context)
        batteryExempt = isBatteryExempt(context)
    }

    // Re-check whenever the user comes back from system settings.
    LifecycleResumeEffect(Unit) {
        refreshPermissionState()
        onPauseOrDispose { }
    }

    val sms = rememberSmsPermission(onAllowed = ::refreshPermissionState)

    SettingsSubpage(SettingsEntry.CAPTURE, onBack = onBack) {
        PermissionCard(
            title = stringResource(R.string.capture_notifications),
            granted = notificationAccessGranted && !notificationsStopped,
            description = if (notificationAccessGranted && notificationsStopped) {
                stringResource(R.string.capture_disconnected)
            } else {
                stringResource(R.string.capture_notifications_about)
            },
            buttonLabel = stringResource(R.string.capture_open_settings),
            // Switching it off and on is what brings a stopped capture back.
            offerWhenGranted = true,
            onClick = { PhoneSettings.open(context, PhoneSettings.Goal.NOTIFICATION_ACCESS) },
        )

        if (!notificationAccessGranted) {
            MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.capture_greyed_out), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.capture_greyed_out_steps),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    MMOutlinedButton(onClick = { PhoneSettings.open(context, PhoneSettings.Goal.THIS_APP) }) {
                        Text(stringResource(R.string.capture_open_this_app_s_settings))
                    }
                }
            }
        }

        if (sms.refused) {
            SmsRefusedCard()
        } else {
            PermissionCard(
                title = stringResource(R.string.capture_sms),
                granted = smsGranted,
                description = stringResource(R.string.capture_sms_about),
                buttonLabel = stringResource(R.string.capture_sms_allow),
                onClick = sms.ask,
            )
        }

        PermissionCard(
            title = stringResource(R.string.capture_battery),
            granted = batteryExempt,
            description = stringResource(R.string.capture_battery_about),
            buttonLabel = stringResource(R.string.capture_battery_allow),
            onClick = { PhoneSettings.open(context, PhoneSettings.Goal.BATTERY) },
        )
    }
}

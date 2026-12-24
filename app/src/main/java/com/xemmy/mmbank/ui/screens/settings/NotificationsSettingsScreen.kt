package com.xemmy.mmbank.ui.screens.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.R
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.designsystem.MMTone
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.NotificationPermission
import com.xemmy.mmbank.util.PhoneSettings

/**
 * Every phone-notification switch in one place, under when it speaks up. Each is off until turned
 * on here. Turning one on asks for the notification permission (Android 13+) the first time and
 * only switches it on once that is granted; when the phone blocks MMbank's notifications, one
 * notice at the top says so and opens the system page. It is re-checked on resume, so allowing
 * them there clears the notice.
 */
@Composable
fun NotificationsSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    // Asked and refused: before that, a first switch simply asks.
    var refused by rememberSaveable { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val blockedText = stringResource(R.string.settings_alerts_blocked_title)

    LifecycleResumeEffect(Unit) {
        allowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
        onPauseOrDispose { }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        allowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (ok) {
            pending?.invoke(true)
        } else {
            refused = true
            message = blockedText
        }
        pending = null
    }

    fun change(on: Boolean, apply: (Boolean) -> Unit) {
        when {
            !on || NotificationManagerCompat.from(context).areNotificationsEnabled() -> apply(on)
            Build.VERSION.SDK_INT >= 33 && !NotificationPermission.granted(context) -> {
                pending = apply
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            else -> {
                refused = true
                message = blockedText
            }
        }
    }

    val anyOn = with(viewModel) {
        subscriptionRemindersEnabled || billRemindersEnabled || unusualChargeAlertsEnabled ||
            newPaymentAlertsEnabled || weeklyDigestEnabled || spendDayAlertsEnabled || paydayRemindersEnabled
    }

    SettingsSubpage(SettingsEntry.NOTIFICATIONS, onBack = onBack, message = message, onMessageShown = { message = null }) {
        if (!allowed && (anyOn || refused)) {
            MMCard(tone = MMTone.DANGER) {
                Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
                    Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.xs)) {
                        Text(blockedText, style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.settings_alerts_blocked_about),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    MMOutlinedButton(onClick = { PhoneSettings.open(context, PhoneSettings.Goal.OWN_NOTIFICATIONS) }) {
                        Text(stringResource(R.string.smart_alerts_section_open_settings))
                    }
                }
            }
        }

        SettingsSection(stringResource(R.string.settings_alerts_group_due)) {
            SettingsSwitchRow(
                title = stringResource(R.string.settings_alert_subscriptions_title),
                description = stringResource(R.string.settings_alert_subscriptions_about),
                checked = viewModel.subscriptionRemindersEnabled,
                onCheckedChange = { change(it, viewModel::updateSubscriptionReminders) },
            )
            SettingsSwitchRow(
                title = stringResource(R.string.settings_alert_bills_title),
                description = stringResource(R.string.settings_alert_bills_about),
                checked = viewModel.billRemindersEnabled,
                onCheckedChange = { change(it, viewModel::updateBillReminders) },
            )
        }

        SettingsSection(stringResource(R.string.settings_alerts_group_spend)) {
            SettingsSwitchRow(
                title = stringResource(R.string.settings_new_payment_alerts_title),
                description = stringResource(R.string.settings_new_payment_alerts_about),
                checked = viewModel.newPaymentAlertsEnabled,
                onCheckedChange = { change(it, viewModel::updateNewPaymentAlerts) },
            )
            SettingsSwitchRow(
                title = stringResource(R.string.settings_alert_unusual_title),
                description = stringResource(R.string.settings_alert_unusual_about),
                checked = viewModel.unusualChargeAlertsEnabled,
                onCheckedChange = { change(it, viewModel::updateUnusualChargeAlerts) },
            )
            SettingsSwitchRow(
                title = stringResource(R.string.channel_spend_day_name),
                description = stringResource(R.string.settings_alert_big_day_about),
                checked = viewModel.spendDayAlertsEnabled,
                onCheckedChange = { change(it, viewModel::updateSpendDayAlerts) },
            )
        }

        SettingsSection(stringResource(R.string.settings_alerts_group_regular)) {
            SettingsSwitchRow(
                title = stringResource(R.string.settings_alert_digest_title),
                description = stringResource(R.string.settings_alert_digest_about),
                checked = viewModel.weeklyDigestEnabled,
                onCheckedChange = { change(it, viewModel::updateWeeklyDigest) },
            )
            SettingsSwitchRow(
                title = stringResource(R.string.settings_alert_payday_title),
                description = stringResource(R.string.settings_alert_payday_about),
                checked = viewModel.paydayRemindersEnabled,
                onCheckedChange = { change(it, viewModel::updatePaydayReminders) },
            )
        }

        Text(
            stringResource(R.string.settings_alerts_private),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

package com.xemmy.mmbank.ui.screens.settings

import androidx.compose.foundation.layout.PaddingValues
import com.xemmy.mmbank.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.CurrencyBitcoin
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Rule
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.diagnostics.Diagnostics
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.theme.LedgerColors
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource

// ---------------------------------------------------------------------------
// Root: grouped menu, modern app style — each row opens a focused subpage.
// ---------------------------------------------------------------------------

@Composable
fun SettingsScreen(
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val context = LocalContext.current
    var capture by remember { mutableStateOf(CaptureLine.WORKING) }
    var crashRecorded by remember { mutableStateOf(false) }
    val say = rememberSay()
    val currency by viewModel.defaultCurrency.collectAsStateWithLifecycle()
    val backup by viewModel.autoBackup.collectAsStateWithLifecycle()
    val menu = SettingsMenuState(
        capture = capture,
        crashRecorded = crashRecorded,
        currency = currency,
        alerts = listOf(
            viewModel.subscriptionRemindersEnabled,
            viewModel.billRemindersEnabled,
            viewModel.unusualChargeAlertsEnabled,
            viewModel.newPaymentAlertsEnabled,
            viewModel.weeklyDigestEnabled,
            viewModel.spendDayAlertsEnabled,
            viewModel.paydayRemindersEnabled,
        ),
        binanceConnected = viewModel.hasBinanceKeys,
        aiEnabled = viewModel.aiParsingEnabled,
        aiMode = viewModel.aiProviderMode,
        appLockEnabled = viewModel.appLockEnabled,
        appLockMinutes = viewModel.appLockTimeoutMinutes,
        demoMode = viewModel.demoModeEnabled,
        lastBackupAt = backup.lastAnyAt,
        autoBackupFailed = backup.failure != null,
    )

    LifecycleResumeEffect(Unit) {
        capture = captureLine(
            isNotificationAccessGranted(context), isSmsGranted(context), isBatteryExempt(context),
            viewModel::notificationsStoppedArriving,
        )
        crashRecorded = Diagnostics.readCrash(context) != null
        viewModel.refreshAppLockState()
        viewModel.refreshDemoState()
        viewModel.refreshAiState()
        onPauseOrDispose { }
    }

    MMScaffold(title = stringResource(R.string.settings_settings), onBack = onBack) { padding ->
    Column(
        Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SettingsGroup.entries.forEach { group ->
            MenuSectionLabel(stringResource(group.titleRes()))
            MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
                Column {
                    group.entries.forEachIndexed { index, entry ->
                        if (index > 0) HorizontalDivider(Modifier.padding(start = 56.dp))
                        MenuRow(
                            icon = entry.icon(),
                            title = entry.title(say),
                            subtitle = entry.about(menu, say),
                            subtitleColor = when {
                                entry == SettingsEntry.CAPTURE && capture == CaptureLine.WORKING -> LedgerColors.credit
                                entry == SettingsEntry.CAPTURE &&
                                    (capture == CaptureLine.STOPPED || capture == CaptureLine.NO_ACCESS) ->
                                    MaterialTheme.colorScheme.error
                                entry == SettingsEntry.DIAGNOSTICS && crashRecorded -> MaterialTheme.colorScheme.error
                                entry == SettingsEntry.BACKUP && backup.failure != null && !viewModel.demoModeEnabled ->
                                    MaterialTheme.colorScheme.error
                                entry == SettingsEntry.DEMO && viewModel.demoModeEnabled -> MaterialTheme.colorScheme.primary
                                else -> null
                            },
                            onClick = { onOpen(entry.route) },
                        )
                    }
                }
            }
        }

        // App version, read from the package at runtime (no BuildConfig needed).
        val versionName = remember {
            runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull() ?: "—"
        }
        Text(
            stringResource(R.string.settings_version, versionName),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 8.dp),
        )
    }
    }
}

private fun SettingsEntry.icon(): ImageVector = when (this) {
    SettingsEntry.CAPTURE -> Icons.Filled.NotificationsActive
    SettingsEntry.IMPORT -> Icons.Filled.ContentPaste
    SettingsEntry.RULES -> Icons.Filled.Rule
    SettingsEntry.AI -> Icons.Filled.AutoAwesome
    SettingsEntry.PREFERENCES -> Icons.Filled.Tune
    SettingsEntry.MONEY_PROFILE -> Icons.Filled.Savings
    SettingsEntry.NOTIFICATIONS -> Icons.Filled.Notifications
    SettingsEntry.CATEGORIES_PEOPLE -> Icons.Filled.Category
    SettingsEntry.LABELS -> Icons.AutoMirrored.Filled.Label
    SettingsEntry.MERCHANT_RENAMES -> Icons.Filled.DriveFileRenameOutline
    SettingsEntry.APPEARANCE -> Icons.Filled.Palette
    SettingsEntry.SECURITY -> Icons.Filled.Lock
    SettingsEntry.BACKUP -> Icons.Filled.Backup
    SettingsEntry.INTEGRITY -> Icons.Filled.VerifiedUser
    SettingsEntry.DATA_HEALTH -> Icons.Filled.HealthAndSafety
    SettingsEntry.BINANCE -> Icons.Filled.CurrencyBitcoin
    SettingsEntry.DIAGNOSTICS -> Icons.Filled.BugReport
    SettingsEntry.DEMO -> Icons.Filled.Science
}

/** The group's heading on screen; [SettingsGroup.title] is its English name for tests. */
private fun SettingsGroup.titleRes(): Int = when (this) {
    SettingsGroup.CAPTURE -> R.string.settings_group_capture
    SettingsGroup.MONEY -> R.string.settings_group_money
    SettingsGroup.APP -> R.string.settings_group_app
    SettingsGroup.DATA -> R.string.settings_group_data
    SettingsGroup.ABOUT -> R.string.settings_group_about
}

@Composable
private fun MenuSectionLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp),
    )
}

@Composable
private fun MenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    subtitleColor: Color? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = subtitleColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

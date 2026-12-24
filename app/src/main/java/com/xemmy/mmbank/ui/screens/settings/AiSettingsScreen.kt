package com.xemmy.mmbank.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import com.xemmy.mmbank.ui.designsystem.MMButtonRow
import com.xemmy.mmbank.ui.designsystem.LocalDemoMode
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.MMKeyboard
import com.xemmy.mmbank.ui.designsystem.MMTone
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.designsystem.last
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.Digits
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.data.ai.AiCallLogStore
import com.xemmy.mmbank.domain.ai.AiPrivacyStatus
import com.xemmy.mmbank.domain.ai.AiProviderMode
import com.xemmy.mmbank.domain.ai.LoopbackGuard
import com.xemmy.mmbank.ui.AppViewModelProvider

// ---------------------------------------------------------------------------
// Subpage: AI parsing (Gate 2 — local loopback-only server, or an online provider)
// ---------------------------------------------------------------------------

@Composable
fun AiSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    LifecycleResumeEffect(Unit) {
        viewModel.refreshAiState()
        onPauseOrDispose { }
    }
    val isLocal = viewModel.aiProviderMode == AiProviderMode.LOCAL
    val loopbackValid = LoopbackGuard.isLoopbackUrl(viewModel.aiEndpointUrl.trim())
    val endpointValid = if (isLocal) loopbackValid else viewModel.aiEndpointUrl.isNotBlank()

    val context = LocalContext.current
    var aiLogText by remember { mutableStateOf<String?>(null) }
    var aiLogCount by remember { mutableStateOf(0) }
    var aiLogRefreshKey by remember { mutableStateOf(0) }
    LifecycleResumeEffect(aiLogRefreshKey) {
        aiLogText = AiCallLogStore.readLog(context)
        aiLogCount = AiCallLogStore.callCount(context)
        onPauseOrDispose { }
    }
    // Every change to the test-message status (including the final result) means
    // a request just completed, so re-read the log to show the new entry
    // without waiting for the screen to pause/resume.
    LaunchedEffect(viewModel.aiTestMessageStatus) {
        if (viewModel.aiTestMessageStatus != null) {
            aiLogText = AiCallLogStore.readLog(context)
            aiLogCount = AiCallLogStore.callCount(context)
        }
    }

    SettingsSubpage(SettingsEntry.AI, onBack = onBack, message = viewModel.statusMessage, onMessageShown = viewModel::clearStatus) {
        if (AiPrivacyStatus.sendsTextOffDevice(viewModel.aiParsingEnabled, viewModel.aiProviderMode)) {
            MMCard(Modifier.fillMaxWidth(), tone = MMTone.DANGER) {
                Text(stringResource(R.string.ai_online_banner_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.ai_online_banner_body), style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(
            stringResource(R.string.ai_about),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
            SettingsSwitchRow(
                title = stringResource(R.string.ai_use_ai_parsing),
                description = stringResource(R.string.ai_use_about),
                checked = viewModel.aiParsingEnabled,
                onCheckedChange = viewModel::updateAiParsingEnabled,
            )
        }

        // Nothing below matters until it is on.
        if (viewModel.aiParsingEnabled) {
            AiProviderSettings(viewModel, isLocal, loopbackValid, endpointValid)
            AiTestAndLog(
                viewModel = viewModel,
                logText = aiLogText,
                logCount = aiLogCount,
                onClearLog = {
                    AiCallLogStore.clearLog(context)
                    aiLogRefreshKey++
                },
            )
        }
    }
}

/** Where messages are read: this phone or an online provider, and how to reach it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiProviderSettings(
    viewModel: SettingsViewModel,
    isLocal: Boolean,
    loopbackValid: Boolean,
    endpointValid: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        OutlinedTextField(
            value = viewModel.aiDailyRequestLimitInput,
            onValueChange = { viewModel.aiDailyRequestLimitInput = Digits.only(it).take(6) },
            label = { Text(stringResource(R.string.ai_daily_automatic_parsing_limit)) },
            supportingText = {
                Text(
                    stringResource(
                        R.string.ai_limit_about,
                        viewModel.aiRequestsUsedToday.toString(),
                        viewModel.aiDailyRequestLimit.toString(),
                    ),
                )
            },
            singleLine = true,
            keyboardOptions = MMKeyboard.Whole.last(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = viewModel::saveAiDailyRequestLimit) { Text(stringResource(R.string.ai_save_limit)) }
        }

        Text(stringResource(R.string.ai_provider), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MMFilterChip(
                label = stringResource(R.string.ai_on_device_local),
                selected = isLocal,
                onClick = { viewModel.updateAiProviderMode(AiProviderMode.LOCAL) },
            )
            MMFilterChip(
                label = stringResource(R.string.ai_online_cloud_api),
                selected = !isLocal,
                onClick = { viewModel.updateAiProviderMode(AiProviderMode.ONLINE) },
            )
        }

        if (isLocal) {
            Text(
                stringResource(R.string.ai_local_about),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                stringResource(R.string.ai_online_about),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        OutlinedTextField(
            value = viewModel.aiEndpointUrl,
            onValueChange = { viewModel.aiEndpointUrl = it },
            label = { Text(stringResource(R.string.ai_server_endpoint)) },
            supportingText = {
                Text(
                    stringResource(
                        when {
                            !isLocal -> R.string.ai_endpoint_online_hint
                            loopbackValid -> R.string.ai_endpoint_local_hint
                            else -> R.string.ai_endpoint_not_local
                        },
                    ),
                )
            },
            isError = !endpointValid,
            singleLine = true,
            keyboardOptions = MMKeyboard.Address,
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = viewModel.aiModelName,
            onValueChange = { viewModel.aiModelName = it },
            label = { Text(stringResource(if (isLocal) R.string.ai_model_optional else R.string.ai_model)) },
            supportingText = {
                Text(stringResource(if (isLocal) R.string.ai_model_local_hint else R.string.ai_model_online_hint))
            },
            singleLine = true,
            keyboardOptions = MMKeyboard.Exact.last(),
            modifier = Modifier.fillMaxWidth(),
        )

        if (!isLocal) {
            OutlinedTextField(
                value = viewModel.aiApiKeyInput,
                onValueChange = { viewModel.aiApiKeyInput = it },
                label = { Text(stringResource(R.string.ai_api_key)) },
                supportingText = { Text(stringResource(R.string.ai_stored_encrypted_on_this_device)) },
                singleLine = true,
                keyboardOptions = MMKeyboard.Secret.last(),
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            MMButtonRow {
                Button(onClick = viewModel::saveAiApiKey) { Text(stringResource(R.string.ai_save_key)) }
                TextButton(onClick = viewModel::clearAiApiKey) { Text(stringResource(R.string.backup_diagnostics_clear), color = MaterialTheme.colorScheme.error) }
            }
        }

        MMButtonRow {
            Button(onClick = viewModel::saveAiEndpoint) { Text(stringResource(R.string.preferences_save)) }
            MMOutlinedButton(onClick = viewModel::testAiConnection, enabled = !viewModel.aiTesting) {
                Text(stringResource(if (viewModel.aiTesting) R.string.vm_testing else R.string.ai_test_connection))
            }
        }

        viewModel.aiTestStatus?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }

    }
}

/** A made-up message to try it with, and what was asked so far. */
@Composable
private fun AiTestAndLog(viewModel: SettingsViewModel, logText: String?, logCount: Int, onClearLog: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Text(stringResource(R.string.ai_request_log), style = MaterialTheme.typography.labelLarge)
        Text(
            pluralStringResource(R.plurals.ai_requests_made, logCount, logCount),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            MMOutlinedButton(
                onClick = viewModel::sendTestAiMessage,
                enabled = !viewModel.sendingTestAiMessage,
            ) {
                Text(stringResource(if (viewModel.sendingTestAiMessage) R.string.vm_sending else R.string.ai_send_test))
            }
        }
        Text(
            stringResource(R.string.ai_send_test_about),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        viewModel.aiTestMessageStatus?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        if (LocalDemoMode.current) {
            // The log holds the user's real messages.
            Text(
                stringResource(R.string.demo_hidden_title),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (logText.isNullOrBlank()) {
            Text(
                stringResource(R.string.ai_no_requests),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            DiagnosticsLogCard(
                title = stringResource(R.string.ai_recent_requests),
                text = logText,
                onClear = onClearLog,
            )
        }
    }
}

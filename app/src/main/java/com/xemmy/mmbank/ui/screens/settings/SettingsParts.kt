package com.xemmy.mmbank.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.R
import com.xemmy.mmbank.ui.designsystem.EmptyState
import com.xemmy.mmbank.ui.designsystem.LocalDemoMode
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.designsystem.MMSwitchRow
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource

/**
 * Shared subpage chrome: the app's top bar with [entry]'s name (it stays put while the page
 * scrolls), then the content. A [message] ("Saved", "Restoring…") shows at the bottom of the
 * screen wherever the page is scrolled to; [onMessageShown] clears it, so the same message can
 * come up again.
 */
@Composable
internal fun SettingsSubpage(
    entry: SettingsEntry,
    onBack: () -> Unit,
    message: String? = null,
    onMessageShown: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val snackbar = rememberMessageSnackbar(message, onMessageShown)
    MMScaffold(
        title = entry.title(rememberSay()),
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            content()
        }
    }
}

/**
 * [content] works with the user's own messages, names or backups, which Demo mode can't
 * replace with made-up ones: while it is on, the page says so instead of showing them.
 */
@Composable
internal fun HiddenInDemo(content: @Composable () -> Unit) {
    if (LocalDemoMode.current) {
        EmptyState(
            title = stringResource(R.string.demo_hidden_title),
            body = stringResource(R.string.demo_hidden_body),
            icon = Icons.Filled.VisibilityOff,
        )
    } else {
        content()
    }
}

/** Shows [message] in a snackbar as soon as it is set, then calls [onShown] so it can be cleared. */
@Composable
internal fun rememberMessageSnackbar(message: String?, onShown: () -> Unit): SnackbarHostState {
    val host = remember { SnackbarHostState() }
    val shown by rememberUpdatedState(onShown)
    LaunchedEffect(message) {
        if (message != null) {
            host.showSnackbar(message, withDismissAction = true, duration = SnackbarDuration.Long)
            shown()
        }
    }
    return host
}

/** A heading and one card with everything that belongs under it. */
@Composable
internal fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp).semantics { heading() },
        )
        MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp), content = content)
    }
}

/** A setting that is on or off: the whole row is the switch, and is read out as one. */
@Composable
internal fun SettingsSwitchRow(
    title: String,
    description: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    MMSwitchRow(
        label = title,
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        supporting = description,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    )
}

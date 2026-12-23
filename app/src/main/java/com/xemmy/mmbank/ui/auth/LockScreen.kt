package com.xemmy.mmbank.ui.auth

import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.xemmy.mmbank.R
import com.xemmy.mmbank.domain.auth.AppPinGate
import com.xemmy.mmbank.domain.auth.PinCheck
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource
import kotlinx.coroutines.launch

/**
 * Hosts the lock in a window of its own. Dialogs and bottom sheets live in
 * windows above the activity's, so a gate drawn inside the activity never
 * covers one left open; this window is added when the lock engages, after (and
 * so above) all of them. The box underneath covers the app until it is shown.
 */
@Composable
fun LockWindow(
    darkTheme: Boolean,
    /** Back while locked: leave the app, never the lock. */
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(MMTheme.colors.canvas).pointerInput(Unit) {})
    Dialog(
        // Only Back gets here; nothing closes this window but unlocking.
        onDismissRequest = onBack,
        properties = DialogProperties(
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val view = LocalView.current
        SideEffect {
            val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
            // Full height too, whatever this Android version measures the content to.
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            // No fade-in: it would show the dialog underneath for a moment.
            window.setWindowAnimations(0)
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
        content()
    }
}

/**
 * Full-screen opaque gate drawn OVER the app content while the app lock is
 * engaged, so the underlying navigation/composition state survives a
 * background->unlock round-trip. All pointer input is consumed here — nothing
 * reaches the ledger underneath.
 *
 * The biometric prompt fires automatically the moment the gate appears; the
 * button re-triggers it after a cancel/lockout.
 */
@Composable
fun LockScreen(
    /** Shows the biometric/device-credential prompt; true = authenticated. */
    authenticate: suspend () -> Boolean,
    onUnlocked: () -> Unit,
    /** The device can show a biometric/screen-lock prompt at all. */
    biometricAvailable: Boolean = true,
    /** An app PIN is set (see [com.xemmy.mmbank.domain.auth.PinHasher]). */
    pinAvailable: Boolean = false,
    /** Checks an app PIN, applying the attempt limiter. */
    checkPin: suspend (String) -> PinCheck = { PinCheck.Wrong(0L) },
) {
    val say = rememberSay()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var prompting by remember { mutableStateOf(false) }
    // Straight to the PIN pad when there's no system prompt to show.
    var usePin by remember { mutableStateOf(pinAvailable && !biometricAvailable) }
    var pinMessage by remember { mutableStateOf<String?>(null) }
    var pinBusy by remember { mutableStateOf(false) }

    fun submitPin(pin: String) {
        if (pinBusy) return
        pinBusy = true
        scope.launch {
            try {
                when (val result = checkPin(pin)) {
                    PinCheck.Ok -> {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onUnlocked()
                    }
                    is PinCheck.Wrong -> pinMessage = if (result.lockedForMillis > 0L) {
                        say("lock_wrong_pin_wait", "Wrong PIN. %1\$s.", waitText(result.lockedForMillis, say))
                    } else {
                        say("lock_wrong_pin", "Wrong PIN")
                    }
                    is PinCheck.LockedOut -> pinMessage = waitText(result.remainingMillis, say)
                }
            } finally {
                pinBusy = false
            }
        }
    }

    fun tryUnlock() {
        if (prompting) return
        prompting = true
        scope.launch {
            try {
                if (authenticate()) onUnlocked()
            } finally {
                prompting = false
            }
        }
    }

    LaunchedEffect(Unit) { if (!usePin && biometricAvailable) tryUnlock() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MMTheme.colors.canvas)
            // Swallow every touch so the (state-preserved) app underneath is
            // unreachable while locked.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            }
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Filled.Lock,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MMTheme.colors.textTertiary,
        )
        Text(
            stringResource(R.string.lock_title),
            style = MaterialTheme.typography.titleLarge,
            color = MMTheme.colors.textPrimary,
            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
        )
        if (usePin) {
            PinPad(
                title = stringResource(R.string.lock_enter_pin),
                message = pinMessage,
                messageIsError = pinMessage != null,
                enabled = !pinBusy,
                onSubmit = ::submitPin,
                modifier = Modifier.padding(top = 12.dp),
            )
            if (biometricAvailable) {
                TextButton(onClick = { usePin = false; tryUnlock() }) {
                    Text(stringResource(R.string.lock_use_device))
                }
            }
        } else {
            Text(
                stringResource(R.string.lock_unlock_with),
                style = MaterialTheme.typography.bodyMedium,
                color = MMTheme.colors.textTertiary,
                modifier = Modifier.padding(bottom = 24.dp),
            )
            Button(
                onClick = { tryUnlock() },
                enabled = !prompting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MMTheme.colors.textPrimary,
                    contentColor = MMTheme.colors.canvas,
                ),
            ) {
                Text(stringResource(R.string.lock_unlock))
            }
            if (pinAvailable) {
                TextButton(onClick = { usePin = true }) { Text(stringResource(R.string.lock_use_app_pin)) }
            }
        }
    }
}

/** How long until another PIN can be tried: "Try again in 30 s". */
internal fun waitText(millis: Long, say: Say = Say.English): String {
    val seconds = AppPinGate.secondsLeft(millis)
    return if (seconds >= SECONDS_IN_MINUTE) {
        say("lock_wait_minutes", "Try again in %1\$s min", ((seconds + SECONDS_IN_MINUTE - 1) / SECONDS_IN_MINUTE).toString())
    } else {
        say("lock_wait_seconds", "Try again in %1\$s s", seconds.toString())
    }
}

private const val SECONDS_IN_MINUTE = 60L

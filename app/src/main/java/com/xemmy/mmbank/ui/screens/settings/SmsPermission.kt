package com.xemmy.mmbank.ui.screens.settings

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.xemmy.mmbank.R
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.designsystem.MMTone
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.PhoneSettings

/**
 * Asking for the phone's text messages. Android shows its question twice at most; after that (or
 * when it blocks SMS for an app installed outside the Play Store) every request is refused at once
 * without anything on screen. From then on [SmsRefusedCard] takes the place of the button that
 * asks: its way through the phone's settings always works.
 */
internal class SmsPermission(
    /** Refused, and Android won't ask again: a button that asks would do nothing. */
    val refused: Boolean,
    /** Goes ahead if SMS is allowed, else asks. */
    val ask: () -> Unit,
)

/** Reading the inbox and hearing about new messages are two permissions behind one question. */
private val SMS_PERMISSIONS = arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)

private fun allowed(context: Context): Boolean = SMS_PERMISSIONS.all {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
}

/** Whether Android would show its question once more. It says so after the first "Don't allow" only. */
private fun wouldAskAgain(context: Context): Boolean {
    val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }.firstNotNullOfOrNull { it as? Activity }
        ?: return false
    return SMS_PERMISSIONS.any { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }
}

@Composable
internal fun rememberSmsPermission(onAllowed: () -> Unit): SmsPermission {
    val context = LocalContext.current
    val whenAllowed by rememberUpdatedState(onAllowed)
    var refused by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val yes = allowed(context)
        refused = !yes && !wouldAskAgain(context)
        if (yes) whenAllowed()
    }
    // Allowed in the phone's settings meanwhile: the notice goes.
    LifecycleResumeEffect(Unit) {
        if (allowed(context)) refused = false
        onPauseOrDispose { }
    }
    return SmsPermission(refused) { if (allowed(context)) whenAllowed() else launcher.launch(SMS_PERMISSIONS) }
}

/** What to do when Android won't ask about SMS any more. Shown where the button was, and scrolled into view. */
@Composable
internal fun SmsRefusedCard() {
    val context = LocalContext.current
    val intoView = remember { BringIntoViewRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        intoView.bringIntoView()
    }
    MMCard(Modifier.bringIntoViewRequester(intoView), tone = MMTone.DANGER) {
        Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
            Column(
                Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(MMSpacing.xs),
            ) {
                Text(stringResource(R.string.sms_refused_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.sms_refused_about),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            MMOutlinedButton(onClick = { PhoneSettings.open(context, PhoneSettings.Goal.THIS_APP) }) {
                Text(stringResource(R.string.capture_open_this_app_s_settings))
            }
        }
    }
}

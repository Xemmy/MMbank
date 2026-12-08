package com.xemmy.mmbank.ui.util

import android.content.ContentResolver
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

/** Pure rule: the system "remove animations" setting reports an animator duration scale of 0. */
fun isReduceMotion(animatorDurationScale: Float): Boolean = animatorDurationScale == 0f

private fun readReduceMotion(resolver: ContentResolver): Boolean =
    isReduceMotion(Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f))

/**
 * True while the phone's "Remove animations" is on. Re-read every time the app
 * resumes, so switching it in system settings takes effect without a restart.
 * Only the theme reads this; everything else uses `LocalMotion` (MotionSpec),
 * which this forces Off.
 */
@Composable
fun rememberSystemReduceMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    var reduce by remember(resolver) { mutableStateOf(readReduceMotion(resolver)) }
    LifecycleResumeEffect(resolver) {
        reduce = readReduceMotion(resolver)
        onPauseOrDispose { }
    }
    return reduce
}

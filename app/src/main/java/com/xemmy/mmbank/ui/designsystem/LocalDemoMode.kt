package com.xemmy.mmbank.ui.designsystem

import androidx.compose.runtime.compositionLocalOf

/**
 * True while Demo mode shows made-up data. Provided once at the app root (from
 * `container.demoModeEnabled`), for the few places that can only show the user's
 * real things (captured messages, backups) and so have to be left out.
 */
val LocalDemoMode = compositionLocalOf { false }

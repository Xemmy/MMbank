package com.xemmy.mmbank.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.xemmy.mmbank.ui.theme.MMTheme

/** Scale an icon snaps down to before springing back when its tab is chosen. */
private const val POP_FROM = 0.82f

/**
 * Icon scale for a bottom-bar / rail item: when [selected] turns on (Motion
 * Full) the icon dips to 82% and springs back past 100% to rest. Read `.value`
 * in a graphicsLayer.
 */
@Composable
fun rememberSelectionPop(selected: Boolean): State<Float> {
    val tabPop = MMTheme.motion.tabPop
    val scale = remember { Animatable(1f) }
    var wasSelected by remember { mutableStateOf(selected) }
    LaunchedEffect(selected, tabPop) {
        if (tabPop && shouldPop(wasSelected, selected)) {
            scale.snapTo(POP_FROM)
            scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        } else {
            scale.snapTo(1f)
        }
        wasSelected = selected
    }
    return scale.asState()
}

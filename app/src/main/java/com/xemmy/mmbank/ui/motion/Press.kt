package com.xemmy.mmbank.ui.motion

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.xemmy.mmbank.ui.theme.MMTheme

/**
 * Squishes the element a little while it is pressed (Motion Full) and springs
 * back on release. Pass the same [interactionSource] as the clickable.
 */
@Composable
fun Modifier.pressSquish(interactionSource: InteractionSource): Modifier {
    val pressScale = MMTheme.motion.pressScale
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = pressScaleTarget(pressed, pressScale),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "pressSquish",
    )
    return if (pressScale >= 1f) this else this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

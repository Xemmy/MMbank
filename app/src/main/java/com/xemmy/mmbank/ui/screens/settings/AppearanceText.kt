package com.xemmy.mmbank.ui.screens.settings

import com.xemmy.mmbank.domain.model.ColorPalette
import com.xemmy.mmbank.domain.model.MotionLevel
import com.xemmy.mmbank.domain.model.BackgroundStyle
import com.xemmy.mmbank.ui.theme.description
import com.xemmy.mmbank.ui.theme.displayName
import com.xemmy.mmbank.ui.util.Say

/*
 * Names and one-line descriptions of the Appearance choices, in the app language. The keys are
 * built from the enum names; AppearanceTextTest checks each one exists in both languages.
 */

internal fun ColorPalette.label(say: Say = Say.English): String = say("palette_" + name.lowercase(), displayName)
internal fun ColorPalette.about(say: Say = Say.English): String = say("palette_" + name.lowercase() + "_about", description)

internal fun MotionLevel.label(say: Say = Say.English): String = say("motion_" + name.lowercase(), displayName)
internal fun MotionLevel.about(say: Say = Say.English): String = say("motion_" + name.lowercase() + "_about", description)

internal fun BackgroundStyle.label(say: Say = Say.English): String = say("background_" + name.lowercase(), displayName)
internal fun BackgroundStyle.about(say: Say = Say.English): String = say("background_" + name.lowercase() + "_about", description)

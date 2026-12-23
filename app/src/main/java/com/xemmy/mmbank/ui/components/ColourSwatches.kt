package com.xemmy.mmbank.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.rememberSay

/**
 * [PRESET_COLORS] to pick one from. A swatch has nothing but its colour, so each one carries its
 * name for TalkBack, and says whether it is the one picked.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColourSwatches(
    isSelected: (hex: String) -> Boolean,
    onSelect: (hex: String) -> Unit,
    modifier: Modifier = Modifier,
    /** Shown before the swatches, e.g. a "None" chip. */
    leading: (@Composable () -> Unit)? = null,
) {
    val say = rememberSay()
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        leading?.invoke()
        PRESET_COLORS.forEach { hex ->
            val selected = isSelected(hex)
            val name = colourName(hex, say)
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(categoryColor(hex))
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onSelect(hex) })
                    .semantics { contentDescription = name },
                contentAlignment = Alignment.Center,
            ) {
                // "Selected" is said by the swatch itself.
                if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** The name of a preset colour; a colour from elsewhere is just "Colour". */
internal fun colourName(hex: String, say: Say = Say.English): String = when (hex.uppercase()) {
    "#4CAF50" -> say("colour_green", "Green")
    "#FF7043" -> say("colour_orange_red", "Orange red")
    "#29B6F6" -> say("colour_sky_blue", "Sky blue")
    "#FFCA28" -> say("colour_yellow", "Yellow")
    "#AB47BC" -> say("colour_purple", "Purple")
    "#EC407A" -> say("colour_pink", "Pink")
    "#26A69A" -> say("colour_teal", "Teal")
    "#66BB6A" -> say("colour_light_green", "Light green")
    "#8D6E63" -> say("colour_brown", "Brown")
    "#78909C" -> say("colour_blue_grey", "Blue grey")
    "#EF5350" -> say("colour_red", "Red")
    "#7E57C2" -> say("colour_violet", "Violet")
    "#5C6BC0" -> say("colour_indigo", "Indigo")
    "#26C6DA" -> say("colour_turquoise", "Turquoise")
    "#9CCC65" -> say("colour_apple_green", "Apple green")
    "#D4E157" -> say("colour_lime", "Lime")
    "#FFA726" -> say("colour_orange", "Orange")
    "#FF8A65" -> say("colour_coral", "Coral")
    "#A1887F" -> say("colour_light_brown", "Light brown")
    "#BDBDBD" -> say("colour_grey", "Grey")
    else -> say("colour_other", "Colour")
}

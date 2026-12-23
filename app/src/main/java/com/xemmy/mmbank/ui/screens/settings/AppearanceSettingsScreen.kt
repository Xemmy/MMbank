package com.xemmy.mmbank.ui.screens.settings

import com.xemmy.mmbank.R
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import com.xemmy.mmbank.domain.model.ColorPalette
import com.xemmy.mmbank.domain.model.MotionLevel
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.rememberSystemReduceMotion
import com.xemmy.mmbank.ui.theme.mmColors
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.ui.semantics.Role
import com.xemmy.mmbank.domain.model.ThemeMode
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.domain.model.BackgroundStyle
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.theme.MMShapes
import com.xemmy.mmbank.ui.theme.ambientBackground
import com.xemmy.mmbank.ui.util.stringResource

/**
 * Appearance settings: pick the ambient background style drawn behind the
 * whole app. Each card's mini preview is drawn with the same
 * [ambientBackground] modifier the app itself uses, so it's a true preview,
 * and selecting a card applies it live everywhere immediately.
 */
@Composable
fun AppearanceSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val current by viewModel.backgroundStyle.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val palette by viewModel.colorPalette.collectAsStateWithLifecycle()
    val motionLevel by viewModel.motionLevel.collectAsStateWithLifecycle()
    val say = rememberSay()
    SettingsSubpage(SettingsEntry.APPEARANCE, onBack = onBack) {
        Text(stringResource(R.string.appearance_theme), style = MaterialTheme.typography.titleSmall)
        Column(Modifier.selectableGroup()) {
            ThemeMode.entries.forEach { mode ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .selectable(selected = mode == themeMode, role = Role.RadioButton, onClick = { viewModel.setThemeMode(mode) })
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RadioButton(selected = mode == themeMode, onClick = null)
                    Text(
                        when (mode) {
                            ThemeMode.DARK -> stringResource(R.string.appearance_dark)
                            ThemeMode.LIGHT -> stringResource(R.string.appearance_light)
                            ThemeMode.SYSTEM -> stringResource(R.string.appearance_follow_phone)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
        Text(stringResource(R.string.appearance_colours), style = MaterialTheme.typography.titleSmall)
        Column(Modifier.selectableGroup()) {
            ColorPalette.entries.forEach { option ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .selectable(selected = option == palette, role = Role.RadioButton, onClick = { viewModel.setColorPalette(option) })
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RadioButton(selected = option == palette, onClick = null)
                    Column(Modifier.weight(1f)) {
                        Text(option.label(say), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            option.about(say),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val swatch = mmColors(option, themeMode.resolve(isSystemInDarkTheme()))
                    Box(
                        Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(swatch.canvas)
                            .border(1.dp, swatch.borderStrong, CircleShape)
                            .padding(7.dp)
                            .clip(CircleShape)
                            .background(swatch.accent),
                    )
                }
            }
        }
        Text(stringResource(R.string.appearance_motion), style = MaterialTheme.typography.titleSmall)
        Column(Modifier.selectableGroup()) {
            MotionLevel.entries.forEach { option ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .selectable(selected = option == motionLevel, role = Role.RadioButton, onClick = { viewModel.setMotionLevel(option) })
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RadioButton(selected = option == motionLevel, onClick = null)
                    Column(Modifier.weight(1f)) {
                        Text(option.label(say), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            option.about(say),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (rememberSystemReduceMotion()) {
            Text(
                stringResource(R.string.appearance_motion_system_off),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            stringResource(R.string.appearance_vibration),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(stringResource(R.string.appearance_widgets), style = MaterialTheme.typography.titleSmall)
        val context = androidx.compose.ui.platform.LocalContext.current
        var widgetNote by remember { mutableStateOf<String?>(null) }
        com.xemmy.mmbank.ui.widgets.WidgetRefresher.Pinnable.entries.forEach { widget ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(widget.titleRes), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    widgetNote = if (com.xemmy.mmbank.ui.widgets.WidgetRefresher.requestPin(context, widget)) null
                    else say("appearance_widget_by_hand", "Your home screen can't add it from here. Long-press the home screen, choose Widgets and look for MMbank.")
                }) { Text(stringResource(R.string.categories_and_people_add)) }
            }
        }
        widgetNote?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            stringResource(R.string.appearance_widgets_hidden),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(stringResource(R.string.appearance_background), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(R.string.appearance_background_about),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BackgroundStyle.entries.forEach { style ->
                BackgroundStyleCard(
                    style = style,
                    selected = style == current,
                    onSelect = { viewModel.setBackgroundStyle(style) },
                )
            }
        }
    }
}

@Composable
private fun BackgroundStyleCard(
    style: BackgroundStyle,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val say = rememberSay()
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onSelect),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        border = if (selected) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(MMShapes.extraSmall)
                    .ambientBackground(style, useCanvas = false),
            )
            Column(Modifier.weight(1f)) {
                Text(style.label(say), style = MaterialTheme.typography.titleSmall)
                Text(
                    style.about(say),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (selected) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = stringResource(R.string.cd_selected),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

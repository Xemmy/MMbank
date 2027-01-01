package com.xemmy.mmbank.ui.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import com.xemmy.mmbank.R
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.stringResource

/**
 * Asks for one line of text: a name, a label. The field has the cursor when the pop-up opens, an old
 * name is selected so typing replaces it, and the keyboard's Done key saves.
 */
@Composable
fun MMTextDialog(
    title: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    initial: String = "",
    label: String = stringResource(R.string.categories_and_people_name),
    body: String? = null,
    supporting: String? = null,
    isValid: (String) -> Boolean = { true },
    keyboard: KeyboardOptions = MMKeyboard.Name,
    dismissLabel: String = stringResource(R.string.backup_diagnostics_cancel),
    /** What the left-hand button does, when it isn't "close and change nothing". */
    onSecondary: () -> Unit = onDismiss,
    /** Anything else the pop-up asks, under the field. */
    extra: (@Composable () -> Unit)? = null,
) {
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length)))
    }
    val text = field.text.trim()
    val valid = text.isNotEmpty() && isValid(text)
    val focus = remember { FocusRequester() }

    MMAlertDialog(
        onDismissRequest = onDismiss,
        form = true,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.md)) {
                if (body != null) Text(body, style = MaterialTheme.typography.bodyMedium, color = MMTheme.colors.textSecondary)
                OutlinedTextField(
                    value = field,
                    onValueChange = { field = it },
                    label = { Text(label) },
                    supportingText = supporting?.let { { Text(it) } },
                    singleLine = true,
                    keyboardOptions = keyboard.copy(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (valid) onConfirm(text) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                extra?.invoke()
                // In here, not above: the field exists only once the pop-up's own window is composed.
                LaunchedEffect(Unit) { focus.requestFocus() }
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onConfirm(text) }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onSecondary) { Text(dismissLabel) } },
    )
}

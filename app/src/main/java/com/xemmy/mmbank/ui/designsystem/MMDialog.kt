package com.xemmy.mmbank.ui.designsystem

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.xemmy.mmbank.R
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.theme.MMbankTheme
import com.xemmy.mmbank.ui.util.stringResource

/**
 * Asks before something happens: a title, one paragraph and two buttons. A [DialogKind.DESTRUCTIVE]
 * one (delete, remove, discard) paints its confirm button in the danger colour, everywhere the same.
 */
@Composable
fun MMDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    kind: DialogKind = DialogKind.CONFIRM,
    dismissLabel: String = stringResource(R.string.backup_diagnostics_cancel),
) {
    val colors = MMTheme.colors
    val confirmColor = when (kind.confirmRole()) {
        ConfirmButtonRole.PRIMARY -> colors.accent
        ConfirmButtonRole.DANGER -> colors.danger
    }
    MMAlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = confirmColor),
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(dismissLabel) }
        },
    )
}

@MMPreviews
@Composable
private fun MMDialogPreview() {
    MMbankTheme {
        MMDialog(
            title = "Delete account?",
            text = "Its transactions will be kept but unlinked.",
            confirmLabel = "Delete",
            onConfirm = {},
            onDismiss = {},
            kind = DialogKind.DESTRUCTIVE,
        )
    }
}

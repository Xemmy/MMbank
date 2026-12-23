package com.xemmy.mmbank.ui.screens.subscriptions

import com.xemmy.mmbank.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.xemmy.mmbank.ui.designsystem.MMCheckRow
import com.xemmy.mmbank.ui.designsystem.MMTextDialog
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.stringResource

/**
 * "Rename all [count] transactions named [from] to [ new name ]" with an
 * "Also rename future messages" checkbox. [onConfirm] gets the trimmed new name
 * and the checkbox; the caller runs MerchantAliasRepository.renameMerchant.
 */
@Composable
fun RenameMerchantDialog(
    from: String,
    count: Int,
    initialTo: String = "",
    onDismiss: () -> Unit,
    onConfirm: (to: String, alsoFuture: Boolean) -> Unit,
) {
    var alsoFuture by rememberSaveable { mutableStateOf(true) }
    MMTextDialog(
        title = stringResource(R.string.rename_merchant_dialog_rename_merchant),
        initial = initialTo,
        label = stringResource(R.string.rename_merchant_dialog_new_name),
        body = pluralStringResource(R.plurals.rename_all_named, count, count.toString(), from),
        isValid = { it != from.trim() },
        confirmLabel = stringResource(R.string.categories_and_people_rename),
        onConfirm = { onConfirm(it, alsoFuture) },
        onDismiss = onDismiss,
        extra = {
            MMCheckRow(
                stringResource(R.string.rename_merchant_dialog_also_rename_future_messages),
                checked = alsoFuture,
                onCheckedChange = { alsoFuture = it },
            )
        },
    )
}

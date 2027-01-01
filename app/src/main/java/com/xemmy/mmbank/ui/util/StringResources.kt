package com.xemmy.mmbank.ui.util

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import com.xemmy.mmbank.util.BidiText
import androidx.compose.ui.res.pluralStringResource as composePluralStringResource
import androidx.compose.ui.res.stringResource as composeStringResource

/**
 * The app's `stringResource`: Compose's own, except that names, amounts and dates put into an
 * Arabic sentence keep their order (see [BidiText]). Screens import these, never Compose's
 * (StringResourcesTest.everyScreenPutsValuesIntoSentencesSafely).
 */
@Composable
@ReadOnlyComposable
fun stringResource(@StringRes id: Int): String = composeStringResource(id)

@Composable
@ReadOnlyComposable
fun stringResource(@StringRes id: Int, vararg formatArgs: Any): String =
    BidiText.sentence(composeStringResource(id), formatArgs, screenReadsRightToLeft())

@Composable
@ReadOnlyComposable
fun pluralStringResource(@PluralsRes id: Int, count: Int): String = composePluralStringResource(id, count)

@Composable
@ReadOnlyComposable
fun pluralStringResource(@PluralsRes id: Int, count: Int, vararg formatArgs: Any): String =
    BidiText.sentence(composePluralStringResource(id, count), formatArgs, screenReadsRightToLeft())

/**
 * Several facts in one line: "Carrefour · 23 Dec". Use it wherever a part can be a name, so an
 * Arabic shop can't swallow the date beside it. Plain helpers use [Say.join].
 */
@Composable
@ReadOnlyComposable
fun joinText(parts: List<String>, separator: String = " · "): String = BidiText.join(parts, screenReadsRightToLeft(), separator)

/**
 * The end of the row a value sits in. `TextAlign.End` is the end of the *words*, so an English
 * value in an Arabic row ended up beside its label instead of at the row's edge.
 */
@Composable
@ReadOnlyComposable
fun rowEndAlign(): TextAlign = if (screenReadsRightToLeft()) TextAlign.Left else TextAlign.Right

@Composable
@ReadOnlyComposable
private fun screenReadsRightToLeft(): Boolean = LocalLayoutDirection.current == LayoutDirection.Rtl

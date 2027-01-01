package com.xemmy.mmbank.util

import android.content.Context
import android.content.res.Resources
import android.view.View
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/**
 * A string resource with values in it, for text outside the screens (alerts, widgets, view models).
 * Use it instead of `getString(id, value)`, which leaves an English shop or an amount scrambled in
 * an Arabic sentence (see [BidiText]). Screens use `stringResource` from `ui/util`.
 */
fun Resources.sentence(@StringRes id: Int, vararg args: Any?): String =
    BidiText.sentence(getString(id), args, readsRightToLeft)

/** A counted string resource with values in it; see [sentence]. */
fun Resources.countedSentence(@PluralsRes id: Int, count: Int, vararg args: Any?): String =
    BidiText.sentence(getQuantityString(id, count), args, readsRightToLeft)

/** See [Resources.sentence]. */
fun Context.sentence(@StringRes id: Int, vararg args: Any?): String = resources.sentence(id, *args)

/** Whether the app language reads right to left. */
val Resources.readsRightToLeft: Boolean get() = configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL

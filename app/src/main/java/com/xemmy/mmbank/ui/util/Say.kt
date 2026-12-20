package com.xemmy.mmbank.ui.util

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

/**
 * Words one sentence for a plain (non-composable) helper: the string resource named [key] in the
 * app language, else the [english] template. Helpers take one with [Say.English] as the default,
 * so unit tests keep reading English while the screen passes [rememberSay].
 *
 * Every `say("key", …)` in `ui/screens` must have an English and an Arabic string
 * (StringResourcesTest.everyScreenSaySentenceHasAStringResource).
 */
interface Say {
    operator fun invoke(key: String, english: String, vararg args: Any?): String

    companion object {
        /** The English template, formatted like Android formats a string resource. */
        val English: Say = object : Say {
            override fun invoke(key: String, english: String, vararg args: Any?): String =
                String.format(java.util.Locale.US, english, *args)
        }

        /** Reads string resources from [context], falling back to the English template. */
        fun of(context: Context): Say = object : Say {
            override fun invoke(key: String, english: String, vararg args: Any?): String {
                val res = context.resources
                val id = res.getIdentifier(key, "string", context.packageName)
                return if (id == 0) String.format(java.util.Locale.US, english, *args) else res.getString(id, *args)
            }
        }
    }
}

/** A [Say] for the current composition, refreshed when the configuration (language) changes. */
@Composable
fun rememberSay(): Say {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) { Say.of(context) }
}

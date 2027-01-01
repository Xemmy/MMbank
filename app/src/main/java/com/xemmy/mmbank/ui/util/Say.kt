package com.xemmy.mmbank.ui.util

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.xemmy.mmbank.util.BidiText
import com.xemmy.mmbank.util.countedSentence
import com.xemmy.mmbank.util.readsRightToLeft
import com.xemmy.mmbank.util.sentence
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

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

    /**
     * A sentence whose words change with [count]: the plural resource named [key] in the app
     * language, else [one] or [other]. It takes [args], or the count itself when none are given.
     * Every `say.counted("key", …)` needs its plural in both languages (StringResourcesTest).
     */
    fun counted(key: String, count: Int, one: String, other: String, vararg args: Any?): String =
        String.format(Locale.US, if (count == 1) one else other, *(if (args.isEmpty()) arrayOf<Any?>(count) else args))

    /** Whether the app language reads right to left. */
    val rightToLeft: Boolean get() = false

    companion object {
        /** The English template, formatted like Android formats a string resource. */
        val English: Say = object : Say {
            override fun invoke(key: String, english: String, vararg args: Any?): String =
                String.format(Locale.US, english, *args)
        }

        /** Finding a string by its name is slow, and its id stays the same while the app runs. */
        private val ids = ConcurrentHashMap<String, Int>()
        private val pluralIds = ConcurrentHashMap<String, Int>()

        /** Reads string resources from [context], falling back to the English template. */
        fun of(context: Context): Say = object : Say {
            override fun invoke(key: String, english: String, vararg args: Any?): String {
                val res = context.resources
                val id = ids.getOrPut(key) { res.getIdentifier(key, "string", context.packageName) }
                return if (id == 0) String.format(Locale.US, english, *args) else res.sentence(id, *args)
            }

            override fun counted(key: String, count: Int, one: String, other: String, vararg args: Any?): String {
                val res = context.resources
                val id = pluralIds.getOrPut(key) { res.getIdentifier(key, "plurals", context.packageName) }
                if (id == 0) return super.counted(key, count, one, other, *args)
                return if (args.isEmpty()) res.countedSentence(id, count, count) else res.countedSentence(id, count, *args)
            }

            override val rightToLeft: Boolean get() = context.resources.readsRightToLeft
        }
    }
}

/** [joinText] for a plain helper: several facts in one line, each keeping its own order. */
fun Say.join(parts: List<String>, separator: String = " · "): String = BidiText.join(parts, rightToLeft, separator)

/** A [Say] for the current composition, refreshed when the configuration (language) changes. */
@Composable
fun rememberSay(): Say {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) { Say.of(context) }
}

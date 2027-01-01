package com.xemmy.mmbank.ui.util

import android.os.Bundle
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.SavedStateHandle
import com.xemmy.mmbank.domain.filter.PeriodWindow
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.ObjectStreamClass
import java.io.Serializable
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

// Android closes an app in the background when it needs the memory and opens it again on the same
// page. A ViewModel starts afresh then: the filters, the chosen month, the typed text it held were
// gone (0.201.1). What a person chose or typed is held with one of these instead; what is read from
// the ledger isn't. Never a PIN, a password or an API key.

/** A flow for something chosen or typed on the page: it is there again when Android closed the app meanwhile. */
internal fun <T> SavedStateHandle.kept(key: String, initial: T): MutableStateFlow<T> =
    MutableStateFlow(restored(key, initial)).also { flow -> keep(key) { flow.value } }

/** [kept] for a value read in composition: `var text by handle.keptState("text", "")`. */
internal fun <T> SavedStateHandle.keptState(key: String, initial: T): MutableState<T> =
    mutableStateOf(restored(key, initial)).also { state -> keep(key) { state.value } }

/**
 * [kept] for the period a page shows. It is kept with the day it was on screen, so "this month" is
 * the new month when the page comes back in another one ([PeriodWindow.movedOn]).
 */
internal fun SavedStateHandle.keptPeriod(key: String, initial: PeriodWindow, today: StateFlow<LocalDate>): MutableStateFlow<PeriodWindow> {
    val before = restored<ShownPeriod?>(key, null)
    val flow = MutableStateFlow(before?.on(today.value) ?: initial)
    keep(key) { ShownPeriod(flow.value, today.value) }
    return flow
}

/**
 * The page's state once it is [ready], for work asked for just as the page came back. Null when it
 * isn't within a few seconds: the page may be gone, and then it never will be.
 */
internal suspend fun <T> StateFlow<T>.awaitReady(waitMillis: Long = 15_000, ready: (T) -> Boolean): T? =
    withTimeoutOrNull(waitMillis) { first(ready) }

/** A period and the day it was on screen. */
internal data class ShownPeriod(val window: PeriodWindow, val shownOn: LocalDate) : Serializable {
    fun on(day: LocalDate): PeriodWindow = window.movedOn(shownOn, day)
}

@Suppress("UNCHECKED_CAST") // Written by the same page under the same key.
private fun <T> SavedStateHandle.restored(key: String, initial: T): T {
    val kept = get<Bundle>(PREFIX + key)?.getByteArray(VALUE)?.let(KeptValue::read) ?: return initial
    return kept.value as T
}

private fun SavedStateHandle.keep(key: String, value: () -> Any?) = setSavedStateProvider(PREFIX + key) {
    Bundle().apply { KeptValue.write(value())?.let { putByteArray(VALUE, it) } }
}

private const val PREFIX = "kept_"
private const val VALUE = "value"

/** How a kept value is written down. Whatever can't be is left out: the page then opens as new, it never fails. */
internal object KeptValue {
    /** Android hands over at most about 1 MB for the whole app; a pasted year of statements isn't worth a crash. */
    const val MAX_BYTES = 150_000

    /** A value that was read back; [value] itself can be null ("no month picked"). */
    class Read(val value: Any?)

    fun write(value: Any?): ByteArray? = runCatching {
        ByteArrayOutputStream().also { out -> ObjectOutputStream(out).use { it.writeObject(value) } }.toByteArray()
    }.getOrNull()?.takeIf { it.size <= MAX_BYTES }

    fun read(bytes: ByteArray): Read? = runCatching {
        object : ObjectInputStream(ByteArrayInputStream(bytes)) {
            /** Only this app's own types and plain Java and Kotlin ones. */
            override fun resolveClass(desc: ObjectStreamClass): Class<*> {
                require(OWN.any(desc.name.trimStart('[', 'L')::startsWith) || desc.name.startsWith("[") && desc.name.length == 2)
                return Class.forName(desc.name, false, KeptValue::class.java.classLoader)
            }
        }.use { Read(it.readObject()) }
    }.getOrNull()

    private val OWN = listOf("com.xemmy.mmbank.", "java.", "kotlin.")
}

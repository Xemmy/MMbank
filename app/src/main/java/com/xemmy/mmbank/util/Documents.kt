package com.xemmy.mmbank.util

import android.content.ContentResolver
import android.net.Uri

/**
 * Makes [bytes] the whole content of the document the user chose; false when it can't be opened. Plain
 * "w" keeps the end of a longer old file on Android 10 and later, which spoils a backup saved over one.
 */
fun ContentResolver.replaceDocument(uri: Uri, bytes: ByteArray): Boolean {
    val stream = openToReplace { mode -> openOutputStream(uri, mode) } ?: return false
    stream.use { it.write(bytes) }
    return true
}

/** Opens for writing from an empty file, or plainly where the storage app doesn't know how to empty one. */
internal fun <T : Any> openToReplace(open: (mode: String) -> T?): T? =
    runCatching { open("wt") }.getOrNull() ?: open("w")

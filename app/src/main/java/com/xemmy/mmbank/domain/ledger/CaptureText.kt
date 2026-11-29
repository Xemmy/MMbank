package com.xemmy.mmbank.domain.ledger

import com.xemmy.mmbank.domain.parser.TextNormalizer
import java.security.MessageDigest
import java.util.Locale

/**
 * "The same message text", the one way capture dedup compares it (0.144.0).
 *
 * The same bank SMS reaches the app through more than one app, and each lays it out its own
 * way: Google Messages keeps the SMS's line breaks, the bank's own app joins them into one
 * line and drops the space before an account number ("رقم XXX810001" vs "رقمXXX810001"),
 * and RTL text picks up invisible bidi marks. None of that changes which message it is, so
 * the key ignores all of it:
 *  - Arabic-Indic digits and the Arabic decimal/thousands marks fold to ASCII ([TextNormalizer]);
 *  - every whitespace character is dropped, not just collapsed (NBSP and the other Unicode spaces too);
 *  - every format character is dropped (bidi marks, ZWJ/ZWNJ, U+061C, BOM);
 *  - case is ignored.
 * Every word, number and punctuation mark stays, in order, so two different messages still
 * have different keys.
 */
object CaptureText {

    /** The comparison key of [text]; empty for null or blank text. */
    fun key(text: String?): String {
        if (text.isNullOrBlank()) return ""
        val normalized = TextNormalizer.normalize(text)
        val out = StringBuilder(normalized.length)
        for (c in normalized) {
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) continue
            if (Character.getType(c) == Character.FORMAT.toInt()) continue
            out.append(c)
        }
        return out.toString().lowercase(Locale.ROOT)
    }

    /**
     * A short fingerprint of [key] (16 hex characters of its SHA-256), stored per merged copy in
     * `transactions.captureCopies`; empty for null or blank text.
     */
    fun hash(text: String?): String {
        val k = key(text)
        if (k.isEmpty()) return ""
        val digest = MessageDigest.getInstance("SHA-256").digest(k.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(HASH_LENGTH)
    }

    /** Both texts are present and have the same key. */
    fun same(a: String?, b: String?): Boolean {
        val x = key(a)
        return x.isNotEmpty() && x == key(b)
    }

    const val HASH_LENGTH = 16
}

package com.xemmy.mmbank.util

import java.util.Locale

/**
 * Keeps names, amounts and dates readable where Arabic and English meet in one line.
 *
 * Signs, spaces and commas have no direction of their own: inside an Arabic sentence a phone shows
 * "−340.00 AED" as "AED 340.00−", and in an English line an Arabic shop swallows the date beside
 * it. A pair of invisible characters (an isolate) around such a piece keeps its own order and
 * leaves the words around it alone.
 *
 * Only a piece written against the line's own direction gets a pair, and never one inside another:
 * Android's line layout (`AndroidBidi.directions`) puts pieces within pieces in the wrong order.
 * That is why the pairs are added here, once the values are known, and not written in strings.xml.
 */
object BidiText {
    /** Opens a piece that is always read left to right, like an amount. */
    const val ISOLATE_LTR = '\u2066'

    /** Opens a piece that is read in the direction of its own first letter. */
    const val ISOLATE = '\u2068'

    /** Closes the piece opened last. */
    const val POP = '\u2069'

    /** An invisible left-to-right letter. */
    const val MARK_LTR = '\u200E'

    /** Marks where an amount goes in a sentence (`withMoney`); it is replaced before anything is drawn. */
    const val SLOT = '\u0001'

    /** Whether [text] has a letter of a right-to-left script (Arabic, Hebrew). */
    fun hasRtl(text: CharSequence): Boolean = text.any(::isRtl)

    /**
     * Whether a sentence reads right to left, judged by its own words: an English one shown in an
     * Arabic app still reads left to right. Null when it has no words, like "%1$s · %2$s".
     */
    fun readsRightToLeft(sentence: String): Boolean? {
        if (hasRtl(sentence)) return true
        var inPlaceholder = false
        for (c in sentence) {
            when {
                inPlaceholder -> if (c.isLetter() || c == '%') inPlaceholder = false
                c == '%' -> inPlaceholder = true
                c.isLetter() -> return false
            }
        }
        return null
    }

    /** [text] as it goes into a line that reads right to left, or left to right. */
    fun piece(text: String, rightToLeft: Boolean): String = when {
        text.isEmpty() || text.any { it in KEPT_APART } -> text
        rightToLeft -> if (hasRtl(text) || isPlainNumber(text)) text else "$ISOLATE_LTR$text$POP"
        hasRtl(text) -> "$ISOLATE$text$POP"
        else -> text
    }

    /** [parts] in one line that reads right to left, or left to right. */
    fun join(parts: List<String>, rightToLeft: Boolean, separator: String = " · "): String =
        if (parts.any(::hasRtl)) parts.joinToString(separator) { piece(it, rightToLeft) } else parts.joinToString(separator)

    /**
     * [template] with its [args] filled in, each readable in the sentence around it. Digits are
     * always 0-9, like the app's amounts. [screenRightToLeft] decides for a template without words.
     */
    fun sentence(template: String, args: Array<out Any?>, screenRightToLeft: Boolean = false): String {
        val rightToLeft = readsRightToLeft(template) ?: screenRightToLeft
        // "%" leaves the digits before it once an Arabic word comes first, so the two are one piece.
        val percents = if (rightToLeft) PERCENT.findAll(template).toList() else emptyList()
        val inPercent = percents.mapNotNull { it.groupValues[1].toIntOrNull()?.minus(1) }
        val line = if (percents.isEmpty()) template else PERCENT.replace(template) { "$ISOLATE_LTR${it.value}$POP" }
        val pieces = Array(args.size) { i ->
            val arg = args[i]
            if (arg is CharSequence && i !in inPercent) piece(arg.toString(), rightToLeft) else arg
        }
        return String.format(Locale.US, line, *pieces)
    }

    private fun isRtl(c: Char): Boolean = when (Character.getDirectionality(c)) {
        Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> true
        else -> false
    }

    /** Digits keep their own order everywhere. */
    private fun isPlainNumber(text: String): Boolean = text[0] in '0'..'9' && text.all { it in '0'..'9' || it == ',' || it == '.' }

    /** "%1$s%%" or "50%%" in a template. */
    private val PERCENT = Regex("""(?:%(\d+)\$[ds]|\d[\d.,]*)%%""")

    private const val KEPT_APART = "$ISOLATE_LTR$ISOLATE$POP$SLOT"
}

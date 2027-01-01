package com.xemmy.mmbank.util

import java.text.Bidi

/** [line] as a phone draws it, left to right: the way to check that a value survives in an Arabic line. */
internal fun drawnOrder(line: String, rightToLeft: Boolean): String {
    val bidi = bidi(line, rightToLeft)
    val runs = (0 until bidi.runCount).map { run ->
        val part = line.substring(bidi.getRunStart(run), bidi.getRunLimit(run))
        if (bidi.getRunLevel(run) % 2 == 1) part.reversed() else part
    }.toTypedArray()
    val levels = ByteArray(runs.size) { bidi.getRunLevel(it).toByte() }
    Bidi.reorderVisually(levels, 0, runs, 0, runs.size)
    return runs.joinToString("").filterNot { it in '\u2066'..'\u2069' || it == '\u200E' }
}

/**
 * How deep pieces sit inside pieces: 0 or 1 for the line itself, one more for a piece written
 * against it. Android puts anything deeper in the wrong order (see [BidiText]).
 */
internal fun highestLevel(line: String, rightToLeft: Boolean): Int {
    val bidi = bidi(line, rightToLeft)
    return (0 until bidi.runCount).maxOf { bidi.getRunLevel(it) }
}

private fun bidi(line: String, rightToLeft: Boolean) =
    Bidi(line, if (rightToLeft) Bidi.DIRECTION_RIGHT_TO_LEFT else Bidi.DIRECTION_LEFT_TO_RIGHT)

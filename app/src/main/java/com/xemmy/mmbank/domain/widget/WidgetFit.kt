package com.xemmy.mmbank.domain.widget

/** How large a text is drawn, in dp. */
data class TextBox(val width: Float, val height: Float)

/** Measures a text the way the home screen will draw it, the phone's own text size included. */
fun interface TextRuler {
    /** One line when [maxWidth] is null, else wrapped to it. [sp] is the text size. */
    fun measure(text: String, sp: Int, strong: Boolean, maxWidth: Float?): TextBox
}

/** The room inside a widget once its own padding is taken off, in dp. */
data class WidgetSpace(val width: Float, val height: Float, val sidePadding: Float, val topPadding: Float) {
    companion object {
        /** A short widget keeps its height for the figures. */
        fun of(width: Float, height: Float): WidgetSpace {
            val side = if (width < 200f) 12f else 16f
            val top = when {
                height < 70f -> 4f
                height < 110f -> 8f
                height < 150f -> 12f
                else -> 16f
            }
            return WidgetSpace((width - 2 * side).coerceAtLeast(0f), (height - 2 * top).coerceAtLeast(0f), side, top)
        }
    }
}

/**
 * Decides what a widget shows at the size it was given, so nothing is ever cut in half: a launcher
 * makes a widget anything from one cell to the whole screen, and the phone's text size adds to that.
 * Pure: the sizes come from a [TextRuler].
 */
object WidgetFit {

    /** Sizes a widget's main figure can take, biggest first. */
    val HEADLINE_SIZES: List<Int> = listOf(36, 32, 28, 26, 24, 22, 20, 18, 16, 14, 12, 11, 10, 9)

    /** At this size a figure reads at a glance; a shorter way to write it is only tried below it. */
    const val COMFORTABLE = 20

    /** A way to lay a widget out: its [parts] take [height] besides the main figure, which gets at least [smallest] sp. */
    data class Layout<out P>(val parts: P, val height: Float, val smallest: Int)

    data class Fit<out P>(val parts: P, val headline: String, val sp: Int)

    /**
     * The first of [layouts] (richest first) that fits, with the main figure as large as it goes.
     * [headlines] are ways to write that figure, the preferred one first ("1,234.50 AED", "1,235 AED").
     * When nothing fits, the last layout with the shortest figure at the smallest size.
     */
    fun <P> pick(layouts: List<Layout<P>>, headlines: List<String>, space: WidgetSpace, ruler: TextRuler): Fit<P> {
        val smallestOfAll = HEADLINE_SIZES.last()
        val widest = headlines.map { text ->
            text to (HEADLINE_SIZES.firstOrNull { ruler.measure(text, it, true, null).width <= space.width } ?: 0)
        }
        val (headline, maxSp) = widest.firstOrNull { it.second >= COMFORTABLE }
            ?: widest.maxBy { it.second }.takeIf { it.second > 0 }
            ?: (headlines.last() to smallestOfAll)
        for (layout in layouts) {
            val sp = HEADLINE_SIZES.filter { it <= maxSp && it >= minOf(layout.smallest, maxSp) }
                .firstOrNull { ruler.measure(headline, it, true, null).height + layout.height <= space.height }
            if (sp != null) return Fit(layout.parts, headline, sp)
        }
        return Fit(layouts.last().parts, headline, smallestOfAll)
    }

    /**
     * How many rows from the top fit into [height] with [gap] between them. Each has its own height:
     * an Arabic name or an icon makes its row taller than the others.
     */
    fun rows(rowHeights: List<Float>, gap: Float, height: Float): Int =
        (rowHeights.size downTo 1).firstOrNull { rowsHeight(rowHeights.take(it), gap) <= height } ?: 0

    /** What rows of these heights take with [gap] between them. */
    fun rowsHeight(rowHeights: List<Float>, gap: Float): Float =
        if (rowHeights.isEmpty()) 0f else rowHeights.sum() + (rowHeights.size - 1) * gap

    /** The first of [texts] (longest first) that fits on one line of [width], or null. */
    fun firstThatFits(texts: List<String>, sp: Int, strong: Boolean, width: Float, ruler: TextRuler): String? =
        texts.firstOrNull { ruler.measure(it, sp, strong, null).width <= width }

    /** [text] on one line of [width], cut with "…" where it has to be. */
    fun oneLine(text: String, sp: Int, strong: Boolean, width: Float, ruler: TextRuler): String {
        if (ruler.measure(text, sp, strong, null).width <= width) return text
        var low = 0
        var high = text.length
        // The longest start of the text that still leaves room for the dots.
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (ruler.measure(cut(text, mid), sp, strong, null).width <= width) low = mid else high = mid - 1
        }
        return cut(text, low)
    }

    private fun cut(text: String, length: Int): String {
        // Never half an emoji.
        val end = if (length in 1 until text.length && text[length - 1].isHighSurrogate()) length - 1 else length
        return text.take(end).trimEnd() + "…"
    }
}

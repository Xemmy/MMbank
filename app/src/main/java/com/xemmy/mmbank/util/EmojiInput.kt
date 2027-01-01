package com.xemmy.mmbank.util

/** Reads the one symbol of an icon field. */
object EmojiInput {

    private const val JOINER = 0x200D
    private val VARIATIONS = 0xFE00..0xFE0F
    private val SKIN_TONES = 0x1F3FB..0x1F3FF
    private val TAGS = 0xE0020..0xE007F
    private val FLAG_LETTERS = 0x1F1E6..0x1F1FF

    /**
     * The last whole symbol of [text], so a new emoji typed after the old one replaces it. A family, a
     * skin tone or a flag is several characters and stays whole: cutting a text to its first two
     * characters left half a flag. Empty when there is nothing but spaces.
     */
    fun lastSymbol(text: String): String {
        val points = text.trim().codePoints().toArray()
        if (points.isEmpty()) return ""
        var start = 0
        for (i in 1..points.lastIndex) {
            val flag = points[i] in FLAG_LETTERS && i - start == 1 && points[start] in FLAG_LETTERS
            val joined = points[i - 1] == JOINER || extends(points[i]) || flag
            if (!joined) start = i
        }
        return String(points, start, points.size - start).trim()
    }

    private fun extends(point: Int): Boolean =
        point == JOINER || point in VARIATIONS || point in SKIN_TONES || point in TAGS ||
            when (Character.getType(point).toByte()) {
                Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK -> true
                else -> false
            }
}

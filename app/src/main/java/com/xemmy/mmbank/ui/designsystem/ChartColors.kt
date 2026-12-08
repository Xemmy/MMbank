package com.xemmy.mmbank.ui.designsystem

import androidx.compose.ui.graphics.Color
import com.xemmy.mmbank.ui.theme.MMColors
import com.xemmy.mmbank.ui.theme.oklabDistance
import com.xemmy.mmbank.ui.theme.readableOn

/**
 * What a chart series would like to be coloured: its [own] colour (a category's
 * colour), or [neutral] for a rollup such as "Other". Both unset means "use the
 * next chart token", which is how every chart looked before category colours.
 */
data class SeriesTint(val own: Color? = null, val neutral: Boolean = false)

/** Two series closer than this (Oklab distance) read as the same colour, so the later one moves. */
const val MIN_SERIES_DISTANCE = 0.06f

/**
 * One colour per [tints] entry, in order:
 * - neutral entries get [neutral] (the token grey), reserved first;
 * - an own colour is nudged to [minContrast] against every [backgrounds] and kept
 *   when it is at least [minDistance] from every colour already used;
 * - otherwise the first [palette] colour that is distinct from all used ones;
 * - if the palette runs out, the readable own colour (or palette by position).
 * Charts still label every series, so colour is never the only key.
 */
fun resolveSeriesColors(
    tints: List<SeriesTint>,
    palette: List<Color>,
    neutral: Color,
    backgrounds: List<Color>,
    minContrast: Float = 3f,
    minDistance: Float = MIN_SERIES_DISTANCE,
): List<Color> {
    val used = mutableListOf<Color>()
    if (tints.any { it.neutral }) used += neutral
    fun distinct(c: Color) = used.all { oklabDistance(c, it) >= minDistance }
    return tints.mapIndexed { i, tint ->
        if (tint.neutral) return@mapIndexed neutral
        val own = tint.own?.let { readableOn(it, backgrounds, minContrast) }
        val pick = when {
            own != null && distinct(own) -> own
            else -> palette.firstOrNull { distinct(it) }
                ?: own
                ?: palette.getOrNull(i % palette.size.coerceAtLeast(1))
                ?: neutral
        }
        used += pick
        pick
    }
}

/**
 * Series colours for a chart drawn on a card. With no own or neutral tints this
 * is exactly [chartSeriesColor] by position (today's look); otherwise own colours
 * are resolved against `chart1..chart7`, with `chart8` as the neutral grey.
 */
fun MMColors.seriesColors(tints: List<SeriesTint>): List<Color> =
    if (tints.all { it.own == null && !it.neutral }) {
        tints.indices.map { chartSeriesColor(it) }
    } else {
        resolveSeriesColors(
            tints = tints,
            palette = chartPalette.take(7),
            neutral = chart8,
            backgrounds = listOf(surface, surfaceRaised),
        )
    }

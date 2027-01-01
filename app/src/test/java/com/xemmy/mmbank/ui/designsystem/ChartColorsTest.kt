package com.xemmy.mmbank.ui.designsystem

import androidx.compose.ui.graphics.Color
import com.xemmy.mmbank.ui.theme.MMColors
import com.xemmy.mmbank.ui.theme.colorFromHexOrNull
import com.xemmy.mmbank.ui.theme.contrastRatio
import com.xemmy.mmbank.ui.theme.darkMMColors
import com.xemmy.mmbank.ui.theme.graphiteDarkMMColors
import com.xemmy.mmbank.ui.theme.graphiteLightMMColors
import com.xemmy.mmbank.ui.theme.lightMMColors
import com.xemmy.mmbank.ui.theme.oklabDistance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartColorsTest {

    private val palettes = mapOf(
        "obsidian dark" to darkMMColors(),
        "obsidian light" to lightMMColors(),
        "graphite dark" to graphiteDarkMMColors(),
        "graphite light" to graphiteLightMMColors(),
    )

    /** Seeded category colours (AppDatabase), Loans repeating Fuel's #8D6E63. */
    private val seeded = listOf(
        "#4CAF50", "#FF7043", "#29B6F6", "#FFCA28", "#AB47BC", "#EC407A", "#26A69A", "#66BB6A",
        "#9E9E9E", "#8D6E63", "#7E57C2", "#5C6BC0", "#78909C", "#EF5350", "#8D6E63",
    )

    /** The swatches offered when creating a category (CategoryPresets.PRESET_COLORS). */
    private val presets = listOf(
        "#4CAF50", "#FF7043", "#29B6F6", "#FFCA28", "#AB47BC",
        "#EC407A", "#26A69A", "#66BB6A", "#8D6E63", "#78909C",
        "#EF5350", "#7E57C2", "#5C6BC0", "#26C6DA", "#9CCC65",
        "#D4E157", "#FFA726", "#FF8A65", "#A1887F", "#BDBDBD",
    )

    private fun hex(h: String): Color = requireNotNull(colorFromHexOrNull(h))

    private fun MMColors.backgrounds() = listOf(surface, surfaceRaised)

    private fun assertReadable(name: String, c: MMColors, colors: List<Color>) {
        for (color in colors) {
            for (bg in c.backgrounds()) {
                val r = contrastRatio(color, bg)
                assertTrue("$name $color on $bg = $r", r >= 3f)
            }
        }
    }

    private fun assertDistinct(name: String, colors: List<Color>) {
        for (i in colors.indices) {
            for (j in i + 1 until colors.size) {
                val d = oklabDistance(colors[i], colors[j])
                assertTrue("$name ${colors[i]} vs ${colors[j]} = $d", d >= MIN_SERIES_DISTANCE)
            }
        }
    }

    @Test
    fun `default tints keep today's positional chart colours`() {
        palettes.forEach { (name, c) ->
            val out = c.seriesColors(List(10) { SeriesTint() })
            assertEquals(name, List(10) { c.chartSeriesColor(it) }, out)
        }
    }

    @Test
    fun `an already readable distinct colour is kept as is`() {
        val c = darkMMColors()
        val blue = hex("#29B6F6")
        assertEquals(listOf(blue), c.seriesColors(listOf(SeriesTint(blue))))
    }

    @Test
    fun `every seeded and preset colour is nudged to 3 to 1 in every palette`() {
        palettes.forEach { (name, c) ->
            (seeded + presets).distinct().forEach { h ->
                assertReadable("$name $h", c, c.seriesColors(listOf(SeriesTint(hex(h)))))
            }
        }
    }

    @Test
    fun `two categories sharing a colour get different slices`() {
        palettes.forEach { (name, c) ->
            val brown = hex("#8D6E63")
            val out = c.seriesColors(listOf(SeriesTint(brown), SeriesTint(brown)))
            assertNotEquals(name, out[0], out[1])
            assertDistinct(name, out)
        }
    }

    @Test
    fun `the Other rollup gets the neutral token grey`() {
        palettes.forEach { (name, c) ->
            val out = c.seriesColors(listOf(SeriesTint(hex("#4CAF50")), SeriesTint(neutral = true)))
            assertEquals(name, c.chart8, out[1])
        }
    }

    @Test
    fun `an own colour equal to the neutral grey moves to a chart token`() {
        palettes.forEach { (name, c) ->
            val out = c.seriesColors(listOf(SeriesTint(c.chart8), SeriesTint(neutral = true)))
            assertEquals(name, c.chart8, out[1])
            assertNotEquals(name, c.chart8, out[0])
            assertDistinct(name, out)
        }
    }

    @Test
    fun `every top-4 plus Other donut is readable and distinct in every palette`() {
        fun <T> combinations(items: List<T>, k: Int): List<List<T>> =
            if (k == 0) listOf(emptyList())
            else items.indices.flatMap { i -> combinations(items.drop(i + 1), k - 1).map { listOf(items[i]) + it } }

        palettes.forEach { (name, c) ->
            for (pool in listOf(seeded, presets)) {
                for (combo in combinations(pool, 4)) {
                    val tints = combo.map { SeriesTint(hex(it)) } + SeriesTint(neutral = true)
                    val out = c.seriesColors(tints)
                    assertReadable("$name $combo", c, out)
                    assertDistinct("$name $combo", out)
                }
            }
        }
    }

    @Test
    fun `a long category list keeps one colour per slice and stays readable`() {
        palettes.forEach { (name, c) ->
            val tints = presets.map { SeriesTint(hex(it)) } + SeriesTint(neutral = true)
            val out = c.seriesColors(tints)
            assertEquals(tints.size, out.size)
            assertReadable(name, c, out)
        }
    }

    @Test
    fun `a slice without its own colour among coloured ones takes a distinct token`() {
        val c = darkMMColors()
        val out = c.seriesColors(listOf(SeriesTint(hex("#29B6F6")), SeriesTint()))
        assertEquals(2, out.size)
        assertDistinct("mixed", out)
    }

    @Test
    fun `an empty palette never crashes`() {
        val out = resolveSeriesColors(
            tints = listOf(SeriesTint(), SeriesTint(hex("#4CAF50")), SeriesTint(hex("#4CAF50"))),
            palette = emptyList(),
            neutral = Color.Gray,
            backgrounds = listOf(Color.White),
        )
        assertEquals(3, out.size)
    }
}

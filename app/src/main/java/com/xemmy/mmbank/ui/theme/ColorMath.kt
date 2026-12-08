package com.xemmy.mmbank.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure colour maths shared by charts, wallet cards and the Home hero glow. Only
 * [androidx.compose.ui.graphics.Color] (which runs on the plain JVM) is used, so
 * every helper here is unit-testable without the Android framework.
 */

/** WCAG 2.x contrast ratio of two opaque colours, from 1 (same) to 21 (black on white). */
fun contrastRatio(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

/** Channel-wise sRGB mix: [t] 0 gives [from], 1 gives [to]. The result is always opaque. */
fun mixSrgb(from: Color, to: Color, t: Float): Color {
    val k = t.coerceIn(0f, 1f)
    fun channel(a: Float, b: Float) = (a + (b - a) * k).coerceIn(0f, 1f)
    return Color(
        red = channel(from.red, to.red),
        green = channel(from.green, to.green),
        blue = channel(from.blue, to.blue),
        alpha = 1f,
    )
}

/** Number of mixing steps [readableOn] takes on its way to white or black (5% each). */
private const val READABLE_STEPS = 20

/**
 * [color] nudged just far enough to clear [minContrast] against every one of
 * [backgrounds]: mixed toward white on a dark theme (judged by the first
 * background) and toward black on a light one, in 5% steps. A colour that
 * already clears is returned unchanged (made opaque). Always terminates: the
 * last step is pure white or black.
 */
fun readableOn(color: Color, backgrounds: List<Color>, minContrast: Float = 3f): Color {
    val opaque = color.copy(alpha = 1f)
    if (backgrounds.isEmpty()) return opaque
    val target = if (backgrounds.first().luminance() < 0.5f) Color.White else Color.Black
    var out = opaque
    for (step in 1..READABLE_STEPS) {
        if (backgrounds.all { contrastRatio(out, it) >= minContrast }) return out
        out = mixSrgb(opaque, target, step.toFloat() / READABLE_STEPS)
    }
    return out
}

private fun linear(c: Float): Double {
    val v = c.toDouble()
    return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
}

/** Oklab (Ottosson) coordinates of an sRGB colour; alpha is ignored. */
private fun oklab(c: Color): DoubleArray {
    val r = linear(c.red)
    val g = linear(c.green)
    val b = linear(c.blue)
    val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
    val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
    val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
    return doubleArrayOf(
        0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
        1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
        0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
    )
}

/**
 * Perceptual distance between two colours (Euclidean in Oklab). About 0.05 is
 * "two shades of the same green"; distinct hues are 0.2 and more.
 */
fun oklabDistance(a: Color, b: Color): Float {
    val x = oklab(a)
    val y = oklab(b)
    val dl = x[0] - y[0]
    val da = x[1] - y[1]
    val db = x[2] - y[2]
    return sqrt(dl * dl + da * da + db * db).toFloat()
}

/**
 * "#RRGGBB", "RRGGBB" or "#AARRGGBB" -> [Color]; null when blank or malformed.
 * A pure stand-in for `categoryColor()`, which needs the Android framework.
 */
fun colorFromHexOrNull(hex: String?): Color? {
    val digits = hex?.trim()?.removePrefix("#") ?: return null
    if (digits.length != 6 && digits.length != 8) return null
    if (!digits.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
    val value = digits.toLong(16)
    return Color(if (digits.length == 6) 0xFF000000L or value else value)
}

package com.xemmy.mmbank.ui.motion

import com.xemmy.mmbank.ui.designsystem.ArcSpec
import com.xemmy.mmbank.ui.designsystem.ChartPoint
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Pure maths behind the app's animations, kept free of Compose runtime so it is
 * unit-testable. The composables in Reveal.kt only drive a 0..1 clock and ask
 * these functions what to draw.
 */

/**
 * Where a count-up should start, or null to snap straight to [target]:
 * - disabled (Motion Subtle/Off, balances hidden) or a non-finite value: snap;
 * - the first value ever shown ([previous] null) counts up from 0, unless it is ~0;
 * - a change smaller than [epsilon] (half a cent) snaps;
 * - otherwise it counts from [previous].
 */
fun animationStart(previous: Double?, target: Double, enabled: Boolean, epsilon: Double = 0.005): Double? = when {
    !enabled || !target.isFinite() -> null
    previous == null -> if (abs(target) < epsilon) null else 0.0
    !previous.isFinite() -> null
    abs(target - previous) < epsilon -> null
    else -> previous
}

/**
 * The amount to show at clock [t] (0..1, already eased) of a count from [from]
 * to [to], rounded half-up to [fractionDigits] so it never shows stray digits.
 * Exactly [to] at t >= 1 and exactly [from] at t <= 0. Uses Double, not a
 * Float animation, so cents survive on large balances.
 */
fun countUpValue(from: Double, to: Double, t: Float, fractionDigits: Int = 2): Double {
    if (t >= 1f) return to
    if (t <= 0f) return from
    val raw = from + (to - from) * t
    if (!raw.isFinite()) return to
    return BigDecimal(raw).setScale(fractionDigits.coerceAtLeast(0), RoundingMode.HALF_UP).toDouble()
}

/** A chart's reveal starts at 0 only when enabled and its data ([key]) has not been revealed yet; else it is drawn complete. */
fun revealStart(playedKey: Int?, key: Int, enabled: Boolean): Float = if (enabled && playedKey != key) 0f else 1f

/**
 * Donut arcs as seen [progress] (0..1) through a clockwise wipe that starts at
 * [startAngle] (12 o'clock): each arc shows only the part the wipe has passed.
 * Progress 0 hides every arc; 1 returns [arcs] unchanged.
 */
fun revealedArcs(arcs: List<ArcSpec>, progress: Float, startAngle: Float = -90f): List<ArcSpec> {
    if (progress >= 1f) return arcs
    if (progress <= 0f) return arcs.map { it.copy(sweep = 0f) }
    val cutoff = startAngle + 360f * progress
    return arcs.map { arc -> arc.copy(sweep = (cutoff - arc.startAngle).coerceIn(0f, arc.sweep)) }
}

/**
 * Fraction of its full height bar [index] (of [count]) shows at overall
 * [progress], when each bar grows over [window] of the timeline and later bars
 * start later. [window] 1 grows every bar together; the first bar always leads
 * and the last one finishes exactly at progress 1.
 */
fun staggeredFraction(index: Int, count: Int, progress: Float, window: Float): Float {
    if (progress >= 1f) return 1f
    if (progress <= 0f) return 0f
    val w = window.coerceIn(0.05f, 1f)
    val start = if (count <= 1) 0f else index.coerceIn(0, count - 1) * (1f - w) / (count - 1)
    return ((progress - start) / w).coerceIn(0f, 1f)
}

/**
 * The share of the timeline each bar grows over, so neighbours start
 * [staggerMillis] apart within a [totalMillis] reveal; at least 0.3 so many
 * bars never shrink to a flicker. 1 (no stagger) for a single bar or no stagger.
 */
fun staggerWindow(count: Int, staggerMillis: Int, totalMillis: Int): Float {
    if (count <= 1 || staggerMillis <= 0 || totalMillis <= 0) return 1f
    return (1f - staggerMillis.toFloat() * (count - 1) / totalMillis).coerceIn(0.3f, 1f)
}

/**
 * The part of a line chart drawn at [t] (0..1): the first point, every point up
 * to the cut, and an interpolated tip between the last whole point and the next
 * one. t 0 gives just the first point; t 1 gives every point.
 */
fun partialPolyline(points: List<ChartPoint>, t: Float): List<ChartPoint> {
    if (points.size <= 1 || t >= 1f) return points
    if (t <= 0f) return points.take(1)
    val cut = t * (points.size - 1)
    val whole = cut.toInt().coerceIn(0, points.size - 1)
    val frac = cut - whole
    val head = points.subList(0, whole + 1).toList()
    if (frac <= 0f || whole + 1 >= points.size) return head
    val a = points[whole]
    val b = points[whole + 1]
    return head + ChartPoint(a.x + (b.x - a.x) * frac, a.y + (b.y - a.y) * frac)
}

/** Decelerating ease (fast start, gentle settle) for 0..1 progress; clamps outside it. */
fun easeOutCubic(x: Float): Float {
    val t = 1f - x.coerceIn(0f, 1f)
    return 1f - t * t * t
}

/**
 * Entrance progress (0..1, eased) of list row [index] at [elapsedMillis] of a
 * list's first show: each row takes [itemMillis] and starts [stepMillis] after
 * the one above it, capped at [maxStaggered] rows so a long screen never waits.
 * Rows composed after the entrance ended get 1. [itemMillis] 0 means "no entrance".
 */
fun staggeredProgress(index: Int, elapsedMillis: Float, itemMillis: Int, stepMillis: Int, maxStaggered: Int = MAX_STAGGERED_ROWS): Float {
    if (itemMillis <= 0) return 1f
    val start = index.coerceIn(0, (maxStaggered - 1).coerceAtLeast(0)) * stepMillis.coerceAtLeast(0)
    return easeOutCubic((elapsedMillis - start) / itemMillis)
}

/** Rows past this many enter together with the last staggered one. */
const val MAX_STAGGERED_ROWS = 8

/** A bottom-bar icon pops only when it becomes selected, not when it loses selection or stays put. */
fun shouldPop(wasSelected: Boolean, selected: Boolean): Boolean = !wasSelected && selected

/** Scale of a card while [pressed]; [pressScale] 1 (Subtle/Off) never squishes. */
fun pressScaleTarget(pressed: Boolean, pressScale: Float): Float = if (pressed) pressScale.coerceIn(0.5f, 1f) else 1f


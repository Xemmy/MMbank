package com.xemmy.mmbank.ui.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.R
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.motion.rememberRevealProgress
import com.xemmy.mmbank.ui.motion.staggerWindow
import com.xemmy.mmbank.ui.motion.staggeredFraction
import com.xemmy.mmbank.ui.util.stringResource

/** One bar: a short [label] under it, its [value], and the [name] its readout uses ("12 Dec" for "12"). */
data class BarEntry(val label: String, val value: Double, val name: String = label)

/**
 * Vertical bar chart on a "nice" scale. Tap a bar to read its value below the
 * chart; until then the highest bar is named. The whole chart is announced as one [title]
 * summary. While hide-balances is on it draws equal flat bars and no figures.
 */
@Composable
fun BarChart(
    entries: List<BarEntry>,
    title: String,
    valueLabel: (Double) -> String,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 120.dp,
) {
    val colors = MMTheme.colors
    val hidden = LocalHideBalances.current
    var selected by remember(entries) { mutableStateOf<Int?>(null) }
    val fractions = remember(entries, hidden) {
        if (hidden) entries.map { 0.35f } else barFractions(entries.map { it.value })
    }
    val words = rememberChartWords()
    val summary = if (hidden) {
        hiddenChartSummary(title, words)
    } else {
        barChartSummary(title, entries.map { it.name }, entries.map { it.value }, valueLabel, words)
    }
    val picked = selected?.let { entries.getOrNull(it) }
    // Bars grow from the baseline, neighbours a beat apart (Motion Full), once per data set.
    val motion = MMTheme.motion
    val reveal = rememberRevealProgress(entries.hashCode(), enabled = !hidden)
    val window = staggerWindow(entries.size, motion.chartStaggerMillis, motion.chartRevealMillis ?: 0)
    val highest = remember(entries) { peakIndex(entries.map { it.value })?.let(entries::get) }
    val readout = when {
        hidden -> stringResource(R.string.chart_readout_hidden)
        picked != null -> "${picked.name}: ${valueLabel(picked.value)}"
        highest == null -> stringResource(R.string.chart_readout_empty)
        else -> stringResource(R.string.chart_readout_highest, highest.name, valueLabel(highest.value))
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(MMSpacing.xs)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(chartHeight)
                .chartSummary(summary)
                .pointerInput(entries, hidden) {
                    if (!hidden) {
                        detectTapGestures { tap ->
                            val hit = barIndexAt(tap.x, size.width.toFloat(), entries.size)
                            selected = if (hit == selected) null else hit
                        }
                    }
                },
        ) {
            val n = fractions.size
            if (n == 0) return@Canvas
            val slot = size.width / n
            val barWidth = slot * 0.6f
            val radius = CornerRadius(MMSpacing.xs.toPx())
            val minBar = MMSpacing.xxs.toPx()
            val progress = reveal.value
            fractions.forEachIndexed { i, f ->
                val grown = staggeredFraction(i, n, progress, window)
                val barHeight = if (f > 0f) (size.height * f).coerceAtLeast(minBar) * grown else 0f
                val topLeft = Offset(slot * i + (slot - barWidth) / 2f, size.height - barHeight)
                val barSize = Size(barWidth, barHeight)
                val isSelected = selected == i
                val fill = when {
                    hidden -> colors.borderStrong
                    selected == null || isSelected -> colors.accent
                    else -> colors.accent.copy(alpha = 0.45f)
                }
                drawRoundRect(fill, topLeft, barSize, radius)
                if (isSelected && barHeight > 0f) {
                    // Outline so the selection is visible without relying on the dimmed neighbours.
                    drawRoundRect(colors.textPrimary, topLeft, barSize, radius, style = Stroke(width = MMSpacing.xxs.toPx()))
                }
            }
            drawLine(
                color = colors.borderStrong,
                start = Offset(0f, size.height),
                end = Offset(size.width, size.height),
                strokeWidth = 1.dp.toPx(),
            )
        }
        BarAxisLabels(entries.map { it.label })
        ChartReadout(readout)
    }
}

/**
 * The labels under the bars. Drawn on the bars' own left-to-right axis (a Row would mirror in
 * Arabic while the bars don't), whole, and only as many as fit ([axisLabelStep]): every label in
 * its own bar's width cut "28" down to "2".
 */
@Composable
private fun BarAxisLabels(labels: List<String>) {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val style = MaterialTheme.typography.labelSmall
    val color = MMTheme.colors.textSecondary
    val measured = remember(measurer, labels, style) {
        labels.map { measurer.measure(it, style, softWrap = false, maxLines = 1) }
    }
    val height = with(LocalDensity.current) { (measured.maxOfOrNull { it.size.height } ?: 0).toDp() }
    Canvas(Modifier.fillMaxWidth().height(height).clearAndSetSemantics { }) {
        if (measured.isEmpty()) return@Canvas
        val slot = size.width / measured.size
        val step = axisLabelStep(measured.size, slot, measured.maxOf { it.size.width }.toFloat(), MMSpacing.sm.toPx())
        for (i in measured.indices step step) {
            val text = measured[i]
            val x = slot * i + (slot - text.size.width) / 2f
            drawText(text, color, Offset(x.coerceIn(0f, (size.width - text.size.width).coerceAtLeast(0f)), 0f))
        }
    }
}

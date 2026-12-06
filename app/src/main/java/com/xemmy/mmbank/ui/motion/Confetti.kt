package com.xemmy.mmbank.ui.motion

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntSize
import com.xemmy.mmbank.ui.theme.MMTheme
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** One paper of confetti, in pixels; mutated in place by [Confetti.step] to keep frames allocation-free. */
class ConfettiParticle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var angle: Float,
    val spin: Float,
    val width: Float,
    val height: Float,
    val colorIndex: Int,
    val life: Float,
    var age: Float = 0f,
)

/**
 * Pure confetti physics: two cannons in the bottom corners fire papers up and
 * inward; gravity pulls them back, air slows their sideways drift, falling
 * speed is capped so they flutter, and each fades out over its last half
 * second. Speeds are in dp so the burst looks the same on every screen.
 */
object Confetti {
    /** dp per second squared. */
    const val GRAVITY_DP = 1400f

    /** Fastest fall, dp per second, so papers flutter instead of dropping. */
    const val TERMINAL_DP = 420f

    /** Share of sideways speed kept after one second. */
    const val DRAG_PER_SECOND = 0.35f

    /** Seconds over which a paper fades out at the end of its life. */
    const val FADE_SECONDS = 0.5f

    const val DEFAULT_COUNT = 120

    private fun Random.between(from: Float, until: Float) = from + nextFloat() * (until - from)

    /** [count] papers from alternating bottom corners of a [widthPx] x [heightPx] area; deterministic for a seeded [random]. */
    fun spawn(random: Random, count: Int, widthPx: Float, heightPx: Float, density: Float, colorCount: Int): List<ConfettiParticle> =
        List(count.coerceAtLeast(0)) { i ->
            val fromLeft = i % 2 == 0
            // Screen y grows downward, so negative angles point up; the left cannon leans right, the right one left.
            val degrees = if (fromLeft) random.between(-80f, -60f) else random.between(-120f, -100f)
            val radians = Math.toRadians(degrees.toDouble())
            val speed = random.between(900f, 1500f) * density
            ConfettiParticle(
                x = if (fromLeft) 0f else widthPx,
                y = heightPx,
                vx = (cos(radians) * speed).toFloat(),
                vy = (sin(radians) * speed).toFloat(),
                angle = random.between(0f, 360f),
                spin = random.between(-540f, 540f),
                width = random.between(6f, 10f) * density,
                height = random.between(10f, 16f) * density,
                colorIndex = if (colorCount > 0) random.nextInt(colorCount) else 0,
                life = random.between(2.0f, 2.6f),
            )
        }

    /** Advances [p] by [dt] seconds (semi-implicit Euler). A non-positive [dt] changes nothing. */
    fun step(p: ConfettiParticle, dt: Float, density: Float) {
        if (dt <= 0f) return
        p.vy = (p.vy + GRAVITY_DP * density * dt).coerceAtMost(TERMINAL_DP * density)
        p.vx *= DRAG_PER_SECOND.pow(dt)
        p.x += p.vx * dt
        p.y += p.vy * dt
        p.angle += p.spin * dt
        p.age += dt
    }

    /** Still drawn: within its life and not fallen past the bottom of a [heightPx]-tall area. */
    fun alive(p: ConfettiParticle, heightPx: Float): Boolean =
        p.age < p.life && !(p.vy > 0f && p.y > heightPx + p.height)

    /** Opacity: 1 until the last [FADE_SECONDS] of life, then down to 0. */
    fun alpha(p: ConfettiParticle): Float {
        val remaining = p.life - p.age
        return if (remaining >= FADE_SECONDS) 1f else (remaining / FADE_SECONDS).coerceIn(0f, 1f)
    }

    /** Steps every particle and drops the ones that are done. */
    fun stepAll(particles: MutableList<ConfettiParticle>, dt: Float, density: Float, heightPx: Float) {
        particles.forEach { step(it, dt, density) }
        particles.removeAll { !alive(it, heightPx) }
    }
}

/** Ask for a confetti burst from anywhere under the app's [ConfettiOverlay] via [LocalCelebration]. */
@Stable
class CelebrationState {
    var bursts by mutableIntStateOf(0)
        private set

    fun celebrate() {
        bursts++
    }
}

/** The app's celebration host; outside MainActivity (e.g. Quick add) it is a harmless no-op. */
val LocalCelebration = staticCompositionLocalOf { CelebrationState() }

/**
 * Full-screen confetti layer drawn above the app (below the lock screen). It
 * takes no touches and is hidden from TalkBack; nothing is composed while idle.
 * Bursts only play at Motion Full.
 */
@Composable
fun ConfettiOverlay(state: CelebrationState, modifier: Modifier = Modifier) {
    val motion = MMTheme.motion
    val colors = MMTheme.colors
    val palette = remember(colors) { colors.chartPalette.take(7) + colors.accent }
    val particles = remember { ArrayList<ConfettiParticle>() }
    var frame by remember { mutableLongStateOf(0L) }
    var area by remember { mutableStateOf(IntSize.Zero) }
    var active by remember { mutableStateOf(false) }
    val density = LocalDensity.current.density

    LaunchedEffect(state.bursts) {
        if (state.bursts == 0 || !motion.confetti || area == IntSize.Zero) return@LaunchedEffect
        val height = area.height.toFloat()
        particles += Confetti.spawn(Random(System.nanoTime()), Confetti.DEFAULT_COUNT, area.width.toFloat(), height, density, palette.size)
        active = true
        var last = withFrameNanos { it }
        while (particles.isNotEmpty()) {
            val now = withFrameNanos { it }
            // Cap the step so a dropped frame doesn't teleport the papers.
            val dt = ((now - last) / 1_000_000_000f).coerceAtMost(1f / 30f)
            last = now
            Confetti.stepAll(particles, dt, density, height)
            frame++
        }
        active = false
    }

    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged { area = it }
            .clearAndSetSemantics { },
    ) {
        if (active) {
            Canvas(Modifier.fillMaxSize()) {
                if (frame < 0L) return@Canvas // reading the frame counter redraws every tick
                particles.forEach { p ->
                    val color = palette[p.colorIndex % palette.size].copy(alpha = Confetti.alpha(p))
                    rotate(p.angle, pivot = Offset(p.x, p.y)) {
                        drawRect(
                            color = color,
                            topLeft = Offset(p.x - p.width / 2f, p.y - p.height / 2f),
                            size = Size(p.width, p.height),
                        )
                    }
                }
            }
        }
    }
}

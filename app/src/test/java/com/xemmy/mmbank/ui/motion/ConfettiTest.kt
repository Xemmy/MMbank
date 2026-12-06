package com.xemmy.mmbank.ui.motion

import kotlin.math.pow
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfettiTest {

    private val width = 1080f
    private val height = 2340f
    private val density = 3f

    private fun burst(seed: Int = 7, count: Int = 120) =
        Confetti.spawn(Random(seed), count, width, height, density, colorCount = 8)

    private fun paper(vy: Float = -1000f, age: Float = 0f, life: Float = 2.4f, y: Float = 500f) = ConfettiParticle(
        x = 100f, y = y, vx = 300f, vy = vy, angle = 0f, spin = 90f,
        width = 20f, height = 30f, colorIndex = 0, life = life, age = age,
    )

    @Test
    fun `the same seed fires the same burst`() {
        val a = burst()
        val b = burst()
        assertEquals(a.map { listOf(it.x, it.y, it.vx, it.vy, it.angle, it.spin, it.life) }, b.map { listOf(it.x, it.y, it.vx, it.vy, it.angle, it.spin, it.life) })
    }

    @Test
    fun `a burst has the asked count, starts in the bottom corners and flies up and inward`() {
        val papers = burst(count = 50)
        assertEquals(50, papers.size)
        papers.forEachIndexed { i, p ->
            assertEquals(height, p.y, 0f)
            assertTrue("flies up", p.vy < 0f)
            if (i % 2 == 0) {
                assertEquals(0f, p.x, 0f)
                assertTrue("left cannon leans right", p.vx > 0f)
            } else {
                assertEquals(width, p.x, 0f)
                assertTrue("right cannon leans left", p.vx < 0f)
            }
            assertTrue(p.colorIndex in 0 until 8)
            assertEquals(0f, p.age, 0f)
        }
    }

    @Test
    fun `no colours and no papers never crash`() {
        assertTrue(Confetti.spawn(Random(1), 0, width, height, density, 8).isEmpty())
        assertTrue(Confetti.spawn(Random(1), 3, width, height, density, 0).all { it.colorIndex == 0 })
    }

    @Test
    fun `a zero time step changes nothing`() {
        val p = paper()
        Confetti.step(p, 0f, density)
        assertEquals(100f, p.x, 0f)
        assertEquals(500f, p.y, 0f)
        assertEquals(-1000f, p.vy, 0f)
        assertEquals(0f, p.age, 0f)
    }

    @Test
    fun `gravity adds g times dt to the vertical speed`() {
        val p = paper(vy = -1000f)
        val dt = 0.016f
        Confetti.step(p, dt, density)
        assertEquals(-1000f + Confetti.GRAVITY_DP * density * dt, p.vy, 0.001f)
    }

    @Test
    fun `position integrates the new speed and the paper spins and ages`() {
        val p = paper(vy = -1000f)
        val dt = 0.02f
        val vy = -1000f + Confetti.GRAVITY_DP * density * dt
        val vx = 300f * Confetti.DRAG_PER_SECOND.pow(dt)
        Confetti.step(p, dt, density)
        assertEquals(100f + vx * dt, p.x, 0.001f)
        assertEquals(500f + vy * dt, p.y, 0.001f)
        assertEquals(90f * dt, p.angle, 0.001f)
        assertEquals(dt, p.age, 0.0001f)
    }

    @Test
    fun `falling speed is capped so papers flutter`() {
        val p = paper(vy = 0f)
        repeat(200) { Confetti.step(p, 0.016f, density) }
        assertTrue(p.vy <= Confetti.TERMINAL_DP * density + 0.001f)
    }

    @Test
    fun `a paper dies at the end of its life or below the screen, not while rising from it`() {
        assertTrue(Confetti.alive(paper(y = height, vy = -500f), height))
        assertFalse(Confetti.alive(paper(age = 2.4f, life = 2.4f), height))
        assertFalse(Confetti.alive(paper(y = height + 100f, vy = 200f), height))
        assertTrue(Confetti.alive(paper(y = height + 10f, vy = 200f), height))
    }

    @Test
    fun `papers fade out over their last half second`() {
        assertEquals(1f, Confetti.alpha(paper(age = 0f, life = 2.4f)), 0f)
        assertEquals(1f, Confetti.alpha(paper(age = 1.9f, life = 2.4f)), 0.0001f)
        assertEquals(0.5f, Confetti.alpha(paper(age = 2.15f, life = 2.4f)), 0.001f)
        assertEquals(0f, Confetti.alpha(paper(age = 2.4f, life = 2.4f)), 0f)
        assertEquals(0f, Confetti.alpha(paper(age = 3f, life = 2.4f)), 0f)
    }

    @Test
    fun `stepping a burst through its life empties it`() {
        val papers = burst().toMutableList()
        var t = 0f
        while (papers.isNotEmpty() && t < 10f) {
            Confetti.stepAll(papers, 1f / 60f, density, height)
            t += 1f / 60f
        }
        assertTrue(papers.isEmpty())
        assertTrue("about 2.6 s at most, took $t", t <= 2.7f)
    }

    @Test
    fun `stepAll drops only the finished papers`() {
        val papers = mutableListOf(paper(age = 0f), paper(age = 2.39f, life = 2.4f))
        Confetti.stepAll(papers, 0.05f, density, height)
        assertEquals(1, papers.size)
    }
}

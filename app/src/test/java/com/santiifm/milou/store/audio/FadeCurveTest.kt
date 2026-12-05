package com.santiifm.milou.store.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.log10

class FadeCurveTest {
    private fun db(gain: Float) = 20f * log10(gain)

    @Test
    fun `a fade ends exactly where it goes, and starts where it was`() {
        assertEquals(0f, FadeCurve.between(1f, 0f, 1f), 0f)
        assertEquals(1f, FadeCurve.between(0f, 1f, 1f), 0f)
        assertEquals(0f, FadeCurve.between(0f, 1f, 0f), 0f)
        assertEquals(0.3f, FadeCurve.between(0.3f, 0f, 0f), 0f)
        assertEquals("past the end", 1f, FadeCurve.between(0f, 1f, 1.5f), 0f)
    }

    @Test
    fun `it moves in decibels at an even pace`() {
        // From full to silence: the floor is reached at the end, half way is half the floor in dB.
        assertEquals(FadeCurve.FLOOR_DB / 2, db(FadeCurve.between(1f, 0f, 0.5f)), 0.01f)
        assertEquals(FadeCurve.FLOOR_DB / 4, db(FadeCurve.between(1f, 0f, 0.25f)), 0.01f)
        assertEquals(3 * FadeCurve.FLOOR_DB / 4, db(FadeCurve.between(0f, 1f, 0.25f)), 0.01f)
        // Equal steps in time are equal steps in dB, not in amplitude.
        val steps = (0..10).map { db(FadeCurve.between(1f, 0.01f, it / 10f)) }
        steps.zipWithNext { a, b -> assertEquals(-4f, b - a, 0.01f) }
    }

    @Test
    fun `a fade out that cuts into a fade in starts from the level reached`() {
        val reached = FadeCurve.between(0f, 1f, 0.5f) // -20 dB
        assertEquals(-20f, db(reached), 0.01f)
        assertEquals(-30f, db(FadeCurve.between(reached, 0f, 0.5f)), 0.01f)
    }

    @Test
    fun `it only goes one way, and stays within 0 and 1`() {
        var last = -1f
        for (i in 0..100) {
            val g = FadeCurve.between(0f, 1f, i / 100f)
            assertTrue("step $i: $g after $last", g >= last)
            assertTrue(g in 0f..1f)
            last = g
        }
    }

    @Test
    fun `the floor is silence`() {
        assertEquals(0f, FadeCurve.fromDb(FadeCurve.FLOOR_DB), 0f)
        assertEquals(0f, FadeCurve.fromDb(-90f), 0f)
        assertEquals(FadeCurve.FLOOR_DB, FadeCurve.toDb(0f), 0f)
        assertEquals(1f, FadeCurve.fromDb(0f), 0f)
    }

    @Test
    fun `the volume setting is the square of the step, 0 silent and 10 full`() {
        assertEquals(0f, FadeCurve.userGain(0), 0f)
        assertEquals(1f, FadeCurve.userGain(10), 0f)
        assertEquals(0.49f, FadeCurve.userGain(7), 1e-6f)
        assertEquals(-6.2f, db(FadeCurve.userGain(7)), 0.05f)
        assertEquals(-40f, db(FadeCurve.userGain(1)), 0.01f)
        assertEquals("out of range is kept in range", 1f, FadeCurve.userGain(12), 0f)
        assertEquals(0f, FadeCurve.userGain(-1), 0f)
    }
}

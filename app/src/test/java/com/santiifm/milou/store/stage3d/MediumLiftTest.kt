package com.santiifm.milou.store.stage3d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class MediumLiftTest {
    private val disc = MediumLift(60f, 60f, 1.2f, round = true)
    private val card = MediumLift(17f, 16f, 1.6f, round = false)

    @Test fun `flat stays where it lies`() {
        assertEquals(0f, disc.of(Orient.IDENTITY), 0f)
        // Spun in its own plane it still lies flat.
        assertEquals(0f, disc.of(Orient.about(0f, 0f, 1f, 70f)), 1e-4f)
    }

    @Test fun `a tipped disc rises by its radius times the sine`() {
        val r = disc.of(Orient.IDENTITY.turned(30f, 0f))
        assertTrue(r >= 60f * sin(Math.toRadians(30.0)).toFloat())
        assertTrue(r < 60f * 0.5f * 1.1f + 1f)
        // Tipped either way, the same.
        assertEquals(r, disc.of(Orient.IDENTITY.turned(0f, -30f)), 1e-3f)
    }

    @Test fun `edge on, it rises by its whole radius`() {
        assertTrue(disc.of(Orient.IDENTITY.turned(90f, 0f)) >= 60f)
    }

    @Test fun `turned over it lies flat again`() {
        assertEquals(0f, disc.of(Orient.IDENTITY.turned(180f, 0f)), 1e-3f)
    }

    @Test fun `a card rises by the side it tips about`() {
        // About the vertical: its half width; about the horizontal: its half height.
        assertTrue(card.of(Orient.IDENTITY.turned(90f, 0f)) >= 17f)
        assertTrue(card.of(Orient.IDENTITY.turned(0f, 90f)) in 16f..17f)
    }

    @Test fun `no corner of a turned card goes below its seat`() {
        val o = Orient.IDENTITY.turned(37f, 52f).turned(-20f, 11f)
        val lift = card.of(o)
        val m = o.applyTo(Mat4())
        for (sx in listOf(-1f, 1f)) for (sy in listOf(-1f, 1f)) for (sz in listOf(-1f, 1f)) {
            val z = m.apply(sx * 17f, sy * 16f, sz * 0.8f)[2]
            assertTrue("corner at ${z + lift}", z + lift >= -0.8f - 1e-3f)
        }
    }
}

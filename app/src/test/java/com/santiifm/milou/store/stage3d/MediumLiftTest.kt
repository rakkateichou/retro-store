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
    }

    @Test fun `a tipped disc rises by its radius times the sine`() {
        val r = disc.of(Orient.IDENTITY.turned(30f, 0f))
        assertTrue(r >= 60f * sin(Math.toRadians(30.0)).toFloat())
        // Tipped either way, the same.
        assertEquals(r, disc.of(Orient.IDENTITY.turned(0f, -30f)), 1e-3f)
    }

    @Test fun `edge on, it rises by its whole radius`() {
        assertTrue(disc.of(Orient.IDENTITY.turned(90f, 0f)) >= 60f)
    }

    @Test fun `past the ramp it turns about its own centre, risen as high as any turn needs`() {
        val full = disc.of(Orient.IDENTITY.turned(40f, 0f))
        for (o in listOf(Orient.IDENTITY.turned(90f, 0f), Orient.IDENTITY.turned(130f, 25f), Orient.IDENTITY.turned(0f, 200f))) {
            assertEquals(full, disc.of(o), 1e-3f)
        }
        // Small turns rise less, and more as they grow.
        val a = disc.of(Orient.IDENTITY.turned(5f, 0f))
        val b = disc.of(Orient.IDENTITY.turned(15f, 0f))
        assertTrue(a in 0f..b && b < full)
    }

    @Test fun `a nudge of a degree or two barely lifts it`() {
        // The first touch turns it a little; it must not jump out of its seat (or toward the camera).
        val most = 60f
        for (deg in listOf(0.5f, 1f, 2f)) {
            val need = 60f * sin(Math.toRadians(deg.toDouble())).toFloat() + 0.6f
            assertTrue("$deg°: ${disc.of(Orient.IDENTITY.turned(deg, 0f))}", disc.of(Orient.IDENTITY.turned(deg, 0f)) <= need * 1.1f)
            assertTrue(MediumLift.pose(Orient.IDENTITY.turned(deg, 0f), 0f, 0f, 0f, 120f, 60f, 14f) < most * 0.06f)
        }
    }

    @Test fun `no turn ever lets the disc's rim below its seat`() {
        for (deg in 1..180 step 3) for (o in listOf(Orient.IDENTITY.turned(deg.toFloat(), 0f), Orient.IDENTITY.turned(deg * 0.6f, deg * 0.8f))) {
            val lift = disc.of(o)
            val m = o.applyTo(Mat4())
            for (k in 0 until 36) {
                val a = Math.toRadians(k * 10.0)
                for (sz in listOf(-0.6f, 0.6f)) {
                    val z = m.apply(60f * kotlin.math.cos(a).toFloat(), 60f * kotlin.math.sin(a).toFloat(), sz)[2]
                    assertTrue("rim at ${z + lift} ($deg)", z + lift >= -0.6f - 1e-3f)
                }
            }
        }
    }

    @Test fun `a card rises by the side it tips about`() {
        // About the vertical: its half width; about the horizontal: its half height.
        assertTrue(card.of(Orient.IDENTITY.turned(90f, 0f)) >= 17f)
        assertTrue(card.of(Orient.IDENTITY.turned(0f, 90f)) >= 16f)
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

    @Test fun `a whole object turned on its pose rises so no corner goes below where its foot was`() {
        val w = 120f; val h = 60f; val d = 14f
        assertEquals(0f, MediumLift.pose(Orient.IDENTITY, 0f, 35f, 0f, w, h, d), 0f)
        for (o in listOf(Orient.IDENTITY.turned(20f, 40f), Orient.IDENTITY.turned(3f, 2f), Orient.IDENTITY.turned(0f, 12f))) for (ry in listOf(0f, 90f, 200f)) {
            val lift = MediumLift.pose(o, 0f, ry, 0f, w, h, d)
            val m = o.applyTo(Mat4()).rotateY(ry)
            for (sx in listOf(-1f, 1f)) for (sy in listOf(-1f, 1f)) for (sz in listOf(-1f, 1f)) {
                val y = m.apply(sx * w / 2, sy * h / 2, sz * d / 2)[1]
                assertTrue("corner at ${y + lift} (ry $ry)", y + lift >= -h / 2 - 1e-3f)
            }
        }
    }
}

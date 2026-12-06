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

    @Test fun `most is the rise past the ramp, and no turn needs more`() {
        assertEquals(disc.of(Orient.IDENTITY.turned(90f, 0f)), disc.most, 1e-3f)
        assertEquals(card.of(Orient.IDENTITY.turned(60f, 40f)), card.most, 1e-3f)
        for (deg in 1..180 step 7) for (o in listOf(Orient.IDENTITY.turned(deg.toFloat(), 0f), Orient.IDENTITY.turned(deg * 0.6f, deg * 0.8f))) {
            assertTrue(disc.of(o) <= disc.most + 1e-3f)
            assertTrue(card.of(o) <= card.most + 1e-3f)
        }
    }

    @Test fun `a nudge of a degree or two barely lifts it`() {
        // The first touch turns it a little; it must not jump out of its seat (or toward the camera).
        for (deg in listOf(0.5f, 1f, 2f)) {
            val need = 60f * sin(Math.toRadians(deg.toDouble())).toFloat() + 0.6f
            assertTrue("$deg°: ${disc.of(Orient.IDENTITY.turned(deg, 0f))}", disc.of(Orient.IDENTITY.turned(deg, 0f)) <= need * 1.1f)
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

    @Test fun `a turned whole object's shadow is gone wherever a corner comes down to it`() {
        val w = 120f; val h = 60f; val d = 14f
        // Lifted a little off the shelf, as an open cartridge on the page.
        val above = h / 2 + 6f
        assertEquals(1f, MediumLift.shadowLeft(Orient.IDENTITY, 0f, 344f, 0f, w, h, d, above), 0f)
        // A nudge barely fades it.
        assertTrue(MediumLift.shadowLeft(Orient.IDENTITY.turned(1f, 0f), -7f, 344f, 0f, w, h, d, above) > 0.8f)
        fun lowest(m: Mat4): Float {
            var y = Float.MAX_VALUE
            for (sx in listOf(-1f, 1f)) for (sy in listOf(-1f, 1f)) for (sz in listOf(-1f, 1f)) y = minOf(y, m.apply(sx * w / 2, sy * h / 2, sz * d / 2)[1])
            return y
        }
        // (A pose that already reaches the shadow unturned keeps it: there is nothing to fade from.)
        for (ry in listOf(0f, 200f, 344f)) {
            assertTrue("ry $ry clear at rest", lowest(Mat4().rotateX(7f).rotateY(ry)) > -above)
        }
        for (o in listOf(Orient.IDENTITY.turned(20f, 40f), Orient.IDENTITY.turned(3f, 2f), Orient.IDENTITY.turned(0f, 12f), Orient.IDENTITY.turned(90f, 0f), Orient.IDENTITY.turned(45f, 70f))) for (ry in listOf(0f, 200f, 344f)) {
            val left = MediumLift.shadowLeft(o, -7f, ry, 0f, w, h, d, above)
            if (lowest(o.applyTo(Mat4()).rotateX(7f).rotateY(ry)) <= -above + 1e-3f) assertEquals("ry $ry", 0f, left, 0f)
            assertTrue(left in 0f..1f)
        }
    }

    @Test fun `a sent medium's shadow is gone a few dp into its drop, before it could slide under it`() {
        assertEquals(1f, MediumLift.sent(0f), 0f)
        assertTrue(MediumLift.sent(MediumLift.SENT_GONE / 2) in 0.1f..0.9f)
        assertEquals(0f, MediumLift.sent(MediumLift.SENT_GONE), 0f)
        assertEquals(0f, MediumLift.sent(300f), 0f)
    }
}

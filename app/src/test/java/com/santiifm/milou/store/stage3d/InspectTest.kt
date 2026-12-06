package com.santiifm.milou.store.stage3d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max

/**
 * The bottom screen's inspection: the case opens and steps back, its medium out in front at the object's own place,
 * large; a cartridge comes forward itself; a finger's turn ([Orient]) turns it every way and goes back with motion.
 */
class InspectTest {
    private val ms = 1_000_000L
    private val t0 = 10_000 * ms

    private fun rig(f: KitFormat) = CaseRig(f, f.fit(148f, 160f), 2f).also { it.set(ObjLook(), t0 - 5000 * ms) }

    private fun settled(r: CaseRig) = RigPose().also { r.sample(t0 + 5000 * ms, it) }

    private fun near(a: Float, b: Float, what: String) = assertEquals(what, a, b, 1e-3f)

    @Test
    fun `a case opens, steps back, and its medium comes out in front of where the case stood, large and facing front`() {
        for (f in listOf(KitFormats.PS2, KitFormats.PSP, KitFormats.NDS, KitFormats.PS1)) {
            val r = rig(f)
            r.set(ObjLook(ObjState.OPEN, turn = 90f, inspect = true), t0)
            val p = settled(r)
            assertTrue("${f.key}: lid open", p.lid < -100f)
            assertTrue("${f.key}: stepped back", p.tz < -r.h)
            near(0f, p.ry, "${f.key}: facing front whatever the turntable's turn")
            near(0f, p.tx + p.mx, "${f.key}: medium at the object's x")
            near(-r.h * CaseRig.INSPECT_LIFT, p.ty + p.my, "${f.key}: medium over the object's centre")
            assertTrue("${f.key}: medium in front", p.tz + p.mz > 0f)
            near(0f, p.mrx, "${f.key}: no tilt of its own"); near(0f, p.mry, "${f.key}: no turn of its own")
            assertTrue("${f.key}: shown", p.mediumShown)
            near(0f, p.mshOpacity, "${f.key}: no shadow on the far tray floor")
            // Its longer side about 150 dp across, never smaller than it is.
            val k = p.msc * r.mz
            assertEquals(max(1f, CaseRig.INSPECT_DP / (longer(f) * r.px)), k, 1e-3f)
            assertTrue("${f.key}: larger: $k", k > 1f)
        }
    }

    private fun longer(f: KitFormat) = when (f.medium) {
        MediumKind.UMD -> 65f
        MediumKind.CARD -> 35f
        else -> f.discMm
    }

    @Test
    fun `putting it back closes the case onto the turntable's turn`() {
        val r = rig(KitFormats.PS2)
        r.set(ObjLook(ObjState.OPEN, inspect = true), t0)
        r.set(ObjLook(ObjState.SHELF, turn = 0f), t0 + 3000 * ms)
        val p = settled(r)
        near(0f, p.tz, "home"); near(0f, p.lid, "closed"); near(1f / r.mz, p.msc, "medium its size")
        assertFalse(p.mediumShown)
    }

    @Test
    fun `a cartridge comes forward, facing front`() {
        val f = KitFormats.SNES
        val r = rig(f)
        r.set(ObjLook(ObjState.OPEN, turn = 180f, inspect = true), t0)
        val p = settled(r)
        assertTrue(p.tz > 0f)
        near(0f, p.rx, "upright"); near(0f, p.ry, "facing front")
    }

    @Test
    fun `a finger's drag turns the front the way the finger goes`() {
        val front = floatArrayOf(0f, 0f, 1f)
        fun turn(o: Orient) = o.applyTo(Mat4()).apply(front[0], front[1], front[2])
        val right = turn(Orient.IDENTITY.turned(30f, 0f))
        assertTrue("right: ${right.toList()}", right[0] > 0.4f && abs(right[1]) < 1e-5f)
        val down = turn(Orient.IDENTITY.turned(0f, 30f))
        assertTrue("down (y up): ${down.toList()}", down[1] < -0.4f && abs(down[0]) < 1e-5f)
        // Sideways after a tip still turns about the screen's vertical, not the object's own axis.
        val tipped = Orient.IDENTITY.turned(0f, 90f)
        val o = tipped.turned(90f, 0f)
        val top = o.applyTo(Mat4()).apply(0f, 1f, 0f)
        // Tipped 90° down, the top faces the viewer; then turned right, it faces right.
        assertEquals(1f, top[0], 1e-4f); assertEquals(0f, top[1], 1e-4f); assertEquals(0f, top[2], 1e-4f)
    }

    @Test
    fun `the turn goes back to none with motion, the short way, and jumps under the finger`() {
        val tw = OrientTween()
        val o = Orient.IDENTITY.turned(200f, 40f)
        tw.set(o, t0, 0)
        assertEquals(o, tw.value(t0))
        assertFalse(tw.running(t0))
        tw.set(Orient.IDENTITY, t0, 500)
        assertEquals(o, tw.value(t0))
        assertTrue(tw.running(t0 + 250 * ms))
        val mid = tw.value(t0 + 250 * ms)
        assertTrue(mid != o && mid != Orient.IDENTITY)
        assertEquals(Orient.IDENTITY, tw.value(t0 + 500 * ms))
        assertFalse(tw.running(t0 + 500 * ms))
    }

    @Test
    fun `an inspected medium is far enough out of its case that a turn never has to lift it`() {
        // The most a turn lifts a medium: half its diagonal (a medium no longer than INSPECT_DP shown), plus the margin.
        for (f in KitFormats.CASES.filter { it.medium != MediumKind.NONE }) {
            val r = rig(f)
            r.set(ObjLook(ObjState.OPEN, inspect = true), t0)
            val p = settled(r)
            val room = p.mz - r.medRest()[2]
            assertTrue("${f.key}: room $room", room > CaseRig.INSPECT_DP * 0.75f)
        }
    }
}

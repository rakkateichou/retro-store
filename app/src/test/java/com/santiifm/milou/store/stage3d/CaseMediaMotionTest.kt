package com.santiifm.milou.store.stage3d

import com.santiifm.milou.store.stage3d.kit.CaseGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What an open shows and when (d-kit.css `--vI`, `--vM`: the inside from the open until the close has ended; the
 * medium once the lid has started to swing until the close has put it back), the lifted medium's shadow on the floor
 * (d-kit.js `apply()`), and where each medium lifts to (d-kit.js `target()`), at the mockup's timings.
 */
class CaseMediaMotionTest {
    private val ms = 1_000_000L
    private val t0 = 10_000 * ms

    private fun rig(f: KitFormat, state: ObjState = ObjState.FOCUS, mz: Float = 1f) =
        CaseRig(f, f.fit(150f, 136f), mz).also { it.set(ObjLook(state), t0 - 5000 * ms) }

    private fun pose(r: CaseRig, at: Long) = RigPose().also { r.sample(at, it) }

    @Test
    fun `opening the box lifts the loose floppy off the manual before rotation`() {
        for (zoom in listOf(1f, 2f)) {
            val r = rig(KitFormats.PC_FLOPPY, mz = zoom)
            val geo = CaseGeometry(r.format, r.px, zoom)
            val inside = geo.interior()
            val points = inside.positions()
            val cover = inside.indices(CaseGeometry.G_BOOKLET)
            val manualZ = cover.map { points[3 * it + 2] }.distinct().single()
            val card = CardKind.FLOPPY
            val seat = r.medRest()
            // Even the widest disk corners lie within the narrowest margins of the slightly angled cover.
            val x = cover.map { points[3 * it] }.distinct().sorted()
            val y = cover.map { points[3 * it + 1] }.distinct().sorted()
            assertTrue(seat[0] - card.w * r.px / 2 > x[1] && seat[0] + card.w * r.px / 2 < x[2])
            assertTrue(-seat[1] - card.h * r.px / 2 > y[1] && -seat[1] + card.h * r.px / 2 < y[2])
            val back = com.santiifm.milou.store.stage3d.kit.FloppyHardware.mesh(geo.mpx, geo.cardThickness()).boundsMin()[2]
            val gap = (seat[2] + back / zoom - manualZ) / r.px
            assertTrue("metal hub rests on the paper: $gap mm", gap in 0f..0.1f)
            val resting = pose(r, t0 - 3000 * ms)
            assertEquals(seat[2], resting.mz, .001f)
            assertEquals(0f, resting.mediumTurn, 0f)
            val open = ObjLook(ObjState.OPEN, turnable = true, zoom = zoom)
            r.set(open, t0 - 2000 * ms)
            val lifted = pose(r, t0 - 1000 * ms)
            assertTrue(lifted.mediumShown && lifted.mz > r.d / 2)
            assertTrue("floppy floats near the middle of the opened box", lifted.my in -r.h * 0.1f..0f)
            assertEquals(1f, lifted.mediumTurn, 0.001f)
            r.set(ObjLook(ObjState.FOCUS), t0 - 900 * ms)

            for ((at, state) in listOf(0 to open, 350 to ObjLook(ObjState.FOCUS), 430 to open, 1500 to ObjLook(ObjState.FOCUS))) {
                val start = t0 + at * ms
                r.set(state, start)
                val until = when (at) { 0 -> 350; 350 -> 80; else -> 1000 }
                for (dt in 0 until until step 5) {
                    val p = pose(r, start + dt * ms)
                    val travel = (p.mz - seat[2]) / (lifted.mz - seat[2])
                    assertEquals("floppy X at ${at + dt} ms", seat[0] + (lifted.mx - seat[0]) * travel, p.mx, .001f)
                    assertEquals("floppy Y at ${at + dt} ms", seat[1] + (lifted.my - seat[1]) * travel, p.my, .001f)
                    if (p.mediumTurn == 0f) {
                        assertEquals(0f, p.mrx, 0f)
                        assertEquals(0f, p.mry, 0f)
                    } else {
                        val radius = kotlin.math.hypot(card.w / 2, card.h / 2) * geo.mpx + geo.cardThickness()
                        assertTrue(p.mz - radius * p.msc >= r.d / 2)
                    }
                }
                if (at == 430) assertEquals(1f, pose(r, start + 1000 * ms).mediumTurn, .001f)
            }
        }
    }

    @Test
    fun `the inside shows from the open, the medium once the lid swings`() {
        val r = rig(KitFormats.PS2)
        assertFalse(pose(r, t0).interior)
        assertFalse(pose(r, t0).mediumShown)
        r.set(ObjLook(ObjState.OPEN), t0)
        assertTrue(pose(r, t0).interior)
        // dL + 0.2 tL = 110 + 86 ms.
        assertFalse(pose(r, t0 + 195 * ms).mediumShown)
        assertTrue(pose(r, t0 + 197 * ms).mediumShown)
        assertTrue("still moving until the medium shows", r.sample(t0 + 150 * ms, RigPose()))
    }

    @Test
    fun `on the page the disc comes out as far as any turn needs as the case opens, so a turn only turns it`() {
        // As GameObject3d builds a PS2 case's disc (built twice as large, as the page's objects are).
        val mz = 2f
        val r = rig(KitFormats.PS2, mz = mz)
        val px = r.px * mz
        val lift = MediumLift(KitFormats.PS2.discMm * px / 2, KitFormats.PS2.discMm * px / 2, 1.2f * px, round = true)
        r.turnLift = lift.most
        val seat = r.medRest()[2]
        // GameObject3d's rise for a turn: what the turn needs beyond the room the medium has over its seat.
        fun rise(p: RigPose, o: Orient) = maxOf(0f, lift.of(o) * p.msc - (p.mz - seat))
        val turns = listOf(Orient.IDENTITY.turned(10f, 0f), Orient.IDENTITY.turned(45f, 0f), Orient.IDENTITY.turned(90f, 0f),
            Orient.IDENTITY.turned(30f, 60f), Orient.IDENTITY.turned(0f, 180f))

        r.set(ObjLook(ObjState.OPEN, turnable = true), t0)
        val open = pose(r, t0 + 2000 * ms)
        for (o in turns) assertEquals("$o", 0f, rise(open, o), 1e-3f)

        // Elsewhere (a download opening a case on the shelf) it lies where it did, and a turn would lift it.
        val shelf = rig(KitFormats.PS2, mz = mz).also { it.turnLift = lift.most }
        shelf.set(ObjLook(ObjState.OPEN), t0)
        val lying = pose(shelf, t0 + 2000 * ms)
        assertTrue(lying.mz < open.mz)
        assertTrue(rise(lying, Orient.IDENTITY.turned(90f, 0f)) > 0f)
    }

    @Test
    fun `a downloading disc lifts clear of the tray before it tilts or travels across the rim`() {
        for (f in listOf(KitFormats.PS1, KitFormats.PS2, KitFormats.GC)) {
            val r = rig(f)
            val geo = CaseGeometry(f, r.px)
            val ring = geo.rings()!!
            val rest = r.medRest()
            val open = ObjLook(ObjState.OPEN, progress = 0.11f)
            r.set(open, t0)
            for (msInto in 0L..2000L step 5) {
                val now = t0 + msInto * ms
                if (msInto == 800L) r.set(ObjLook(ObjState.SHELF), now)
                if (msInto == 915L) r.set(open, now)
                val p = pose(r, now)
                if (!p.ringClearsTray) {
                    assertEquals(rest[0], p.mx, 1e-4f)
                    assertEquals(rest[1], p.my, 1e-4f)
                    assertEquals(0f, p.mrx, 0f)
                    assertEquals(0f, p.mry, 0f)
                } else {
                    val rot = Mat4().rotateY(p.mry).rotateX(-p.mrx).m
                    val back = maxOf(-ring.backAt.z, geo.discThickness() / 2)
                    val dip = ring.back * kotlin.math.hypot(rot[2], rot[6]) + back * kotlin.math.abs(rot[10])
                    assertTrue("${f.key} at $msInto ms", p.mz - dip * p.msc > r.d / 2)
                }
            }
            val lifted = pose(r, t0 + 2000 * ms)
            assertTrue(lifted.ringClearsTray && lifted.my < 0 && lifted.mry > 0)
            if (f == KitFormats.PS1) assertEquals(r.h * 0.3f, -lifted.my, 1e-3f)
        }
    }

    @Test
    fun `a close hides the medium once it is back and the inside once the close has ended`() {
        val r = rig(KitFormats.PS2)
        r.set(ObjLook(ObjState.OPEN), t0)
        val c = t0 + 2000 * ms
        r.set(ObjLook(ObjState.FOCUS), c)
        assertEquals(Timing.CLOSE, r.lastTiming)
        // dM + tM + dL = 0 + 260 + 60; all = 500.
        assertTrue(pose(r, c + 319 * ms).mediumShown)
        assertFalse(pose(r, c + 321 * ms).mediumShown)
        assertTrue(pose(r, c + 499 * ms).interior)
        val end = RigPose()
        assertFalse(r.sample(c + 501 * ms, end))
        assertFalse(end.interior)
    }

    @Test
    fun `an open that interrupts a close keeps the medium drawn`() {
        val r = rig(KitFormats.PS2)
        r.set(ObjLook(ObjState.OPEN), t0)
        val c = t0 + 2000 * ms
        r.set(ObjLook(ObjState.FOCUS), c)
        r.set(ObjLook(ObjState.OPEN), c + 100 * ms)
        for (t in 100L..400L step 20) assertTrue("at $t ms", pose(r, c + t * ms).mediumShown)
        // An open after the close has ended starts hidden again.
        r.set(ObjLook(ObjState.FOCUS), c + 3000 * ms)
        r.set(ObjLook(ObjState.OPEN), c + 4000 * ms)
        assertFalse(pose(r, c + 4000 * ms + 50 * ms).mediumShown)
    }

    @Test
    fun `instant changes show and hide at once`() {
        val r = rig(KitFormats.PS2)
        r.set(ObjLook(ObjState.OPEN), t0, instant = true)
        val p = pose(r, t0)
        assertTrue(p.interior)
        r.set(ObjLook(ObjState.FOCUS), t0 + ms, instant = true)
        val q = pose(r, t0 + ms)
        assertFalse(q.interior)
        assertFalse(q.mediumShown)
    }

    @Test
    fun `the lifted medium casts its shadow away from the light, fainter the higher it is`() {
        val r = rig(KitFormats.PS2)
        r.set(ObjLook(ObjState.OPEN), t0)
        val p = pose(r, t0 + 2000 * ms)
        val hgt = p.mz + r.d / 2 - 0.7f
        assertTrue(hgt > r.d * 0.9f)
        assertEquals(p.mx + hgt * 0.3f / 0.55f * 0.45f, p.mshX, 1e-3f)
        assertEquals(p.my + hgt * 0.78f / 0.55f * 0.45f, p.mshY, 1e-3f)
        assertEquals(1f + hgt / 260f, p.mshScale, 1e-4f)
        assertEquals((0.62f - hgt / 320f).coerceIn(0.22f, 0.55f), p.mshOpacity, 1e-4f)
        // Back in the case: no shadow.
        r.set(ObjLook(ObjState.FOCUS), t0 + 3000 * ms)
        assertEquals(0f, pose(r, t0 + 5000 * ms).mshOpacity, 0f)
        // It moves with the medium's timing: nothing before dM.
        val s = rig(KitFormats.PS2)
        s.set(ObjLook(ObjState.OPEN), t0)
        assertEquals(0f, pose(s, t0 + 290 * ms).mshOpacity, 0f)
        assertTrue(pose(s, t0 + 400 * ms).mshOpacity > 0f)
    }

    @Test
    fun `each medium lifts to its own place`() {
        // A CD in a jewel case rises rather than out to the side.
        val j = rig(KitFormats.PS1)
        j.set(ObjLook(ObjState.OPEN), t0)
        val jp = pose(j, t0 + 2000 * ms)
        assertEquals(j.w * 0.07f, jp.mx, 1e-3f)
        assertEquals(-j.h * 0.3f, jp.my, 1e-3f)
        // The UMD turns its window to the viewer while it downloads, its label otherwise.
        val u = rig(KitFormats.PSP)
        u.set(ObjLook(ObjState.OPEN, progress = 0.3f), t0)
        assertEquals(196f, pose(u, t0 + 2000 * ms).mry, 1e-3f)
        u.set(ObjLook(ObjState.OPEN), t0 + 3000 * ms)
        assertEquals(16f, pose(u, t0 + 5000 * ms).mry, 1e-3f)
        // A card comes well forward; zoomed (a page), twice the size and higher.
        val c = rig(KitFormats.NDS)
        c.set(ObjLook(ObjState.OPEN), t0)
        val cp = pose(c, t0 + 2000 * ms)
        assertEquals(c.d / 2 + c.h * 0.55f, cp.mz, 1e-3f)
        assertEquals(1f, cp.msc, 1e-4f)
        val z = rig(KitFormats.VITA, mz = 2f)
        z.set(ObjLook(ObjState.OPEN, zoom = 1f), t0)
        val zp = pose(z, t0 + 2000 * ms)
        assertEquals(z.d / 2 + z.h * 0.4f, zp.mz, 1e-3f)
        assertEquals("built twice as large, shown at 2 x zoom", 1f, zp.msc, 1e-4f)
        assertEquals("its shadow as large as the shown medium", 2f * (1f + (zp.mz + z.d / 2 - 0.7f) / 260f), zp.mshScale, 1e-3f)
    }

    @Test
    fun `the media rest where d-kit puts them`() {
        val px = 1.2f
        val d = KitFormats.PSP.d * px
        assertEquals(-d / 2 + 0.7f + 4.2f / 2 * px, CaseRig(KitFormats.PSP, px).medRest()[2], 1e-4f)
        val n = CaseRig(KitFormats.NDS, px)
        assertEquals(n.w * 0.2f, n.medRest()[0], 1e-4f)
        assertEquals(-n.h * 0.14f, n.medRest()[1], 1e-4f)
        assertEquals(7f * px, CaseRig(KitFormats.DC, px).medRest()[0], 1e-4f)
    }
}

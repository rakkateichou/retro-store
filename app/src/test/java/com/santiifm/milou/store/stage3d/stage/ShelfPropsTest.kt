package com.santiifm.milou.store.stage3d.stage

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The shelves' props: where they go (the same every time, never two kinds in a row twice), and that each draws. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShelfPropsTest {
    @Test
    fun `a shelf's props follow the same games every time, apart, one at its end`() {
        val a = ShelfProps.after("console:psp", 30)
        assertEquals(a, ShelfProps.after("console:psp", 30))
        assertTrue(a.first() in 2..4)
        assertEquals(29, a.last())
        a.zipWithNext().forEach { (x, y) -> assertTrue("$x then $y", y - x >= 5) }
        assertTrue(ShelfProps.after("short", ShelfProps.MIN_END - 1).isEmpty())
        assertEquals(listOf(3), ShelfProps.after("four", 4).filter { it == 3 })
    }

    @Test
    fun `every kind comes once before any comes again, in each shelf's own order`() {
        val n = PropKind.entries.size
        val kinds = (0 until n).map { ShelfProps.kind("discover", it).first }
        assertEquals(PropKind.entries.toSet(), kinds.toSet())
        val other = (0 until n).map { ShelfProps.kind("genre:Racing", it).first }
        assertTrue(kinds != other)
    }

    @Test
    fun `an empty bay's props stand apart along it`() {
        val ps = ShelfProps.pad(0, 833f)
        assertTrue(ps.size in 3..4)
        ps.zipWithNext().forEach { (l, r) -> assertTrue(l.x + l.w <= r.x) }
        assertTrue(ps.first().x >= 0f && ps.last().x + ps.last().w <= 833f)
    }

    @Test
    fun `every prop draws at its size, its foot at the bottom, and a sheet of them is written for a look`() {
        val scale = 2.3f
        val sheet = Bitmap.createBitmap(1900, 2 * 210 * ShelfProps.VARIANTS / 2 + 40, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        c.drawColor(0xFF2A1E16.toInt())
        var x = 10f
        var y = 10f
        for (v in 0 until ShelfProps.VARIANTS) {
            for (k in PropKind.entries) {
                val b = PropArt.draw(k, v, scale)
                assertEquals(kotlin.math.ceil(k.w * scale).toInt(), b.width)
                assertEquals(kotlin.math.ceil(k.h * scale).toInt(), b.height)
                // Something is drawn in its bottom tenth (it stands on the plank).
                var foot = false
                for (yy in (b.height * 0.9f).toInt() until b.height) for (xx in 0 until b.width) if (Color.alpha(b.getPixel(xx, yy)) > 100) foot = true
                assertTrue("$k $v has a foot", foot)
                if (x + b.width > sheet.width - 10) { x = 10f; y += 210f }
                if (y + b.height < sheet.height) c.drawBitmap(b, x, y + 200f - b.height, null)
                x += b.width + 14f
            }
        }
        File("build/props-preview").mkdirs()
        File("build/props-preview/sheet.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

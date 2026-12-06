package com.santiifm.milou.store.stage3d.stage

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import com.santiifm.milou.store.stage.SceneLayout.BAY
import com.santiifm.milou.store.stage.SceneLayout.LINE
import com.santiifm.milou.store.stage.SceneLayout.LIP
import com.santiifm.milou.store.stage.SceneLayout.PX
import com.santiifm.milou.store.stage.SceneLayout.TUP
import com.santiifm.milou.store.stage.SceneLayout.W
import com.santiifm.milou.store.stage3d.Tones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.ceil

/**
 * What hangs round the shelves: posters on the wall clear of the shelf's title and of the shelf above, keychains on
 * the plank clear of the next shelf's title, the same for a shelf every time, and that each draws.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WallDecorTest {
    private fun ids(n: Int) = List(n) { "game$it" }
    private val keys = listOf("featured", "discover", "console:psp", "genre:Racing", "genre:Puzzle", "recent", "console:snes", "console:gc")

    @Test
    fun `a shelf is dressed the same every time, and shelves differently`() {
        assertEquals(WallDecor.posters("console:psp", 160f, ids(30)), WallDecor.posters("console:psp", 160f, ids(30)))
        assertEquals(WallDecor.keychains("console:psp"), WallDecor.keychains("console:psp"))
        assertTrue(keys.map { WallDecor.posters(it, 160f, ids(30)).map { p -> p.cx } }.toSet().size > keys.size / 2)
        assertTrue(keys.map { WallDecor.keychains(it).map { k -> k.kind } }.toSet().size > keys.size / 2)
    }

    @Test
    fun `posters hang right of the title, under the shelf above, apart, on the screen`() {
        for (key in keys) for (title in listOf("Featured", "Because you played Dante's Inferno", "Racing")) {
            val end = WallDecor.titleEnd(title, 24)
            val ps = WallDecor.posters(key, end, ids(30))
            for (p in ps) {
                assertTrue("$key: clear of the title", p.cx - p.w / 2 - WallDecor.SLACK >= end + WallDecor.TITLE_ROOM - 0.01f)
                assertTrue("$key: on the screen", p.cx + p.w / 2 <= W)
                // The shelf above: its plank's lip and its caption end about 181 dp over this line.
                assertTrue("$key: under the shelf above", p.top >= -(BAY - LIP - 7f - 20f) + 2f)
                assertTrue("$key: its top shows over the tallest games", p.top < -LINE + 10f)
                assertTrue(p.picks.isNotEmpty() && p.picks.all { it in 0 until 30 } && p.picks.toSet().size == p.picks.size)
            }
            ps.zipWithNext().forEach { (l, r) -> assertTrue("$key: apart", l.cx + l.w / 2 < r.cx - r.w / 2) }
            assertTrue(ps.size in 1..2)
        }
    }

    @Test
    fun `a shelf with one game has one poster, an empty one none, and a title across the wall leaves no room`() {
        for (key in keys) assertTrue(WallDecor.posters(key, 160f, ids(1)).size <= 1)
        assertTrue(WallDecor.posters("featured", 160f, ids(0)).isEmpty())
        assertTrue(WallDecor.posters("featured", WallDecor.titleEnd("x".repeat(66), 120), ids(30)).isEmpty())
    }

    @Test
    fun `a poster tries the same games however the shelf fills, and no two posters the same game`() {
        for (key in keys) {
            val before = WallDecor.posters(key, 160f, ids(30))
            val games = ids(30)
            val more = listOf("new1", "new2") + games.take(15) + listOf("new3") + games.drop(15)
            val after = WallDecor.posters(key, 160f, more)
            assertEquals(before.size, after.size)
            before.zip(after).forEachIndexed { i, (b, a) ->
                val was = b.picks.map { games[it] }
                val now = a.picks.map { more[it] }
                // Three new games can push three out of the first poster's, and those can go to the next one.
                assertTrue("$key: its games stay", now.count { it in was } >= was.size - 3 * (i + 1))
                assertEquals("$key: a poster tries its first games first", was.first(), now.first { it in was })
            }
            val all = before.flatMap { it.picks }
            assertEquals(all.size, all.toSet().size)
            assertTrue(before.all { it.picks.size <= WallDecor.PICKS })
        }
    }

    @Test
    fun `an empty bay has three larger posters across it`() {
        for (k in 0..2) {
            val ps = WallDecor.padPosters(k, ids(40))
            assertEquals(3, ps.size)
            ps.zipWithNext().forEach { (l, r) -> assertTrue(l.cx + l.w / 2 < r.cx - r.w / 2) }
            assertTrue(ps.first().cx - ps.first().w / 2 >= PX && ps.last().cx + ps.last().w / 2 <= W - PX)
            // Under the caption and the keychains of the shelf above (one bay up), and over this plank.
            val above = -BAY + maxOf(LIP + 7f + 20f, WallDecor.KEY_TOP + WallDecor.KEY_BASE + WallDecor.KEY_DROP_MAX)
            assertTrue(ps.all { it.w >= WallDecor.PAD_W && it.top >= above + 2f && it.top + it.h < 0f })
        }
        assertTrue(WallDecor.padPosters(0, ids(0)).isEmpty())
    }

    @Test
    fun `keychains hang apart along the plank, clear of the next shelf's title`() {
        for (key in keys) {
            val ks = WallDecor.keychains(key)
            assertTrue(ks.size in 2..3)
            ks.zipWithNext().forEach { (l, r) -> assertTrue(r.x - l.x > WallDecor.KEY_W) }
            assertTrue(ks.all { it.x - WallDecor.KEY_W / 2 >= PX && it.x + WallDecor.KEY_W / 2 <= W - PX })
            // The next shelf's title is BAY - LINE - TUP under this line.
            assertTrue(ks.all { WallDecor.KEY_TOP + it.h <= BAY - LINE - TUP })
        }
    }

    @Test
    fun `a keychain under the caption gives way, one beside it doesn't`() {
        val k = Keychain("k", CharmKind.STAR, 0, 300f, 4f)
        assertFalse(WallDecor.clear(k, 250f, 420f))
        assertFalse("its edge under the caption's", WallDecor.clear(k, 310f, 500f))
        assertTrue(WallDecor.clear(k, 330f, 500f))
        assertTrue(WallDecor.clear(k, 40f, 270f))
        assertNotEquals(0f, WallDecor.captionWidth("Dante's Inferno", "PSP · 1.2 GB"))
    }

    @Test
    fun `a poster's paper takes its picture's shape, about as large, within bounds`() {
        val w = 80f
        val h = 112f
        assertEquals(w to h, WallDecor.paper(w, h, w / h).let { (a, b) -> Math.round(a).toFloat() to Math.round(b).toFloat() })
        val (nw, nh) = WallDecor.paper(w, h, 0.4f)
        assertTrue("a narrow ad: a narrower, taller sheet ($nw x $nh)", nw < w && nh > h)
        assertTrue("much nearer its shape than the planned sheet", kotlin.math.abs(nw / nh - 0.4f) < kotlin.math.abs(w / h - 0.4f) / 3)
        val (sw, sh) = WallDecor.paper(w, h, 1.5f)
        assertTrue("a spread: wider and shorter ($sw x $sh)", sw > w && sh < h)
        val (xw, xh) = WallDecor.paper(w, h, 6f)
        assertEquals(w * WallDecor.PAPER_W.endInclusive, xw, 0.01f)
        assertEquals(h * WallDecor.PAPER_H.start, xh, 0.01f)
        assertEquals(w to h, WallDecor.paper(w, h, 0f))
        assertEquals(w to h, WallDecor.paper(w, h, Float.NaN))
    }

    @Test
    fun `a narrow flyer fills its paper instead of standing in blank paper`() {
        val scale = 2f
        val pic = Bitmap.createBitmap(160, 420, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF2040C0.toInt()) }
        val tones = Tones.of("ps2/1", "Shadow of the Colossus")
        fun blank(pw: Float, ph: Float): Float {
            val b = WallArt.poster(pic, null, "Shadow of the Colossus", tones, pw, ph, 0f, 1, scale)
            val y = ((WallArt.MARGIN + ph / 2) * scale).toInt()
            val xs = ((WallArt.MARGIN + 3f) * scale).toInt() until ((WallArt.MARGIN + pw - 3f) * scale).toInt()
            return xs.count { x -> b.getPixel(x, y).let { Color.blue(it) < Color.red(it) + 30 } }.toFloat() / xs.count()
        }
        val planned = blank(80f, 112f)
        val (pw, ph) = WallDecor.paper(80f, 112f, 160f / 420f)
        val fitted = blank(pw, ph)
        assertTrue("the planned sheet was mostly blank across: $planned", planned > 0.3f)
        assertTrue("its own sheet is the flyer across: $fitted", fitted < 0.05f)
    }

    @Test
    fun `posters and keychains draw at their size, and a sheet of them is written for a look`() {
        val scale = 2.3f
        val tones = Tones.of("psp/1", "Dante's Inferno")
        val tall = picture(300, 420, 0xFF8A2A2A.toInt(), 0xFF2A2A8A.toInt())
        val wide = picture(520, 360, 0xFF2A7A3A.toInt(), 0xFFE0C040.toInt())
        val box = picture(260, 300, 0xFF203A70.toInt(), 0xFFC0D0F0.toInt())
        val sheet = Bitmap.createBitmap(2860, 1060, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        c.drawColor(0xFF140E09.toInt())
        var x = 10f
        for (v in 0 until WallDecor.VARIANTS) {
            val cases = listOf(tall to null, wide to null, null to box, null to null)
            cases.forEachIndexed { i, (pic, art) ->
                val tilt = (v - 2.5f) * 1.1f
                val b = WallArt.poster(pic, art, "Dante's Inferno: Divine Edition", tones, 80f, 112f, tilt, v, scale)
                val a = kotlin.math.abs(tilt) * Math.PI.toFloat() / 180f
                assertEquals(ceil((80f * kotlin.math.cos(a) + 112f * kotlin.math.sin(a) + 2 * WallArt.MARGIN) * scale).toInt(), b.width)
                assertTrue("something drawn in the middle", Color.alpha(b.getPixel(b.width / 2, b.height / 2)) > 200)
                c.drawBitmap(b, x + (i % 2) * 230f, 10f + (i / 2) * 290f, null)
            }
            x += 470f
        }
        x = 10f
        for (v in 0 until WallDecor.VARIANTS) for (k in CharmKind.entries) {
            val drop = WallDecor.KEY_DROP_MIN + v
            val b = WallArt.keychain(k, v, drop, scale)
            assertEquals(ceil(WallDecor.KEY_W * scale).toInt(), b.width)
            assertEquals(ceil((WallDecor.KEY_BASE + drop) * scale).toInt(), b.height)
            var bottom = false
            for (yy in (b.height * 0.75f).toInt() until b.height) for (xx in 0 until b.width) if (Color.alpha(b.getPixel(xx, yy)) > 100) bottom = true
            assertTrue("$k $v: its charm hangs at the bottom", bottom)
            if (x + b.width > sheet.width - 10) x = 10f
            c.drawBitmap(b, x, 600f + v * 75f, null)
            x += b.width + 12f
        }
        File("build/wall-preview").mkdirs()
        File("build/wall-preview/sheet.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun picture(w: Int, h: Int, a: Int, b: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), a, b, Shader.TileMode.CLAMP) })
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = h / 9f; isFakeBoldText = true }
        c.drawText("GAME", w * 0.12f, h * 0.22f, p)
        c.drawCircle(w * 0.5f, h * 0.58f, w * 0.22f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFE070.toInt() })
        return bmp
    }
}

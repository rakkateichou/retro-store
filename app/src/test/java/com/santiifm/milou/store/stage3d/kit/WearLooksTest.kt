package com.santiifm.milou.store.stage3d.kit

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.santiifm.milou.store.stage3d.KitFormat
import com.santiifm.milou.store.stage3d.KitFormats
import com.santiifm.milou.store.stage3d.ObjectPrints
import com.santiifm.milou.store.stage3d.PrintKind
import com.santiifm.milou.store.stage3d.Tones
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * A used game's wear has to show: on a label the size a shelf draws it, a fair share of it changes for a game
 * half worn, and most games are worn.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WearLooksTest {
    private val half = Wear.Spec(1, null, 0.5f, null, 0)

    private fun lum(c: Int) = 0.2126f * Color.red(c) + 0.7152f * Color.green(c) + 0.0722f * Color.blue(c)

    private fun solid(w: Int, h: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF4A5E7C.toInt()) }

    /** The share of pixels [b] changed by a visible step from [a]. */
    private fun changed(a: Bitmap, b: Bitmap, by: Float = 24f): Float {
        val pa = IntArray(a.width * a.height).also { a.getPixels(it, 0, a.width, 0, 0, a.width, a.height) }
        val pb = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        return pa.indices.count { abs(lum(pa[it]) - lum(pb[it])) >= by } / pa.size.toFloat()
    }

    @Test
    fun `a half-worn cartridge label shows its wear at a shelf's size`() {
        // A cartridge label about 60 x 40 mm at 2 px per mm.
        val clean = solid(120, 80)
        val worn = clean.copy(Bitmap.Config.ARGB_8888, true)
        Wear.rect(worn, half, 2f)
        val share = changed(clean, worn)
        assertTrue("$share of the label changed", share >= LABEL_SHARE)
    }

    @Test
    fun `a half-worn disc label shows its wear`() {
        val clean = solid(240, 240)
        val worn = clean.copy(Bitmap.Config.ARGB_8888, true)
        Wear.round(worn, half, 120f, 120f, 120f, 42f, 2f)
        val share = changed(clean, worn)
        assertTrue("$share of the label changed", share >= DISC_SHARE)
    }

    @Test
    fun `most games are worn`() {
        val worn = (1..400).count { Wear.of("Game number $it").scuff > 0f } / 400f
        assertTrue("$worn of games worn", worn >= 0.83f)
    }

    @Test
    fun `about the chosen share of case fronts carry each sticker, and a price sticker asks the receipt's price`() {
        val specs = (1..1000).map { Wear.of("Game number $it") }
        for ((kind, chance) in listOf(Wear.Sticker.PRICE to Wear.PRICE_CHANCE, Wear.Sticker.USED to Wear.USED_CHANCE, Wear.Sticker.RESIDUE to Wear.RESIDUE_CHANCE)) {
            val share = specs.count { it.sticker == kind } / 1000f
            assertTrue("$kind on $share of fronts", share in chance - 0.05f..chance + 0.05f)
        }
        assertEquals(setOf(0, 1, 2, 3), specs.map { it.corner }.toSet())
        assertEquals(9 + 5, Wear.Spec(1, null, 0f, null, 26).dollars)
    }

    @Test
    fun `a sticker goes on its corner of a case's front, and a half-worn front shows its wear`() {
        // A keep case's front, 135 x 190 mm at 2 px per mm.
        val clean = solid(270, 380)
        val stuck = clean.copy(Bitmap.Config.ARGB_8888, true)
        Wear.cover(stuck, Wear.Spec(1, null, 0f, null, 0, Wear.Sticker.PRICE, corner = 1), 2f)
        // Bottom right: its quarter changed, the others not.
        fun quarter(b: Bitmap, qx: Int, qy: Int) = Bitmap.createBitmap(b, qx * 135, qy * 190, 135, 190)
        assertTrue(changed(quarter(clean, 1, 1), quarter(stuck, 1, 1)) > 0.04f)
        assertEquals(0f, changed(quarter(clean, 0, 0), quarter(stuck, 0, 0)))
        assertEquals(0f, changed(quarter(clean, 0, 1), quarter(stuck, 0, 1)))
        // Nothing for a game as new.
        val asNew = clean.copy(Bitmap.Config.ARGB_8888, true)
        Wear.cover(asNew, Wear.Spec(1, null, 0f, null, 0), 2f)
        assertEquals(0f, changed(clean, asNew))
        val worn = clean.copy(Bitmap.Config.ARGB_8888, true)
        Wear.cover(worn, half, 2f)
        val share = changed(clean, worn)
        assertTrue("$share of the front changed", share >= COVER_SHARE)
    }

    @Test
    fun `a well-worn spine is faded by the sun`() {
        val clean = solid(28, 380)
        val worn = clean.copy(Bitmap.Config.ARGB_8888, true)
        Wear.spine(worn, Wear.Spec(1, null, 0.9f, null, 0), 2f)
        val px = IntArray(28 * 380).also { worn.getPixels(it, 0, 28, 0, 0, 28, 380) }
        assertTrue(px.map { lum(it) }.average() > lum(clean.getPixel(0, 0)) + 8)
    }

    @Test
    fun `a disc's data side is scratched in shared steps, more at each`() {
        val ids = (1..300).map { "g$it" }
        val levels = ids.groupBy { Wear.dataWear(it) }
        assertEquals((0..Wear.DATA_WEARS).toSet(), levels.keys)
        assertTrue(levels.getValue(0).size / 300f in Wear.DATA_CLEAN_CHANCE - 0.08f..Wear.DATA_CLEAN_CHANCE + 0.08f)
        for ((level, games) in levels) {
            val keys = games.map { g -> ObjectPrints.keys(g, KitFormats.PS2, 1, full = true).first { it.kind == PrintKind.DATA } }
            assertEquals("one print per step", 1, keys.toSet().size)
            assertEquals(level, ObjectPrints.dataWear(keys[0]))
        }
        val clean = solid(240, 240)
        var last = 0f
        for (level in 1..Wear.DATA_WEARS) {
            val worn = clean.copy(Bitmap.Config.ARGB_8888, true)
            Wear.data(worn, level, 120f, 43f, 2f)
            val share = changed(clean, worn)
            assertTrue("step $level: $share", share > last && share >= 0.008f)
            last = share
        }
    }

    @Test
    fun `a sheet of worn prints for a look`() {
        val titles = (1..400).map { "Game number $it" }
        fun pick(f: (Wear.Spec) -> Boolean) = titles.first { f(Wear.of(it)) }
        val picks = listOf(
            pick { it.sticker == Wear.Sticker.PRICE && it.scuff > 0.5f },
            pick { it.sticker == Wear.Sticker.USED },
            pick { it.sticker == Wear.Sticker.RESIDUE },
            pick { it.sticker == null && it.scuff > 0.85f },
            pick { it.sticker == null && it.scuff in 0.3f..0.5f },
            pick { it.scuff == 0f && it.sticker == null },
        )
        val sheet = Bitmap.createBitmap(2000, 1500, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        c.drawColor(0xFF26262C.toInt())
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        fun put(b: Bitmap, x: Float, y: Float, h: Float): Float {
            val w = b.width * h / b.height
            c.drawBitmap(b, null, RectF(x, y, x + w, y + h), paint)
            return x + w + 14f
        }
        fun prints(f: KitFormat, t: String, px: Float, tier: Int) = ObjectPrints.draw(
            ObjectPrints.keys(t, f, tier, full = true), null, t, f, Tones.of("${f.key.lowercase()}-3", t), f.w * px, f.h * px, f.d * px, px)
        // The page's size, then a shelf's (drawn at its own pixels, and blown up).
        var x = 10f
        for (t in picks) { val o = prints(KitFormats.PS2, t, 1.25f, 1); x = put(o.entries.first { it.key.kind == PrintKind.COVER }.value, x, 10f, 330f); x = put(o.entries.first { it.key.kind == PrintKind.SPINE }.value, x - 10f, 10f, 330f) }
        x = 10f
        for (t in picks) { val o = prints(KitFormats.PS2, t, 0.45f, 0); val cov = o.entries.first { it.key.kind == PrintKind.COVER }.value; put(cov, x, 360f, cov.height.toFloat()); x = put(cov, x + cov.width + 8f, 360f, 260f) }
        x = 10f
        for (t in picks) { val o = prints(KitFormats.SNES, t, 1.25f, 1); x = put(o.entries.first { it.key.kind == PrintKind.LABEL }.value, x, 650f, 150f) }
        x = 10f
        for (t in picks) { val o = prints(KitFormats.NDS, t, 1.25f, 1); x = put(o.entries.first { it.key.kind == PrintKind.LABEL }.value, x, 820f, 150f) }
        x = 10f
        for (t in picks) { val o = prints(KitFormats.PS2, t, 1.25f, 1); x = put(o.entries.first { it.key.kind == PrintKind.LABEL }.value, x, 990f, 250f) }
        x = 10f
        for (t in listOf("a", "b", "c", "d", "e", "f", "g", "h")) {
            val o = prints(KitFormats.PS2, t, 1.25f, 1)
            val k = o.keys.first { it.kind == PrintKind.DATA }
            x = put(o[k]!!, x, 1250f, 230f)
        }
        File("build/props-preview").mkdirs()
        File("build/props-preview/wear-looks.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val LABEL_SHARE = 0.02f
        const val DISC_SHARE = 0.02f
        const val COVER_SHARE = 0.002f
    }
}

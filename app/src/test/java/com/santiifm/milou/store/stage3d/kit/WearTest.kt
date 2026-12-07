package com.santiifm.milou.store.stage3d.kit

import android.graphics.Bitmap
import android.graphics.Canvas
import com.santiifm.milou.store.stage3d.KitFormats
import com.santiifm.milou.store.stage3d.PrintShop
import com.santiifm.milou.store.stage3d.Tones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** A used game's wear: the same for the same game, a note in some boxes, and it draws on the kit's prints. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WearTest {
    private val titles = (1..400).map { "Game number $it" }

    @Test
    fun `a dated loan or receipt follows the game and hardware and stays in the past`() {
        fun notes(year: Int?, current: Int = 2026) =
            CaseNotes(KitFormats.NSW, BackFacts("A game", year = year), 6, current)
        assertEquals("lent to Robin\nsummer '22", notes(2021).sticky)
        assertEquals(2022, notes(2021).year)
        for (year in listOf(null, 2003, 2025, 2026, 2027)) {
            assertEquals(null, notes(year).year)
            assertEquals("lent to Robin\nback by Sunday", notes(year).sticky)
        }
        assertEquals("lent to Robin\nsummer '04",
            CaseNotes(KitFormats.GC, BackFacts("A game", year = 2003), 6, 2026).sticky)
    }

    @Test
    fun `the slips suit the console and the kind of game`() {
        assertTrue("dock" in CaseNotes(KitFormats.NSW, null, 4).sticky)
        assertTrue("stylus" in CaseNotes(KitFormats.NDS, null, 4).sticky)
        assertTrue("memory card" in CaseNotes(KitFormats.GC, null, 4).sticky)
        assertEquals("BEST LAPS", CaseNotes(KitFormats.GC, BackFacts("Racer", genre = "Racing"), 2).scoreHeading)
        assertEquals("PLAY TIME", CaseNotes(KitFormats.GC, null, 2).scoreHeading)
        val farm = BackFacts("Harvest Moon: A Wonderful Life", year = 2003)
        val copy = Wear.of(farm.title)
        assertEquals(Wear.Note.STICKY, copy.note)
        assertEquals("water the crops\nbefore town", CaseNotes(KitFormats.GC, farm, copy.noteVariant).sticky)
    }

    @Test
    fun `the same game wears the same way, and about the chosen share of boxes has a note`() {
        assertEquals(Wear.of("Some Game"), Wear.of("Some Game"))
        val notes = titles.count { Wear.of(it).note != null } / titles.size.toFloat()
        assertTrue("notes in $notes of boxes", notes in Wear.NOTE_CHANCE - 0.08f..Wear.NOTE_CHANCE + 0.08f)
        val kinds = titles.mapNotNull { Wear.of(it).note }.toSet()
        assertEquals(Wear.Note.entries.toSet(), kinds)
        assertTrue(titles.count { Wear.of(it).marker != null } in 20..100)
    }

    @Test
    fun `every note draws inside a lid, and labels take their wear, written as a sheet for a look`() {
        val w = 270; val h = 380
        val sheet = Bitmap.createBitmap(1900, 2 * (h + 20) + 20 + 260, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        c.drawColor(0xFF202024.toInt())
        var x = 10f
        var shown = 0
        for (n in Wear.Note.entries) for (t in titles) {
            val s = Wear.of(t)
            if (s.note != n) continue
            val lid = CasePrints.lidInside(null, t, KitFormats.PS2, Tones.of("ps2-1", t), w, h)
            val col = shown % 6
            val row = shown / 6
            c.drawBitmap(lid, 10f + col * (w + 20f), 10f + row * (h + 20f), null)
            shown++
            if (shown % 2 == 0) break
        }
        assertEquals(10, shown)
        x = 10f
        for (t in titles.filter { Wear.of(it).scuff > 0.6f || Wear.of(it).marker != null }.take(7)) {
            val disc = PrintShop.discLabel(null, KitFormats.PS2, Tones.of("ps2-2", t), 240, t)
            Wear.round(disc, Wear.of(t), 120f, 120f, 120f, 42f, 2f)
            c.drawBitmap(disc, x, 2 * (h + 20f) + 10f, null)
            x += 260f
        }
        File("build/props-preview").mkdirs()
        File("build/props-preview/wear.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

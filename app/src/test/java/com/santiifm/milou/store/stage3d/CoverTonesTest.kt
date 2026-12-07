package com.santiifm.milou.store.stage3d

import com.santiifm.milou.store.meta.CoverColorCache
import com.santiifm.milou.store.meta.CoverColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Both screens' 3D objects take a game's colours from one cover-colour cache: what the turntable learnt from a cover
 * is what the top screen's shelves and page build the game in, in this session and the next (one file, one key).
 */
class CoverTonesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val red = 0xFFE02020.toInt()
    private val grey = 0xFF808080.toInt()
    private val file get() = tmp.root.resolve(CoverColorCache.FILE)

    private fun tones() = CoverTones(CoverColorCache(file)).also { it.load() }

    @Test
    fun `a cover's colours learnt for one screen's object are the other screen's`() {
        val tones = tones()
        // The turntable draws Patapon's prints from its art...
        tones.learn("psp", "Patapon (USA)") { CoverColors(red, grey) }
        // ...and the shelf object and the page's copy are made in the same colours.
        assertEquals(Tones.of("g:psp/patapon", "Patapon", red, grey), tones.tones("g:psp/patapon", "Patapon", "psp", "Patapon (USA)"))
        // Another console's cover of the same name is another cover.
        assertEquals(Tones.of("g:psx/patapon", "Patapon"), tones.tones("g:psx/patapon", "Patapon", "psx", "Patapon (USA)"))
    }

    @Test
    fun `a cover is looked at once, and the next session reads its colours from the file`() {
        var reads = 0
        tones().learn("snes", "Chrono Trigger (USA)") { reads++; CoverColors(red, grey) }
        val next = tones()
        assertEquals(CoverColors(red, grey), next.learn("snes", "Chrono Trigger (USA)") { reads++; CoverColors(grey, grey) })
        assertEquals(1, reads)
        assertEquals(Tones.of("g:snes/chrono", "Chrono Trigger", red, grey), next.tones("g:snes/chrono", "Chrono Trigger", "snes", "Chrono Trigger (USA)"))
    }

    @Test
    fun `until the file is read, the made-up tones, and the file isn't read for them`() {
        tones().learn("psp", "LocoRoco (USA)") { CoverColors(red, grey) }
        val unread = CoverTones(CoverColorCache(file))
        assertNull(unread.colorsOf("psp", "LocoRoco (USA)"))
        assertEquals(Tones.of("g:psp/locoroco", "LocoRoco"), unread.tones("g:psp/locoroco", "LocoRoco", "psp", "LocoRoco (USA)"))
        unread.load()
        assertEquals(CoverColors(red, grey), unread.colorsOf("psp", "LocoRoco (USA)"))
    }

    @Test
    fun `a cover name with a tab or a line break keeps the file's lines whole`() {
        tones().learn("psp", "Odd\tName\n(USA)") { CoverColors(red, grey) }
        assertEquals(1, file.readLines().size)
        assertEquals(CoverColors(red, grey), tones().colorsOf("psp", "Odd\tName\n(USA)"))
    }

    @Test
    fun `the store's 3D takes the process's one cover-colour cache`() {
        val root = File("src/main/java/com/santiifm/milou/store")
        fun using(token: String) = Regex("""(?<!class )\b""" + Regex.escape(token)).let { re ->
            root.walk().filter { it.isFile && it.extension == "kt" }
                .filter { f -> f.readLines().any { re.containsMatchIn(it.substringBefore("//")) } }
                .map { it.name }.sorted().toList()
        }
        // One cache on the file: CoverTones'. The top screen's stage, the bottom screen's turntable and its counter mat all take it.
        assertEquals(listOf("CoverTones.kt"), using("CoverColorCache("))
        assertEquals(listOf("CounterMat.kt", "FilamentStage.kt", "OpeningCovers.kt", "Turntable3d.kt"), using("CoverTones.of("))
    }
}

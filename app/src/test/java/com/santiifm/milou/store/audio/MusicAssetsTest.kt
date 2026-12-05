package com.santiifm.milou.store.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The bundled tracks: the ones the player lists, Ogg Opus, and each credited. */
class MusicAssetsTest {
    private val dir = File("src/main/assets/music")
    private val credits = File(dir, "CREDITS.txt").readText()

    @Test
    fun `the folder holds the five tracks the player lists, and their credits`() {
        assertEquals(5, MusicTracks.FILES.size)
        assertEquals((MusicTracks.FILES + "CREDITS.txt").sorted(), dir.list()!!.sorted())
    }

    @Test
    fun `each track is credited with its title, author and licence`() {
        val blocks = credits.replace("\r\n", "\n").split(Regex("\n\\s*\n")).associateBy { it.lineSequence().first() }
        for (file in MusicTracks.FILES) {
            val block = blocks[file]
            assertTrue("$file has no block of its own in CREDITS.txt", block != null)
            val lines = block!!.lines()
            assertTrue("$file: a quoted title and its author", Regex("""^\s+".+" .*- \S+""").containsMatchIn(lines[1]))
            assertTrue("$file: its licence", lines.any { "creativecommons.org/" in it })
            assertTrue("$file: where it came from", lines.any { it.trimStart().startsWith("Source") })
        }
    }

    @Test
    fun `the credits say the tracks were changed, as CC BY asks`() {
        assertTrue("re-encoded" in credits && "volume-normalised" in credits)
        assertTrue("the credits describe the shipped 64 kbit/s files", "64 kbit/s" in credits)
    }

    @Test
    fun `every track is Ogg Opus`() {
        for (file in MusicTracks.FILES) {
            val head = File(dir, file).inputStream().use { it.readNBytes(64) }
            assertEquals("$file is an Ogg stream", "OggS", String(head, 0, 4, Charsets.US_ASCII))
            assertTrue("$file carries Opus", "OpusHead" in String(head, Charsets.ISO_8859_1))
        }
    }
}

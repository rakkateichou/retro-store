package com.santiifm.milou.store.state

import com.santiifm.milou.store.audio.MusicTracks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Settings > About credits every source of the store's data and media, and every track of its music. */
class CreditsTest {
    private val text = File("src/main/assets/music/CREDITS.txt").readText()
    private val credits = Credits.of(text)

    @Test
    fun `every source of the store's data and media is credited`() {
        val titles = credits.map { it.title }
        for (source in listOf("LaunchBox Games Database", "YouTube", "libretro-thumbnails", "Milou")) {
            assertTrue("$source in $titles", source in titles)
        }
    }

    @Test
    fun `every track is credited with its title, author and licence`() {
        val blocks = text.replace("\r\n", "\n").split(Regex("\n\\s*\n")).associateBy { it.lineSequence().first().trim() }
        for (file in MusicTracks.FILES) {
            val title = Regex("\"([^\"]+)\"").find(blocks.getValue(file).lines()[1])!!.groupValues[1]
            val credit = credits.singleOrNull { it.title == title }
            assertTrue("$file (\"$title\") has a credit of its own", credit != null)
            assertTrue("$title: its author", credit!!.by.isNotBlank())
            assertTrue("$title: its licence", credit.lines.any { "creativecommons.org/" in it })
            assertTrue("$title: where it came from", credit.lines.any { it.startsWith("Source") })
        }
        assertEquals("Kevin MacLeod (incompetech.com)", credits.single { it.title == "Airport Lounge" }.by)
        assertEquals("Joth", credits.single { it.title == "Bossa Nova" }.by)
        assertTrue(credits.single { it.title == "Bossa Nova" }.lines.first().contains("8bit Bossa.mp3"))
    }

    @Test
    fun `the note of what was changed comes with the music, as CC BY asks`() {
        val note = credits.single { it.title.startsWith("Retro Store - background music") }
        assertTrue(note.lines.joinToString(" ").let { "re-encoded" in it && "volume-normalised" in it })
        assertEquals("the sources, the note, five tracks", Credits.SOURCES.size + 1 + MusicTracks.FILES.size, credits.size)
    }
}

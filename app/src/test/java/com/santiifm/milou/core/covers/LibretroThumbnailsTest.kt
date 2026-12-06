package com.santiifm.milou.core.covers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibretroThumbnailsTest {
    @Test
    fun `thumbnail names replace the characters libretro forbids`() {
        assertEquals("Mario _ Luigi - Superstar Saga (USA)", LibretroThumbnails.thumbnailName("Mario & Luigi - Superstar Saga (USA)"))
        assertEquals("Q_bert (USA)", LibretroThumbnails.thumbnailName("Q*bert (USA)"))
        assertEquals("Legend of Zelda, The - Majora's Mask (USA)", LibretroThumbnails.thumbnailName("Legend of Zelda, The - Majora's Mask (USA)"))
    }

    @Test
    fun `GitHub raw URL for a box art`() {
        assertEquals(
            "https://raw.githubusercontent.com/libretro-thumbnails/Nintendo_-_Game_Boy_Advance/master/Named_Boxarts/Pokemon%20-%20Emerald%20Version%20%28USA%2C%20Europe%29.png",
            LibretroThumbnails.githubUrl("Nintendo - Game Boy Advance", "Pokemon - Emerald Version (USA, Europe)"),
        )
        assertEquals(
            "https://api.github.com/repos/libretro-thumbnails/Sega_-_Mega_Drive_-_Genesis/git/trees/master",
            LibretroThumbnails.treeApiUrl("Sega - Mega Drive - Genesis"),
        )
    }

    @Test
    fun `exact name wins`() {
        val index = ThumbnailIndex(listOf("Chrono Trigger (USA)", "Chrono Trigger (Japan)"))
        assertEquals("Chrono Trigger (Japan)", LibretroThumbnails.bestMatch("Chrono Trigger (Japan)", index))
    }

    @Test
    fun `bios and firmware get no box art`() {
        // libretro has these names, but every SNES enhancement chip shares one placeholder box that looks like a game.
        val index = ThumbnailIndex(listOf("DSP2 (World) (Enhancement Chip)", "XBAND (USA)", "[BIOS] Game Boy Advance (World)"))
        assertNull(LibretroThumbnails.bestMatch("DSP2 (World) (Enhancement Chip)", index))
        assertNull(LibretroThumbnails.bestMatch("[BIOS] Game Boy Advance (World)", index))
        assertTrue(LibretroThumbnails.candidates("DSP2 (World) (Enhancement Chip)").isEmpty())
        assertFalse(LibretroThumbnails.wantsCover("ST010 (Japan, USA) (Enhancement Chip)"))
        assertTrue(LibretroThumbnails.wantsCover("XBAND (USA)"))
        assertEquals("XBAND (USA)", LibretroThumbnails.bestMatch("XBAND (USA)", index))
    }

    @Test
    fun `revision falls back to the same region`() {
        val index = ThumbnailIndex(listOf("Final Fantasy IX (USA) (Disc 1)", "Final Fantasy IX (Europe) (Disc 1)", "Final Fantasy IX (Japan) (Disc 1)"))
        assertEquals("Final Fantasy IX (USA) (Disc 1)", LibretroThumbnails.bestMatch("Final Fantasy IX (USA) (Disc 3) (Rev 1)", index))
        assertEquals("Final Fantasy IX (Europe) (Disc 1)", LibretroThumbnails.bestMatch("Final Fantasy IX (Europe) (Disc 2)", index))
    }

    @Test
    fun `unknown region prefers a world or USA box over a beta`() {
        val index = ThumbnailIndex(listOf("Tetris (World) (Beta)", "Tetris (World) (Rev 1)", "Tetris (Japan)"))
        assertEquals("Tetris (World) (Rev 1)", LibretroThumbnails.bestMatch("Tetris (Europe)", index))
    }

    @Test
    fun `characters libretro replaced still match`() {
        val index = ThumbnailIndex(listOf("Mario _ Luigi - Superstar Saga (USA, Australia)"))
        assertEquals(
            "Mario _ Luigi - Superstar Saga (USA, Australia)",
            LibretroThumbnails.bestMatch("Mario & Luigi - Superstar Saga (USA)", index),
        )
    }

    @Test
    fun `a western box beats a Japanese one when none shares the game's region`() {
        // The European box's language list used to cost it more than the Japanese box's lack of a shared region.
        val index = ThumbnailIndex(listOf("Game (Europe) (En,Fr,De,Es,It)", "Game (Japan)", "Game (Korea)"))
        assertEquals("Game (Europe) (En,Fr,De,Es,It)", LibretroThumbnails.bestMatch("Game (USA)", index))
        assertEquals("Game (Japan)", LibretroThumbnails.bestMatch("Game (Japan)", index))
        // A USA box ahead of a European one, for a game whose region has neither.
        val both = ThumbnailIndex(listOf("Game (Europe) (En,Fr)", "Game (USA) (En,Fr,Es)"))
        assertEquals("Game (USA) (En,Fr,Es)", LibretroThumbnails.bestMatch("Game (Australia)", both))
    }

    @Test
    fun `an Asian box doesn't fit a western game`() {
        // PSP: libretro's only box of 007 - From Russia with Love is the Japanese one, named (Asia) (En).
        val index = ThumbnailIndex(listOf("007 - From Russia with Love (Asia) (En)", "007 - Russia yori Ai o Komete (Japan)"))
        val name = "007 - From Russia with Love (USA)"
        val match = LibretroThumbnails.bestMatch(name, index)!!
        assertFalse(LibretroThumbnails.regionFits(name, match))
        assertTrue(LibretroThumbnails.regionFits("Game (USA)", "Game (Europe)"))
        assertTrue(LibretroThumbnails.regionFits("Game (Japan)", "Game (Japan)"))
        assertTrue(LibretroThumbnails.regionFits("Game (Japan)", "Game (USA)"))
        assertTrue(LibretroThumbnails.regionFits("Game (Japan, USA)", "Game (Japan)"))
    }

    @Test
    fun `titles that differ in punctuation, spacing or 'and' still match`() {
        val index = ThumbnailIndex(
            listOf(
                "Mega Man Battle Network 2 (USA)", "Mega Man Battle Network 2 (Europe)",
                "Grim Adventures of Billy _ Mandy, The (USA)", "DuckTales (Europe)", "Pokemon - FireRed Version (USA)",
            ),
        )
        assertEquals("Mega Man Battle Network 2 (USA)", LibretroThumbnails.bestMatch("Mega Man - Battle Network 2 (USA)", index))
        assertEquals(
            "Grim Adventures of Billy _ Mandy, The (USA)",
            LibretroThumbnails.bestMatch("Grim Adventures of Billy and Mandy, The (USA)", index),
        )
        assertEquals("DuckTales (Europe)", LibretroThumbnails.bestMatch("Duck Tales (Europe)", index))
        assertEquals("Pokemon - FireRed Version (USA)", LibretroThumbnails.bestMatch("Pokemon - Fire Red Version (USA)", index))
        assertEquals("pokemonfireredversion", LibretroThumbnails.looseTitle("Pokémon - Fire Red Version"))
        assertNull(LibretroThumbnails.bestMatch("Mega Man Battle Network 3 (USA)", index))
    }

    @Test
    fun `no box for another title`() {
        assertNull(LibretroThumbnails.bestMatch("Tetris DX (World)", ThumbnailIndex(listOf("Tetris (World)"))))
    }

    @Test
    fun `candidates without an index start with the exact name`() {
        val c = LibretroThumbnails.candidates("Sonic the Hedgehog (USA, Europe) (Rev 1)")
        assertEquals("Sonic the Hedgehog (USA, Europe) (Rev 1)", c.first())
        assertTrue("Sonic the Hedgehog (USA, Europe)" in c)
        assertTrue("Sonic the Hedgehog (USA)" in c)
    }

    @Test
    fun `tree API JSON is read for png paths`() {
        // Raw string: the JSON escapes (backslash-u00e9, backslash-quote) reach the parser as GitHub sends them.
        val names = ThumbnailIndex.parseTreeJsonPaths(
            """{"tree":[{"path":"Pokémon (USA).png","mode":"100644"},{"path":"A \"B\" (Japan).png"},{"path":".gitignore"}]}""",
        )
        assertEquals(listOf("Pokémon (USA)", "A \"B\" (Japan)"), names)
    }

    @Test
    fun `an index builds its lookups when it is made, so a lookup on the main thread builds nothing`() {
        // Made where the list is read (off the main thread); a lazy index was built by the first loose lookup, on the
        // store's main thread: a 200-500 ms hitch per console.
        val lazies = ThumbnailIndex::class.java.declaredFields.filter { Lazy::class.java.isAssignableFrom(it.type) }
        assertTrue("lazy: ${lazies.map { it.name }}", lazies.isEmpty())
        val index = ThumbnailIndex(listOf("Grim Adventures of Billy _ Mandy, The (USA)", "Halo (USA)"))
        assertEquals(listOf("Grim Adventures of Billy _ Mandy, The (USA)"), index.byLooseTitle(LibretroThumbnails.looseTitle("The Grim Adventures of Billy & Mandy")))
        assertEquals(listOf("Halo (USA)"), index.byTitle("halo"))
    }
}

package com.santiifm.milou.core.media

import com.santiifm.milou.core.media.MediaKey.Candidate
import com.santiifm.milou.core.naming.RomName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [MediaKey]: the golden pairs of research/media.md §4 and §7, each a catalog name (as the owner's catalog has it)
 * against a small index of LaunchBox games made with the builder's own [MediaKey.index].
 */
class MediaKeyTest {
    /** LaunchBox games (names and alternate names as LaunchBox writes them; the ids are made up). */
    private val games = listOf(
        Candidate(219076, listOf("Punch-Out!! (1990)"), released = true, images = 12),
        Candidate(2112, listOf("Mike Tyson's Punch-Out!!"), released = true, images = 30),
        Candidate(9001, listOf("On the Ball", "Cameltry"), released = true, images = 8),
        Candidate(9002, listOf("Time Crisis II"), released = true, images = 9),
        Candidate(9003, listOf("Pokémon Ruby Version", "Pokémon: Edición Rubí", "Pocket Monsters Ruby"), released = true, images = 20),
        Candidate(9004, listOf("Super Trucks Racing"), released = true, images = 4),
        Candidate(9005, listOf("The Legend of Zelda: Majora's Mask 3D"), released = true, images = 15),
        Candidate(9006, listOf("Pokémon Emerald Version"), released = true, images = 15),
    )
    private val keys = MediaKey.index(games)

    private fun lookup(name: String, overrides: Map<String, Long> = emptyMap()): Long? =
        MediaKey.find(MediaKey.title(name), keys, overrides)

    @Test
    fun `LaunchBox's disambiguating year doesn't stop a match`() {
        assertEquals(219076L, lookup("Punch-Out!! (USA)"))
        assertEquals(2112L, lookup("Mike Tyson's Punch-Out!! (Japan, USA) (En) (Rev 1)"))
    }

    @Test
    fun `alternate names find Japanese and European titles`() {
        assertEquals(9001L, lookup("Cameltry (Japan)"))
        assertEquals(9003L, lookup("Pokemon - Edicion Rubi (Spain)"))
    }

    @Test
    fun `Roman numerals and digits are the same loose key`() {
        assertEquals(9002L, lookup("Time Crisis 2 (USA)"))
    }

    @Test
    fun `a sequel never takes its first game's facts`() {
        assertNull(lookup("Super Trucks Racing 2 (Europe)"))
        assertEquals(9004L, lookup("Super Trucks Racing (Europe)"))
    }

    @Test
    fun `No-Intro order, accents and punctuation make no difference`() {
        assertEquals(
            MediaKey.norm("The Legend of Zelda: Majora's Mask 3D"),
            MediaKey.norm("Legend of Zelda, The - Majora's Mask 3D"),
        )
        assertEquals("legend of zelda majoras mask 3d", MediaKey.norm("Legend of Zelda, The - Majora's Mask 3D"))
        assertEquals(9005L, lookup("Legend of Zelda, The - Majora's Mask 3D (USA) (En,Fr,Es)"))
        assertEquals(MediaKey.norm("Pokémon Emerald Version"), MediaKey.norm("Pokemon - Emerald Version"))
        assertEquals(9006L, lookup("Pokemon - Emerald Version (USA, Europe)"))
        assertEquals("tom and jerry", MediaKey.norm("Tom & Jerry"))
        assertEquals("plus one", MediaKey.norm("+ One"))
        assertEquals("loose drops small words", "legend zelda", MediaKey.loose("The Legend of Zelda"))
    }

    @Test
    fun `a title with no Latin letters has no key and finds nothing`() {
        assertEquals("", MediaKey.norm("ポケットモンスター"))
        assertEquals(emptyMap<String, Int>(), MediaKey.keysOf(listOf("ポケットモンスター")))
        assertNull(MediaKey.find("ポケットモンスター", keys))
    }

    @Test
    fun `an override wins, and NO_MATCH switches a wrong match off`() {
        assertEquals(9004L, lookup("Super Trucks Racing 2 (Europe)", mapOf("super trucks racing 2" to 9004L)))
        assertNull(lookup("Punch-Out!! (USA)", mapOf("punch-out!!" to MediaKey.NO_MATCH)))
    }

    @Test
    fun `a shared key goes to the released game, then the better documented one, then the lower id`() {
        val unreleased = Candidate(1, listOf("Tetris"), released = false, images = 50)
        val released = Candidate(2, listOf("Tetris"), released = true, images = 3)
        assertEquals(2L, MediaKey.index(listOf(unreleased, released))["tetris"])

        val fewer = Candidate(3, listOf("Tetris"), released = true, images = 1)
        assertEquals(2L, MediaKey.index(listOf(fewer, released))["tetris"])

        val twin = Candidate(4, listOf("Tetris"), released = true, images = 3)
        assertEquals(2L, MediaKey.index(listOf(twin, released))["tetris"])
        assertEquals(2L, MediaKey.index(listOf(released, twin))["tetris"])
    }

    @Test
    fun `a game's own name beats another game's name without its qualifier`() {
        val sega = Candidate(1, listOf("Spider-Man (Sega)"), released = true, images = 40)
        val plain = Candidate(2, listOf("Spider-Man"), released = true, images = 2)
        val keys = MediaKey.index(listOf(sega, plain))
        assertEquals(2L, MediaKey.find("Spider-Man", keys))
        assertEquals(1L, MediaKey.find("Spider-Man (Sega)", keys))
    }

    @Test
    fun `an exact key beats another game's loose key`() {
        // "Final Fantasy 2" is loosely "Final Fantasy II", but a game called that exactly is the one meant.
        val two = Candidate(1, listOf("Final Fantasy II"), released = true, images = 40)
        val digits = Candidate(2, listOf("Final Fantasy 2"), released = true, images = 1)
        val keys = MediaKey.index(listOf(two, digits))
        assertEquals(2L, MediaKey.find("Final Fantasy 2", keys))
        assertEquals(1L, MediaKey.find("Final Fantasy II", keys))
    }

    @Test
    fun `titles are made like the catalog's`() {
        for (name in listOf(
            "Punch-Out!! (USA)",
            "Legend of Zelda, The - Majora's Mask 3D (USA) (En,Fr,Es) (Rev 1)",
            "Final Fantasy VII (USA) (Disc 1)",
            "Kirby - Nightmare in Dream Land (USA) [b]",
            "(Demo)",
            "Pac-Man - (Japan)",
        )) {
            assertEquals(name, RomName.parse("$name.zip").title, MediaKey.title(name))
        }
    }
}

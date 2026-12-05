package com.santiifm.milou.store.effects

import com.santiifm.milou.store.model.LibraryFile
import com.santiifm.milou.store.state.StoreFixtures
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchRankTest {
    private fun g(title: String, console: String = StoreFixtures.SNES) = StoreFixtures.game(console, title)

    @Test
    fun `results rank prefix, then words, then contains, then the console, then genre and developer`() {
        val titles = listOf(
            // The catalog's order: it matched these by file name, unordered here on purpose.
            g("Super Mario World"),
            g("Mario Kart"),
            g("Dr. Mario"),
            g("Supermarioland Deluxe"),
            g("Mario Paint"),
        )
        val byConsole = listOf(g("Mario Golf", StoreFixtures.GBA), g("Advance Wars", StoreFixtures.GBA))
        val byMeta = listOf(g("Yoshi's Island"), g("Mario Kart"))
        val items = SearchMerge.merge("mario", titles, emptyList(), byConsole, byMeta)
        assertEquals(
            listOf(
                "Mario Kart", "Mario Paint", // the name starts with it
                "Super Mario World", "Dr. Mario", // a word of the name starts with it
                "Supermarioland Deluxe", // the name has it inside a word
                "Mario Golf", "Advance Wars", // the console the query names (a test stand-in)
                "Yoshi's Island", // its genre or developer (Mario Kart is already in)
            ),
            items.map { it.parts.title },
        )
    }

    @Test
    fun `the library's own files rank among the games by their names, and only when they match`() {
        val apotris = StoreFixtures.apotris()
        val other = LibraryFile(StoreFixtures.GBA, "Notes.txt", "Notes", "/x/Notes.txt", 10, false)
        val items = SearchMerge.merge("apo", listOf(g("Apocalypse"), g("Grand Apocalypse")), listOf(apotris, other), emptyList(), emptyList())
        assertEquals(listOf("Apocalypse", "Apotris", "Grand Apocalypse"), items.map { it.parts.title })
    }

    @Test
    fun `a console is named by its name or short name`() {
        val consoles = listOf(
            StoreFixtures.PSP to listOf("PlayStation Portable", "PSP"),
            StoreFixtures.PSX to listOf("PlayStation", "PS1"),
            StoreFixtures.SNES to listOf("Super Nintendo", "SNES"),
        )
        assertEquals(listOf(StoreFixtures.PSP), SearchMerge.consolesNamed("psp", consoles))
        assertEquals(listOf(StoreFixtures.PSP, StoreFixtures.PSX), SearchMerge.consolesNamed("playstation", consoles))
        assertEquals(listOf(StoreFixtures.SNES), SearchMerge.consolesNamed("super nin", consoles))
        assertEquals(emptyList<String>(), SearchMerge.consolesNamed("zelda", consoles))
    }
}

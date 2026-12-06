package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.StoreConsole
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.stage.Scenes
import com.santiifm.milou.store.stage.World
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryShelvesTest {
    private val consoles = listOf(
        StoreConsole(StoreFixtures.PSP, "PlayStation Portable", "PSP", 10),
        StoreConsole(StoreFixtures.SNES, "Super Nintendo", "SNES", 10),
        StoreConsole(StoreFixtures.GBA, "Game Boy Advance", "GBA", 10),
    )
    private val games = listOf(
        StoreFixtures.game(StoreFixtures.SNES, "Chrono Trigger", owned = true),
        StoreFixtures.game(StoreFixtures.PSP, "LocoRoco", owned = true),
        StoreFixtures.game(StoreFixtures.GBA, "Golden Sun", owned = true),
        StoreFixtures.game(StoreFixtures.PSP, "Patapon", owned = true),
    )

    @Test
    fun `one shelf per console, in the store's console order`() {
        val rows = LibraryShelves.of(games, listOf(StoreFixtures.apotris()), consoles)
        assertEquals(listOf("PlayStation Portable", "Super Nintendo", "Game Boy Advance"), rows.map { it.title })
        assertEquals(listOf("LocoRoco", "Patapon"), rows[0].items.map { it.parts.title })
        assertTrue(rows.all { r -> r.items.all { it.consoleId == r.consoleId } })
    }

    @Test
    fun `Apotris, a file the catalog doesn't have, is an object of its own on its console's shelf`() {
        val rows = LibraryShelves.of(games, listOf(StoreFixtures.apotris()), consoles)
        val gba = rows.single { it.consoleId == StoreFixtures.GBA }
        assertEquals(listOf("Golden Sun", "Apotris"), gba.items.map { it.parts.title })
        assertTrue(gba.items[1] is StoreItem.OfFile)
    }

    @Test
    fun `the Library tab is its console shelves and nothing above them (no filter chips)`() {
        var s = StoreReducer.reduce(
            StoreState(), StoreInput.CatalogLoaded(emptyList(), emptyList(), consoles, games, listOf(StoreFixtures.apotris())),
        ).state
        s = StoreReducer.reduce(s, StoreInput.Press(Button.R1)).state
        val scene = Scenes.of(s)
        assertEquals(World.LIBRARY, scene.world)
        assertEquals(s.data.libraryRows.map { it.key }, scene.rows.map { it.key })
        assertEquals("the cursor starts on the first console's shelf", 0, scene.row)
        assertEquals("LocoRoco", StoreReducer.current(s)?.parts?.title)
        // There is no chip row to go up to; the consoles share one plank, so right goes on along it to the next one's
        // games, and there is no plank under it to go down to.
        s = StoreReducer.reduce(s, StoreInput.Press(Button.UP)).state
        assertEquals(0, s.library.row)
        s = StoreReducer.reduce(s, StoreInput.Press(Button.DOWN)).state
        assertEquals("LocoRoco", StoreReducer.current(s)?.parts?.title)
        s = StoreReducer.reduce(s, StoreInput.Press(Button.RIGHT, atMs = 1_000)).state
        s = StoreReducer.reduce(s, StoreInput.Press(Button.RIGHT, atMs = 2_000)).state
        assertEquals("Chrono Trigger", StoreReducer.current(s)?.parts?.title)
    }

    @Test
    fun `a console without store games still gets a shelf for its files`() {
        val rows = LibraryShelves.of(emptyList(), listOf(StoreFixtures.apotris()), emptyList())
        assertEquals(1, rows.size)
        assertEquals("Game Boy Advance", rows.single().title)
    }
}

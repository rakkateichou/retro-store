package com.santiifm.milou.store.state

import com.santiifm.milou.store.stage.LibraryShelf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Library tab is one bookcase: the cursor goes along its planks from console to console, and up and down them. */
class LibraryNavTest {
    private var t = 10_000L

    private fun press(s: StoreState, b: Button) = StoreReducer.reduce(s, StoreInput.Press(b, atMs = t.also { t += 400 })).state

    private fun library(vararg sets: Pair<String, Int>): StoreState {
        val games = sets.flatMap { (console, n) -> (0 until n).map { StoreFixtures.game(console, "$console game $it", owned = true) } }
        return StoreFixtures.loaded().copy(tab = Tab.LIBRARY, data = StoreFixtures.loaded().data.copy(libraryGames = games))
    }

    private fun StoreState.focused(): String? = Focus.item(data.libraryRows, library)?.id

    @Test
    fun `right goes on from one console's games to the next's, left comes back, neither past the ends`() {
        var s = library(StoreFixtures.PSP to 3, StoreFixtures.SNES to 2, StoreFixtures.PSX to 1)
        val order = s.data.libraryRows.flatMap { r -> r.items.map { it.id } }
        assertEquals(6, order.size)
        val seen = mutableListOf(s.focused())
        repeat(6) { s = press(s, Button.RIGHT); seen += s.focused() }
        assertEquals(order + order.last(), seen)
        val back = mutableListOf<String?>()
        repeat(6) { s = press(s, Button.LEFT); back += s.focused() }
        assertEquals(order.reversed().drop(1) + order.first(), back)
    }

    @Test
    fun `down and up go to the nearest game on the plank under and over, not past the first plank`() {
        var s = library(StoreFixtures.PSP to 45, StoreFixtures.PSX to 20)
        val rows = s.data.libraryRows
        val pack = LibraryShelf.of(LibraryShelf.groupsOf(rows))
        assertTrue(pack.planks.size >= 2)
        // To the middle of the first plank.
        repeat(pack.planks[0].pieces.size / 2) { s = press(s, Button.RIGHT) }
        val from = s.focused()
        val up = press(s, Button.UP)
        assertEquals("nothing over the first plank", from, up.focused())
        s = press(s, Button.DOWN)
        val mid = pack.planks[0].pieces[pack.planks[0].pieces.size / 2]
        val (g, c) = LibraryShelf.vertical(pack, mid.group, mid.col, 1)!!
        assertEquals(rows[g].items[c].id, s.focused())
        assertNotEquals(from, s.focused())
        assertEquals(1, pack.find(g, c)!!.first)
        val back = press(s, Button.UP)
        assertEquals("back up on the first plank", 0, pack.find(back.library.row, Focus.col(back.library, rows[back.library.row]))!!.first)
    }
}

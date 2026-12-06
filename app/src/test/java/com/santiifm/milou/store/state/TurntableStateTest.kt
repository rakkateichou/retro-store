package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.StoreItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The turntable in the store's state (plan #22): Select turns it a quarter, a drag sets its turn, a new game faces front. */
class TurntableStateTest {
    private fun press(s: StoreState, b: Button) = StoreReducer.reduce(s, StoreInput.Press(b, atMs = 10_000)).state
    private fun turn(s: StoreState, id: String, degrees: Float, dragging: Boolean = false) =
        StoreReducer.reduce(s, StoreInput.Turn(id, degrees, dragging)).state

    @Test
    fun `Select turns the game under the cursor a quarter, each press`() {
        var s = StoreFixtures.loaded()
        s = press(s, Button.SELECT)
        assertEquals(TurnState(90f), s.turn)
        s = press(s, Button.SELECT)
        assertEquals(TurnState(180f), s.turn)
        // The Library has one too.
        s = press(StoreFixtures.loaded().copy(tab = Tab.LIBRARY, data = libraryData()), Button.SELECT)
        assertEquals(TurnState(90f), s.turn)
    }

    @Test
    fun `Select does nothing where there is no turntable`() {
        val loaded = StoreFixtures.loaded()
        val page = StoreReducer.reduce(loaded, StoreInput.Press(Button.A)).state
        assertEquals(TurnState(), press(page, Button.SELECT).turn)
        assertEquals(page.stack, press(page, Button.SELECT).stack)
        val downloads = loaded.copy(tab = Tab.DOWNLOADS)
        assertEquals(TurnState(), press(downloads, Button.SELECT).turn)
        val search = press(loaded, Button.Y)
        assertEquals(TurnState(), press(search, Button.SELECT).turn)
        assertNull(Turntable.item(search))
    }

    @Test
    fun `on a console's page the game under the cursor is on the turntable, and Select turns it`() {
        val games = listOf("Chrono Trigger", "EarthBound").map { StoreFixtures.game(StoreFixtures.SNES, it) }
        var s = StoreFixtures.loaded().copy(stack = listOf(Page.ConsolePage(StoreFixtures.SNES)))
        s = StoreReducer.reduce(s, StoreInput.ConsoleLoaded(StoreFixtures.SNES, 0, games, complete = true)).state
        assertEquals(StoreItem.OfGame(games[0]).id, Turntable.item(s)?.id)
        val before = s
        s = press(s, Button.SELECT)
        assertEquals(TurnState(90f), s.turn)
        assertEquals("Select is the turntable's only", before.stack, s.stack)
        s = turn(s, StoreItem.OfGame(games[0]).id, 270f)
        assertEquals(TurnState(270f), s.turn)

        // The next game faces front; its page has none.
        s = press(s, Button.RIGHT)
        assertEquals(StoreItem.OfGame(games[1]).id, Turntable.item(s)?.id)
        assertEquals(TurnState(), s.turn)
        val page = press(s, Button.A)
        assertEquals(StoreItem.OfGame(games[1]).id, (page.top as Page.GamePage).item.id)
        assertNull(Turntable.item(page))
        assertEquals(TurnState(), press(page, Button.SELECT).turn)
    }

    @Test
    fun `a drag's start and settled turn are kept for the game on the turntable only`() {
        var s = StoreFixtures.loaded()
        val id = Turntable.item(s)!!.id
        s = turn(s, id, 0f, dragging = true)
        assertEquals(TurnState(0f, dragging = true), s.turn)
        s = turn(s, id, 270f)
        assertEquals(TurnState(270f), s.turn)
        // A release that comes after the cursor left that game changes nothing.
        assertEquals(TurnState(270f), turn(s, "game:other/x", 90f).turn)
    }

    @Test
    fun `a game that comes onto the turntable faces front, also after its page`() {
        var s = StoreFixtures.loaded()
        s = press(s, Button.SELECT)
        val first = Turntable.item(s)!!
        s = press(s, Button.RIGHT) // the next featured game
        assertNotEquals(first.id, Turntable.item(s)!!.id)
        assertEquals(TurnState(), s.turn)
        s = press(s, Button.SELECT)
        s = press(s, Button.LEFT)
        assertEquals(first.id, Turntable.item(s)!!.id)
        assertEquals("the game back on it starts afresh", TurnState(), s.turn)
        // Its page over the tab takes it off the turntable; back from the page, it faces front again.
        s = press(press(s, Button.SELECT), Button.A)
        assertNull(Turntable.item(s))
        s = press(s, Button.B)
        assertEquals(first.id, Turntable.item(s)!!.id)
        assertEquals(TurnState(), s.turn)
    }

    @Test
    fun `data that keeps the game on the turntable keeps its turn`() {
        var s = press(StoreFixtures.loaded(), Button.SELECT)
        s = StoreReducer.reduce(s, StoreInput.DownloadsChanged(emptyList())).state
        assertEquals(TurnState(90f), s.turn)
    }

    private fun libraryData(): StoreData {
        val games = listOf(StoreFixtures.game(StoreFixtures.PSP, "LocoRoco", owned = true))
        return StoreFixtures.loaded().data.copy(libraryGames = games).also { d ->
            check(d.libraryRows.firstOrNull()?.items?.firstOrNull() is StoreItem.OfGame)
        }
    }
}

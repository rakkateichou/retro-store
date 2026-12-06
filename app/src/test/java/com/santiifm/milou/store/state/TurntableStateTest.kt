package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.StoreItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import com.santiifm.milou.store.stage3d.turntable.TurntableZoom
import com.santiifm.milou.store.stage.Scenes
import org.junit.Test

/**
 * The turntable in the store's state (plan #22; Milou r: the bottom screen shows the game's media, and Select or a pull
 * on the top screen sends its medium down to be inspected), a drag sets its turn, a new game faces front.
 */
class TurntableStateTest {
    private fun press(s: StoreState, b: Button) = StoreReducer.reduce(s, StoreInput.Press(b, atMs = 10_000)).state
    private fun turn(s: StoreState, id: String, degrees: Float, dragging: Boolean = false) =
        StoreReducer.reduce(s, StoreInput.Turn(id, degrees, dragging)).state

    @Test
    fun `Select sends the game's medium down to be inspected, and back up`() {
        var s = StoreFixtures.loaded()
        s = press(s, Button.SELECT)
        assertEquals(TurnState(inspect = true), s.turn)
        s = press(s, Button.SELECT)
        assertEquals(TurnState(), s.turn)
        // The Library's games too.
        s = press(StoreFixtures.loaded().copy(tab = Tab.LIBRARY, data = libraryData()), Button.SELECT)
        assertEquals(TurnState(inspect = true), s.turn)
    }

    private fun pull(s: StoreState, t: TapTarget) = StoreReducer.reduce(s, StoreInput.Pull(t))

    @Test
    fun `a game pulled down on the top screen gets the cursor and is inspected, without opening`() {
        val s = StoreFixtures.loaded()
        val shelf = s.data.shelves[1]
        val r = pull(s, TapTarget.ShelfItem(shelf.key, shelf.items[3].id))
        assertEquals(1, r.state.store.row)
        assertEquals(shelf.items[3].id, Turntable.item(r.state)?.id)
        assertEquals(TurnState(inspect = true), r.state.turn)
        assertNull("no page", r.state.top)
        assertTrue(r.effects.any { it is Effect.Focus })
        assertEquals("the scene marks it as sent", listOf(shelf.items[3].id), Scenes.of(r.state).rows.flatMap { it.objects }.filter { it.sent }.map { it.id })
        // The one under the cursor already.
        val again = pull(StoreFixtures.loaded(), TapTarget.ShelfItem(s.data.shelves[0].key, Turntable.item(s)!!.id)).state
        assertEquals(TurnState(inspect = true), again.turn)
    }

    @Test
    fun `nothing is pulled down under a page, or what isn't a game`() {
        val loaded = StoreFixtures.loaded()
        val page = press(loaded, Button.A)
        val shelf = loaded.data.shelves[1]
        assertEquals(page, pull(page, TapTarget.ShelfItem(shelf.key, shelf.items[3].id)).state)
        assertEquals(loaded, pull(loaded, TapTarget.Search).state)
        assertEquals(loaded, pull(loaded, TapTarget.ShelfItem(shelf.key, "game:nope")).state)
    }

    @Test
    fun `a pulled-down game on a console's page and in the Library`() {
        val games = listOf("Chrono Trigger", "EarthBound").map { StoreFixtures.game(StoreFixtures.SNES, it) }
        var s = StoreFixtures.loaded().copy(stack = listOf(Page.ConsolePage(StoreFixtures.SNES)))
        s = StoreReducer.reduce(s, StoreInput.ConsoleLoaded(StoreFixtures.SNES, 0, games, complete = true)).state
        val c = pull(s, TapTarget.ConsoleGame(StoreItem.OfGame(games[1]).id)).state
        assertEquals(1, (c.top as Page.ConsolePage).cursor)
        assertEquals(TurnState(inspect = true), c.turn)
        val lib = StoreFixtures.loaded().copy(tab = Tab.LIBRARY, data = libraryData())
        val row = lib.data.libraryRows.first()
        val l = pull(lib, TapTarget.LibraryItem(row.key, row.items.first().id)).state
        assertEquals(TurnState(inspect = true), l.turn)
        assertNull(l.top)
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
    fun `on a console's page the game under the cursor is on the turntable, and Select inspects it`() {
        val games = listOf("Chrono Trigger", "EarthBound").map { StoreFixtures.game(StoreFixtures.SNES, it) }
        var s = StoreFixtures.loaded().copy(stack = listOf(Page.ConsolePage(StoreFixtures.SNES)))
        s = StoreReducer.reduce(s, StoreInput.ConsoleLoaded(StoreFixtures.SNES, 0, games, complete = true)).state
        assertEquals(StoreItem.OfGame(games[0]).id, Turntable.item(s)?.id)
        val before = s
        s = press(s, Button.SELECT)
        assertEquals(TurnState(inspect = true), s.turn)
        assertEquals("Select is the turntable's only", before.stack, s.stack)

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
        assertEquals(TurnState(inspect = true), s.turn)
    }

    private fun libraryData(): StoreData {
        val games = listOf(StoreFixtures.game(StoreFixtures.PSP, "LocoRoco", owned = true))
        return StoreFixtures.loaded().data.copy(libraryGames = games).also { d ->
            check(d.libraryRows.firstOrNull()?.items?.firstOrNull() is StoreItem.OfGame)
        }
    }

    private fun inspect(s: StoreState, on: Boolean) =
        StoreReducer.reduce(s, StoreInput.Inspect(Turntable.item(s)!!.id, on)).state

    @Test
    fun `a tap inspects the game under the cursor, zoomed, and another tap, B or Select puts it back facing front`() {
        var s = inspect(StoreFixtures.loaded(), true)
        assertEquals(TurnState(inspect = true), s.turn)
        assertEquals(TurntableZoom.SIDE, TurntableZoom.of(s.turn, 16f, 16f).scale)
        assertEquals(TurnState(), inspect(s, false).turn)
        assertEquals(TurnState(), press(s, Button.SELECT).turn)
        val b = StoreReducer.reduce(s, StoreInput.Press(Button.B, atMs = 10_000))
        assertEquals(TurnState(), b.state.turn)
        assertTrue("B doesn't leave the store meanwhile", b.effects.isEmpty())
        assertEquals(s.stack, b.state.stack)
    }

    @Test
    fun `a turn under the inspection's finger doesn't end it, and the next game isn't inspected`() {
        var s = inspect(StoreFixtures.loaded(), true)
        val id = Turntable.item(s)!!.id
        s = turn(s, id, 90f)
        assertEquals(TurnState(inspect = true), s.turn)
        assertEquals("another game's tap is left alone", s, StoreReducer.reduce(s, StoreInput.Inspect("game:other", false)).state)
        s = press(s, Button.RIGHT)
        assertNotEquals(id, Turntable.item(s)!!.id)
        assertEquals(TurnState(), s.turn)
    }
}

package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.DownloadPhase
import com.santiifm.milou.store.model.GameDownload
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.ShelfKind
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.stage.Scenes
import com.santiifm.milou.store.stage.ShelfTracks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import kotlin.math.abs

class StoreReducerTest {
    private var clock = 1_000L

    private fun StoreState.press(b: Button, repeat: Boolean = false, gapMs: Long = 400): StoreReducer.Result {
        clock += gapMs
        return StoreReducer.reduce(this, StoreInput.Press(b, repeat, clock))
    }

    private fun StoreState.go(vararg buttons: Button): StoreState = buttons.fold(this) { s, b -> s.press(b).state }

    private fun StoreState.col(row: Int): Int = Focus.col(store, data.shelves[row])

    @Test
    fun `cycling console options resets selection and rejects the previous result`() {
        val console = StoreFixtures.PSP
        val start = StoreFixtures.loaded().copy(stack = listOf(Page.ConsolePage(console, 4)))
        val changed = start.press(Button.L3)
        assertEquals(listOf(Effect.LoadConsole(console, 0)), changed.effects)
        assertEquals(0, (changed.state.top as Page.ConsolePage).cursor)
        val filtered = StoreReducer.reduce(changed.state, StoreInput.Tap(TapTarget.CycleFilter)).state
        val page = filtered.data.consolePages.getValue(console)
        assertEquals("POPULAR", page.browse.sort.name)
        assertEquals("OWNED", page.browse.filter.name)
        assertEquals(filtered, StoreReducer.reduce(filtered, StoreInput.ConsoleLoaded(console, 0, emptyList(), true)).state)
        val reply = StoreInput.ConsoleLoaded(console, 0, emptyList(), true, page.browse)
        assertTrue(StoreReducer.reduce(filtered, reply).state.data.consolePages.getValue(console).complete)
    }

    @Test
    fun `R1 and L1 cycle the tabs both ways`() {
        var s = StoreFixtures.loaded()
        assertEquals(Tab.STORE, s.tab)
        s = s.go(Button.R1)
        assertEquals(Tab.LIBRARY, s.tab)
        assertEquals(1, s.tabDir)
        s = s.go(Button.R1)
        assertEquals(Tab.DOWNLOADS, s.tab)
        s = s.go(Button.R1)
        assertEquals("R1 wraps from Downloads to Store", Tab.STORE, s.tab)
        s = s.go(Button.L1)
        assertEquals("L1 wraps from Store to Downloads", Tab.DOWNLOADS, s.tab)
        assertEquals(-1, s.tabDir)
    }

    @Test
    fun `a tab change closes the pages over the tab`() {
        val s = StoreFixtures.loaded().go(Button.Y)
        assertTrue(s.top is Page.SearchPage)
        val t = s.go(Button.R1)
        assertTrue(t.stack.isEmpty())
        assertEquals(Tab.LIBRARY, t.tab)
    }

    /** Two shelves of the same games' size, so their tracks line up while neither has scrolled. */
    private fun twoPspShelves(): StoreState = StoreReducer.reduce(
        StoreState(),
        StoreInput.CatalogLoaded(
            emptyList(),
            listOf(
                StoreFixtures.shelf(ShelfKind.CONSOLE, "PSP A", StoreFixtures.PSP, *(1..14).map { "A $it" }.toTypedArray()),
                StoreFixtures.shelf(ShelfKind.CONSOLE, "PSP B", "${StoreFixtures.PSP}", *(1..14).map { "B $it" }.toTypedArray())
                    .copy(key = "CONSOLE:b"),
            ),
            emptyList(), emptyList(), emptyList(),
        ),
    ).state

    /** The middle of shelf [row]'s focused game on the screen. */
    private fun StoreState.focusX(row: Int): Float = ShelfTracks.focusX(store, data.shelves[row])!!

    @Test
    fun `up and down go to the game under the focused one on the screen, as on a grid`() {
        var s = twoPspShelves().go(Button.RIGHT, Button.RIGHT)
        s = s.go(Button.DOWN)
        assertEquals(1, s.store.row)
        assertEquals("the tracks line up: right under it", 2, s.col(1))
        s = s.go(Button.RIGHT, Button.UP)
        assertEquals("and up again over it, not where the shelf was left", 3, s.col(0))
    }

    @Test
    fun `a scrolled shelf's game goes to the one under it on the screen, not its place on the shelf`() {
        var s = twoPspShelves()
        repeat(12) { s = s.go(Button.RIGHT) } // the first shelf's track has scrolled
        val stride = ShelfTracks.slots(s.data.shelves[0]).let { it[1].x - it[0].x }
        val x = s.focusX(0)
        s = s.go(Button.DOWN)
        assertTrue("the second shelf hasn't scrolled: not its 13th game, ${s.col(1)}", s.col(1) < 12)
        assertTrue("under it: ${s.focusX(1)} vs $x", abs(s.focusX(1) - x) <= stride / 2)
        assertEquals("on the screen as the stage scrolls it", s.store.offs["CONSOLE:b"], Scenes.of(s).rows[1].off)
    }

    @Test
    fun `up and down go between shelves of other sizes, onto the nearest game`() {
        var s = StoreFixtures.loaded() // the Featured shelf
        s = s.go(Button.RIGHT, Button.RIGHT)
        val x = s.focusX(0)
        s = s.go(Button.DOWN)
        assertEquals(1, s.store.row)
        val stride = ShelfTracks.slots(s.data.shelves[1]).let { it[1].x - it[0].x }
        assertTrue(abs(s.focusX(1) - x) <= stride / 2)
        s = s.go(Button.DOWN)
        assertEquals("the last of a short shelf when it is all to the left", 2, s.store.row)
        assertTrue(s.col(2) in 0..2)
    }

    @Test
    fun `the cursor starts on the first shelf, and up from there stays`() {
        var s = StoreFixtures.loaded()
        assertEquals(0, s.store.row)
        s = s.go(Button.RIGHT, Button.UP)
        assertEquals(0, s.store.row)
        assertEquals(1, s.col(0))
    }

    @Test
    fun `B pops one page`() {
        var s = StoreFixtures.loaded().go(Button.Y)
        assertTrue(s.top is Page.SearchPage)
        val r = s.press(Button.B)
        s = r.state
        assertNull(s.top)
        assertTrue(r.effects.none { it == Effect.Leave })
        assertEquals("the cursor is where it was under the page", 0, s.store.row)
    }

    @Test
    fun `B on a Store shelf leaves the store`() {
        val r = StoreFixtures.loaded().go(Button.DOWN).press(Button.B)
        assertTrue(Effect.Leave in r.effects)
    }

    @Test
    fun `B on Library or Downloads goes back to the Store tab`() {
        val s = StoreFixtures.loaded().go(Button.R1, Button.R1)
        assertEquals(Tab.DOWNLOADS, s.tab)
        val r = s.press(Button.B)
        assertEquals(Tab.STORE, r.state.tab)
        assertFalse(Effect.Leave in r.effects)
    }

    @Test
    fun `a held D-pad moves on every repeat at once and marks the views fast`() {
        var s = StoreFixtures.loaded().go(Button.DOWN) // the PSP shelf, 12 games
        assertFalse(s.fast)
        for (i in 1..8) {
            val r = s.press(Button.RIGHT, repeat = true, gapMs = 33)
            s = r.state
            assertEquals("repeat $i moved straight away", i, s.col(1))
            assertTrue("repeat $i: the views glide fast", s.fast)
            assertTrue("a move waits for nothing", r.effects.none { it !is Effect.Focus })
        }
        // Quick presses (not repeats) are fast too; a press after a pause isn't.
        s = s.press(Button.LEFT, gapMs = 90).state
        assertTrue(s.fast)
        s = s.press(Button.LEFT, gapMs = 600).state
        assertFalse(s.fast)
        assertEquals(6, s.col(1))
    }

    @Test
    fun `a move asks for the new item's details, once`() {
        val s = StoreFixtures.loaded()
        val r = s.press(Button.RIGHT)
        val focus = r.effects.filterIsInstance<Effect.Focus>()
        assertEquals(1, focus.size)
        assertEquals("LocoRoco", focus.single().item?.parts?.title)
        // At the end of a shelf nothing changes, and nothing is asked.
        val end = s.go(Button.LEFT).press(Button.LEFT)
        assertTrue(end.effects.isEmpty())
    }

    @Test
    fun `the cursor stays on its game when the shelves change under it`() {
        var s = StoreFixtures.loaded().go(Button.DOWN, Button.RIGHT, Button.RIGHT) // PSP Game 3
        assertEquals("PSP Game 3", StoreReducer.current(s)?.parts?.title)
        // A new shelf arrives above, and a game before the cursor's leaves its shelf.
        val shelves = StoreFixtures.shelves.toMutableList()
        val psp = shelves[1]
        shelves[1] = psp.copy(items = psp.items.filterNot { it.parts.title == "PSP Game 1" })
        shelves.add(0, StoreFixtures.shelf(ShelfKind.LIBRARY, "In your library", null, "Patapon"))
        s = StoreReducer.reduce(s, StoreInput.CatalogLoaded(StoreFixtures.featured, shelves, emptyList(), emptyList(), emptyList())).state
        assertEquals(2, s.store.row)
        assertEquals("PSP Game 3", StoreReducer.current(s)?.parts?.title)
    }

    @Test
    fun `typed characters edit the search query and ask for results`() {
        var s = StoreFixtures.loaded().go(Button.Y)
        for (ch in "zeld") s = StoreReducer.reduce(s, StoreInput.Typed(ch)).state
        val r = StoreReducer.reduce(s, StoreInput.Typed('\b'))
        assertEquals("zel", (r.state.top as Page.SearchPage).query)
        assertEquals(listOf<Effect>(Effect.Search("zel")), r.effects)
    }

    @Test
    fun `looking something up from outside opens search with it, whatever was open`() {
        val game = StoreItem.OfGame(StoreFixtures.game(StoreFixtures.PSP, "LocoRoco"))
        val open = StoreFixtures.loaded().let { it.copy(stack = listOf(Page.GamePage(game))) }.go(Button.START)
        assertNotNull("the settings are open", open.settings)
        val r = StoreReducer.reduce(open, StoreInput.LookUp(" Zelda\n" + "x".repeat(60)))
        assertNull(r.state.settings)
        val page = r.state.stack.single() as Page.SearchPage
        assertEquals("no longer than what can be typed", "Zelda" + "x".repeat(35), page.query)
        assertEquals(SearchZone.FIELD, page.zone)
        assertEquals(listOf<Effect>(Effect.Search(page.query)), r.effects.filterIsInstance<Effect.Search>())
        assertNull("Back leaves search", pop(r.state).top)
    }

    @Test
    fun `typing outside search changes nothing`() {
        val s = StoreFixtures.loaded()
        val r = StoreReducer.reduce(s, StoreInput.Typed('a'))
        assertEquals(s, r.state)
        assertTrue(r.effects.isEmpty())
    }

    @Test
    fun `a tap on a shelf's object moves the cursor there and opens it at once`() {
        val s = StoreFixtures.loaded()
        val snes = s.data.shelves[2]
        val metroid = snes.items[1] as StoreItem.OfGame
        val r = StoreReducer.reduce(s, StoreInput.Tap(TapTarget.ShelfItem(snes.key, metroid.id)))
        assertEquals(2, r.state.store.row)
        assertEquals(1, r.state.col(2))
        assertEquals("Super Metroid", (r.state.top as Page.GamePage).item.parts.title)
        assertTrue(r.effects.any { it is Effect.LoadVersions })
        assertEquals("B goes back to the shelf with the cursor on it", "Super Metroid", StoreReducer.current(pop(r.state))?.parts?.title)
    }

    private fun pop(s: StoreState) = StoreReducer.reduce(s, StoreInput.Press(Button.B)).state

    @Test
    fun `a tap on a Library object opens it at once`() {
        val patapon = StoreFixtures.game(StoreFixtures.PSP, "Patapon", owned = true)
        val loco = StoreFixtures.game(StoreFixtures.PSP, "LocoRoco", owned = true)
        val s = StoreReducer.reduce(
            StoreState(), StoreInput.CatalogLoaded(StoreFixtures.featured, StoreFixtures.shelves, emptyList(), listOf(loco, patapon), emptyList()),
        ).state
        val row = s.data.libraryRows.first { r -> r.items.any { it.parts.title == "Patapon" } }
        val r = StoreReducer.reduce(s, StoreInput.Tap(TapTarget.LibraryItem(row.key, row.items.first { it.parts.title == "Patapon" }.id)))
        assertEquals(Tab.LIBRARY, r.state.tab)
        assertEquals("Patapon", (r.state.top as Page.GamePage).item.parts.title)
        assertEquals("Patapon", StoreReducer.current(pop(r.state))?.parts?.title)
    }

    private fun dl(title: String, phase: DownloadPhase, position: Int = 0) = GameDownload(
        key = GameKey(StoreFixtures.PSP, title.lowercase()), name = "$title (USA)", phase = phase, progress = 0.25f,
        doneBytes = 250_000_000L, totalBytes = 1_000_000_000L, position = position, speed = 0f, files = emptyList(),
    )

    @Test
    fun `a tap on a download opens it, and the bottom strip's tap only moves the cursor`() {
        val s = StoreReducer.reduce(
            StoreFixtures.loaded(),
            StoreInput.DownloadsChanged(listOf(dl("LocoRoco", DownloadPhase.DOWNLOADING), dl("Patapon", DownloadPhase.QUEUED, 1), dl("Daxter", DownloadPhase.QUEUED, 2))),
        ).state.copy(tab = Tab.DOWNLOADS)
        val daxter = s.data.downloadRows.flatMap { it.items }.first { it.parts.title == "Daxter" }

        val opened = StoreReducer.reduce(s, StoreInput.Tap(TapTarget.DownloadItem(daxter.id))).state
        assertEquals("Daxter", (opened.top as Page.GamePage).item.parts.title)

        val strip = StoreReducer.reduce(s, StoreInput.Tap(TapTarget.DownloadItem(daxter.id, open = false))).state
        assertNull("the strip stays", strip.top)
        assertEquals("Daxter", StoreReducer.current(strip)?.parts?.title)
    }

    @Test
    fun `a tap on a search result opens it at once`() {
        var s = withConsoles().go(Button.Y)
        for (ch in "lo") s = StoreReducer.reduce(s, StoreInput.Typed(ch)).state
        val loco = StoreItem.OfGame(StoreFixtures.game(StoreFixtures.PSP, "LocoRoco"))
        val lumines = StoreItem.OfGame(StoreFixtures.game(StoreFixtures.PSP, "Lumines"))
        s = StoreReducer.reduce(s, StoreInput.SearchLoaded("lo", listOf(loco, lumines))).state
        val r = StoreReducer.reduce(s, StoreInput.Tap(TapTarget.SearchResult(lumines.id)))
        assertEquals("Lumines", (r.state.top as Page.GamePage).item.parts.title)
        val back = pop(r.state).top as Page.SearchPage
        assertEquals(SearchZone.RESULTS, back.zone)
        assertEquals(1, back.cursor)
    }

    @Test
    fun `a tap on a console page's game opens it at once and still asks for more games near the end`() {
        var s = withConsoles().go(Button.Y, Button.DOWN, Button.A)
        s = StoreReducer.reduce(s, StoreInput.ConsoleLoaded(StoreFixtures.PSP, 0, pspGames(0, 60), complete = false)).state
        val near = StoreReducer.consoleGames(s, StoreFixtures.PSP)[50]
        val r = StoreReducer.reduce(s, StoreInput.Tap(TapTarget.ConsoleGame(near.id)))
        assertEquals("Game 050", (r.state.top as Page.GamePage).item.parts.title)
        assertTrue(Effect.LoadConsole(StoreFixtures.PSP, 60) in r.effects)
        assertEquals(50, (pop(r.state).top as Page.ConsolePage).cursor)
    }

    private fun withConsoles(): StoreState = StoreReducer.reduce(
        StoreState(),
        StoreInput.CatalogLoaded(
            StoreFixtures.featured, StoreFixtures.shelves,
            listOf(
                com.santiifm.milou.store.model.StoreConsole(StoreFixtures.PSP, "PlayStation Portable", "PSP", 80),
                com.santiifm.milou.store.model.StoreConsole(StoreFixtures.SNES, "Super Nintendo", "SNES", 3),
            ),
            emptyList(), emptyList(),
        ),
    ).state

    private fun pspGames(from: Int, n: Int) = (from until from + n).map { StoreFixtures.game(StoreFixtures.PSP, "Game %03d".format(it)) }

    @Test
    fun `B from every page returns one step`() {
        var s = withConsoles().go(Button.Y, Button.DOWN) // Search, the console cubbies
        var r = s.press(Button.A)
        assertEquals(listOf<Effect>(Effect.LoadConsole(StoreFixtures.PSP, 0)), r.effects.filterNot { it is Effect.Focus })
        s = StoreReducer.reduce(r.state, StoreInput.ConsoleLoaded(StoreFixtures.PSP, 0, pspGames(0, 60), complete = false)).state
        s = s.go(Button.RIGHT, Button.A)
        assertTrue(s.top is Page.GamePage)
        assertEquals("Game 001", (s.top as Page.GamePage).item.parts.title)
        s = s.go(Button.B)
        assertEquals(1, (s.top as Page.ConsolePage).cursor)
        s = s.go(Button.B)
        assertEquals(SearchZone.RESULTS, (s.top as Page.SearchPage).zone)
        s = s.go(Button.B)
        assertEquals(SearchZone.FIELD, (s.top as Page.SearchPage).zone)
        s = s.go(Button.B)
        assertNull(s.top)
        assertEquals(Tab.STORE, s.tab)
    }

    @Test
    fun `a console's page asks for more games two rows before the end`() {
        var s = withConsoles().go(Button.Y, Button.DOWN, Button.A)
        s = StoreReducer.reduce(s, StoreInput.ConsoleLoaded(StoreFixtures.PSP, 0, pspGames(0, 60), complete = false)).state
        var effects = emptyList<Effect>()
        repeat(8) { val r = s.press(Button.DOWN); s = r.state; effects = effects + r.effects }
        assertEquals(48, (s.top as Page.ConsolePage).cursor)
        assertTrue(Effect.LoadConsole(StoreFixtures.PSP, 60) in effects)
        s = StoreReducer.reduce(s, StoreInput.ConsoleLoaded(StoreFixtures.PSP, 60, pspGames(60, 20), complete = true)).state
        assertEquals(80, s.data.consolePages.getValue(StoreFixtures.PSP).games.size)
        assertEquals("the cursor stayed on its game", "Game 048", StoreReducer.current(s)?.parts?.title)
    }

    @Test
    fun `the bottom screen's keys type with the controller - A types, X deletes, Y is a space, go shows the results`() {
        var s = withConsoles().go(Button.Y, Button.A) // the keys, on "t"
        assertEquals(SearchZone.KEYS, (s.top as Page.SearchPage).zone)
        var r = s.press(Button.A)
        assertEquals("t", (r.state.top as Page.SearchPage).query)
        assertTrue(Effect.Search("t") in r.effects)
        s = r.state.go(Button.Y)
        assertEquals("t ", (s.top as Page.SearchPage).query)
        s = s.go(Button.X, Button.X)
        assertEquals("", (s.top as Page.SearchPage).query)
        s = s.go(Button.DOWN, Button.DOWN, Button.DOWN) // the bottom row: space, go
        assertEquals(4, (s.top as Page.SearchPage).keyRow)
        s = s.go(Button.UP, Button.UP, Button.UP, Button.UP, Button.UP)
        assertEquals("up from the digits is the field", SearchZone.FIELD, (s.top as Page.SearchPage).zone)
    }

    @Test
    fun `typing goes to the field from the results, and Enter goes to the results`() {
        var s = withConsoles().go(Button.Y)
        for (ch in "loco") s = StoreReducer.reduce(s, StoreInput.Typed(ch)).state
        val loco = StoreItem.OfGame(StoreFixtures.game(StoreFixtures.PSP, "LocoRoco"))
        s = StoreReducer.reduce(s, StoreInput.SearchLoaded("loco", listOf(loco))).state
        s = StoreReducer.reduce(s, StoreInput.Typed('\n')).state
        assertEquals(SearchZone.RESULTS, (s.top as Page.SearchPage).zone)
        assertEquals("LocoRoco", StoreReducer.current(s)?.parts?.title)
        s = StoreReducer.reduce(s, StoreInput.Typed('r')).state
        assertEquals(SearchZone.FIELD, (s.top as Page.SearchPage).zone)
        assertEquals("locor", (s.top as Page.SearchPage).query)
    }

    @Test
    fun `A opens the game under the cursor and asks for its versions`() {
        val s = StoreFixtures.loaded().go(Button.RIGHT)
        val r = s.press(Button.A)
        assertEquals("LocoRoco", (r.state.top as Page.GamePage).item.parts.title)
        assertTrue(r.effects.any { it is Effect.LoadVersions })
    }

    @Test
    fun `while a new query's results are on their way the last query's stay, and the empty query has none`() {
        var s = withConsoles().go(Button.Y)
        s = StoreReducer.reduce(s, StoreInput.Typed('l')).state
        val loco = StoreItem.OfGame(StoreFixtures.game(StoreFixtures.PSP, "LocoRoco"))
        s = StoreReducer.reduce(s, StoreInput.SearchLoaded("l", listOf(loco))).state
        s = StoreReducer.reduce(s, StoreInput.Typed('o')).state
        val page = s.top as Page.SearchPage
        assertEquals("lo", page.query)
        assertEquals("no blank grid between two letters", listOf(loco), StoreReducer.results(s, page))
        s = StoreReducer.reduce(StoreReducer.reduce(s, StoreInput.Typed('\b')).state, StoreInput.Typed('\b')).state
        assertEquals(emptyList<StoreItem>(), StoreReducer.results(s, s.top as Page.SearchPage))
    }

    @Test
    fun `a tap on the object under the cursor opens it`() {
        val s = StoreFixtures.loaded()
        val shelf = s.data.shelves[0]
        val r = StoreReducer.reduce(s, StoreInput.Tap(TapTarget.ShelfItem(shelf.key, shelf.items[0].id)))
        assertTrue(r.state.top is Page.GamePage)
    }
}

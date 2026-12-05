package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.ShelfKind
import com.santiifm.milou.store.model.StoreItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class StoreReducerTest {
    private var clock = 1_000L

    private fun StoreState.press(b: Button, repeat: Boolean = false, gapMs: Long = 400): StoreReducer.Result {
        clock += gapMs
        return StoreReducer.reduce(this, StoreInput.Press(b, repeat, clock))
    }

    private fun StoreState.go(vararg buttons: Button): StoreState = buttons.fold(this) { s, b -> s.press(b).state }

    private fun StoreState.col(row: Int): Int = Focus.col(store, data.shelves[row])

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

    @Test
    fun `up and down between shelves keep each shelf's column`() {
        var s = StoreFixtures.loaded().go(Button.DOWN) // the Featured shelf
        assertEquals(0, s.store.row)
        s = s.go(Button.RIGHT, Button.RIGHT)
        assertEquals(2, s.col(0))
        s = s.go(Button.DOWN, Button.RIGHT, Button.RIGHT, Button.RIGHT, Button.RIGHT, Button.RIGHT) // the PSP shelf
        assertEquals(1, s.store.row)
        assertEquals(5, s.col(1))
        s = s.go(Button.UP)
        assertEquals(0, s.store.row)
        assertEquals("back on Featured where it was left", 2, s.col(0))
        assertEquals("Patapon", StoreReducer.current(s)?.parts?.title)
        s = s.go(Button.DOWN)
        assertEquals("back on the PSP shelf where it was left", 5, s.col(1))
        s = s.go(Button.DOWN)
        assertEquals("a shelf not visited yet starts at its first game", 0, s.col(2))
    }

    @Test
    fun `up from the first shelf goes to the featured display, and down comes back`() {
        var s = StoreFixtures.loaded().go(Button.DOWN, Button.RIGHT)
        s = s.go(Button.UP)
        assertEquals(-1, s.store.row)
        s = s.go(Button.RIGHT)
        assertEquals(1, s.store.hero)
        assertEquals("Chrono Trigger", StoreReducer.current(s)?.parts?.title)
        s = s.go(Button.DOWN)
        assertEquals(1, s.col(0))
    }

    @Test
    fun `the featured display wraps and counts every step`() {
        var s = StoreFixtures.loaded()
        s = s.go(Button.LEFT)
        assertEquals(2, s.store.hero)
        assertEquals(-1, s.store.heroPos)
        s = s.go(Button.RIGHT, Button.RIGHT, Button.RIGHT, Button.RIGHT)
        assertEquals(0, s.store.hero)
        assertEquals(3, s.store.heroPos)
    }

    @Test
    fun `B pops one page`() {
        var s = StoreFixtures.loaded().go(Button.DOWN, Button.Y)
        assertTrue(s.top is Page.SearchPage)
        val r = s.press(Button.B)
        s = r.state
        assertNull(s.top)
        assertTrue(r.effects.none { it == Effect.Leave })
        assertEquals("the cursor is where it was under the page", 0, s.store.row)
    }

    @Test
    fun `B goes from a shelf to the featured display, then out of the store`() {
        var s = StoreFixtures.loaded().go(Button.DOWN, Button.DOWN)
        var r = s.press(Button.B)
        s = r.state
        assertEquals(-1, s.store.row)
        assertFalse(Effect.Leave in r.effects)
        r = s.press(Button.B)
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
        var s = StoreFixtures.loaded().go(Button.DOWN, Button.DOWN) // the PSP shelf, 12 games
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
        val s = StoreFixtures.loaded().go(Button.DOWN)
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
        var s = StoreFixtures.loaded().go(Button.DOWN, Button.DOWN, Button.RIGHT, Button.RIGHT) // PSP Game 3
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
    fun `typing outside search changes nothing`() {
        val s = StoreFixtures.loaded()
        val r = StoreReducer.reduce(s, StoreInput.Typed('a'))
        assertEquals(s, r.state)
        assertTrue(r.effects.isEmpty())
    }

    @Test
    fun `a tap on a shelf's object moves the cursor there`() {
        val s = StoreFixtures.loaded()
        val snes = s.data.shelves[2]
        val metroid = snes.items[1] as StoreItem.OfGame
        val r = StoreReducer.reduce(s, StoreInput.Tap(TapTarget.ShelfItem(snes.key, metroid.id)))
        assertEquals(2, r.state.store.row)
        assertEquals(1, r.state.col(2))
    }
}

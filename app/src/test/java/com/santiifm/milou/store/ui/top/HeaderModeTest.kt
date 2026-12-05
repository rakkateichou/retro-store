package com.santiifm.milou.store.ui.top

import com.santiifm.milou.store.model.StoreConsole
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.Tab
import org.junit.Assert.assertEquals
import org.junit.Test

/** The header and the game page's back label follow the page under the game pages (the mockup's base()). */
class HeaderModeTest {
    private val store = StoreReducer.reduce(
        StoreState(),
        StoreInput.CatalogLoaded(
            StoreFixtures.featured, StoreFixtures.shelves,
            listOf(StoreConsole(StoreFixtures.PSP, "PlayStation Portable", "PSP", 80), StoreConsole(StoreFixtures.SNES, "Super Nintendo", "SNES", 3)),
            emptyList(), emptyList(),
        ),
    ).state

    private fun StoreState.go(vararg buttons: Button) = buttons.fold(this) { s, b -> StoreReducer.reduce(s, StoreInput.Press(b)).state }
    private fun StoreState.open(game: String) = copy(stack = stack + Page.GamePage(StoreItem.OfGame(StoreFixtures.game(StoreFixtures.PSP, game))))
    private fun back(s: StoreState) = GamePageModel.of(s, s.top as Page.GamePage).back

    @Test
    fun `the tabs show on the tabs and over their games`() {
        assertEquals(HeaderMode.Tabs, HeaderMode.of(store))
        assertEquals(HeaderMode.Tabs, HeaderMode.of(store.open("LocoRoco")))
    }

    @Test
    fun `Search's field stays under a game opened from it, without its focus`() {
        val search = store.go(Button.Y)
        assertEquals(HeaderMode.Search(search.top as Page.SearchPage, onTop = true), HeaderMode.of(search))
        val game = search.open("LocoRoco")
        assertEquals(HeaderMode.Search(search.top as Page.SearchPage, onTop = false), HeaderMode.of(game))
        assertEquals("Search", back(game))
    }

    @Test
    fun `a console's page shows its chip and game count, also under its games`() {
        val console = store.go(Button.Y, Button.DOWN, Button.A)
        assertEquals(HeaderMode.Console("PlayStation Portable", 80), HeaderMode.of(console))
        val game = console.open("Game 001")
        assertEquals(HeaderMode.Console("PlayStation Portable", 80), HeaderMode.of(game))
        assertEquals("PSP", back(game))
    }

    @Test
    fun `a game opened from a tab goes back to the tab by name`() {
        assertEquals("Store", back(store.open("LocoRoco")))
        assertEquals("Library", back(store.copy(tab = Tab.LIBRARY).open("LocoRoco")))
        assertEquals("Downloads", back(store.copy(tab = Tab.DOWNLOADS).open("LocoRoco")))
    }
}

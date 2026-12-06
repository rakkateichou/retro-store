package com.santiifm.milou.store.ui.top

import com.santiifm.milou.store.catalog.CatalogFixtures
import com.santiifm.milou.store.catalog.VersionGrouper
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.GameMeta
import com.santiifm.milou.store.model.StoreConsole
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.StoreSize
import com.santiifm.milou.store.state.ActionState
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GamePageModelTest {
    private val ff7 = StoreFixtures.game(StoreFixtures.PSX, "Final Fantasy VII", size = CatalogFixtures.FF7_USA_SIZE)
    private val versions = VersionGrouper.group(CatalogFixtures.FF7.map { (n, s, src) -> CatalogFixtures.file(n, s, src) })

    private fun page(meta: GameMeta = GameMeta.NONE): StoreState {
        var s = StoreState().copy(stack = listOf(Page.GamePage(StoreItem.OfGame(ff7))))
        s = StoreReducer.reduce(s, StoreInput.CatalogLoaded(emptyList(), emptyList(), listOf(StoreConsole(StoreFixtures.PSX, "PlayStation", "PS1", 1)), emptyList(), emptyList())).state
        s = StoreReducer.reduce(s, StoreInput.VersionsLoaded(ff7.key, versions, null)).state
        return StoreReducer.reduce(s, StoreInput.MetaLoaded(mapOf(ff7.key to meta))).state
    }

    private fun model(s: StoreState) = GamePageModel.of(s, s.top as Page.GamePage)

    @Test
    fun `the page has no region, language or versions field`() {
        val fields = GamePageModel::class.java.declaredFields.map { it.name.lowercase() }.filterNot { it == "companion" }
        for (banned in listOf("region", "language", "version")) {
            assertTrue("the page model has a $banned field: $fields", fields.none { banned in it })
        }
    }

    @Test
    fun `the eyebrow is the console's name only`() {
        assertEquals("PlayStation", model(page()).eyebrow)
    }

    @Test
    fun `Get shows the selected version's size, every disc summed`() {
        val get = model(page()).action as ActionState.Get
        assertEquals(CatalogFixtures.FF7_USA_SIZE, get.size)
        assertEquals("1.38 GB", StoreSize.text(get.size))
    }

    @Test
    fun `X selects the next version, and Get shows its size`() {
        val ct = StoreFixtures.game(StoreFixtures.SNES, "Chrono Trigger", versions = 2)
        val two = VersionGrouper.group(
            listOf(
                CatalogFixtures.file("Chrono Trigger (USA).sfc", 4_194_304, consoleId = StoreFixtures.SNES),
                CatalogFixtures.file("Chrono Trigger (Japan).sfc", 3_145_728, consoleId = StoreFixtures.SNES),
            ),
        )
        assertEquals(2, two.versions.size)
        var s = StoreState().copy(stack = listOf(Page.GamePage(StoreItem.OfGame(ct))))
        s = StoreReducer.reduce(s, StoreInput.VersionsLoaded(ct.key, two, null)).state
        assertEquals(4_194_304L, (model(s).action as ActionState.Get).size)
        s = StoreReducer.reduce(s, StoreInput.Press(Button.X)).state
        assertEquals(3_145_728L, (model(s).action as ActionState.Get).size)
        s = StoreReducer.reduce(s, StoreInput.Press(Button.X)).state
        assertEquals("round again", 4_194_304L, (model(s).action as ActionState.Get).size)
    }

    @Test
    fun `the meta line is genre, year and developer, with the publisher only when someone else`() {
        assertEquals("Role-playing · 1997 · Square / Sony", GamePageModel.metaLine(GameMeta("Role-playing", "1997", "Square", "Sony")))
        assertEquals("Role-playing · 1997 · Square", GamePageModel.metaLine(GameMeta("Role-playing", "1997", "Square", "square")))
        assertEquals("1997 · Sony", GamePageModel.metaLine(GameMeta(year = "1997", publisher = "Sony")))
        assertNull(GamePageModel.metaLine(GameMeta.NONE))
    }

    @Test
    fun `the description comes from the game's facts`() {
        assertEquals("A tale.", model(page(GameMeta(description = "A tale."))).description)
        assertNull(model(page()).description)
    }

    @Test
    fun `a library file's page shows it installed`() {
        val s = StoreState().copy(stack = listOf(Page.GamePage(StoreItem.OfFile(StoreFixtures.apotris()))))
        assertEquals(ActionState.Installed, model(s).action)
        assertEquals(GameKey(StoreFixtures.PSX, "final fantasy vii"), ff7.key)
    }

    @Test
    fun `B goes back to the tab, or to the game whose games like it this one was opened from, by name`() {
        val first = page()
        assertEquals("Store", model(first).back)
        val ct = StoreItem.OfGame(StoreFixtures.game(StoreFixtures.SNES, "Chrono Trigger"))
        val second = first.copy(stack = first.stack + Page.GamePage(ct))
        assertEquals("Final Fantasy VII", model(second).back)
    }
}

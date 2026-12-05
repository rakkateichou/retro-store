package com.santiifm.milou.store.state

import com.santiifm.milou.store.catalog.CatalogFixtures
import com.santiifm.milou.store.catalog.VersionGrouper
import com.santiifm.milou.store.model.GameVersions
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.ui.bottom.BottomView
import com.santiifm.milou.store.ui.bottom.DetailsModel
import com.santiifm.milou.store.ui.top.GamePageModel
import org.junit.Assert.assertEquals
import org.junit.Test

class ActionsTest {
    /** Final Fantasy VII, the library having some of it (any file of the game: the catalog's owned). */
    private val ff7 = StoreFixtures.game(StoreFixtures.PSX, "Final Fantasy VII", size = CatalogFixtures.FF7_USA_SIZE, owned = true)
    private val grouped = VersionGrouper.group(CatalogFixtures.FF7.map { (n, s, src) -> CatalogFixtures.file(n, s, src) })
    private val item = StoreItem.OfGame(ff7)

    /** FF7's versions as the backend loads them, the default (USA) with [discs] of its three discs in the library. */
    private fun loaded(vararg discs: Int): GameVersions {
        val usa = grouped.default!!
        val present = discs.map { d -> usa.discs.single { it.fileName.contains("(Disc $d)") }.fileName }.toSet()
        val default = usa.copy(present = present, inLibrary = present.size == usa.discs.size)
        return grouped.copy(versions = listOf(default) + grouped.versions.drop(1))
    }

    private fun resting(versions: GameVersions?): StoreState {
        var s = StoreState().copy(stack = listOf(Page.GamePage(item)))
        if (versions != null) s = StoreReducer.reduce(s, StoreInput.VersionsLoaded(ff7.key, versions, null)).state
        return s
    }

    private fun pageAction(s: StoreState) = GamePageModel.of(s, s.top as Page.GamePage).action
    private fun panelAction(s: StoreState) = (BottomView.of(s) as BottomView.Install).panel.action

    @Test
    fun `a game the library has some of doesn't say Installed before its versions are in`() {
        val s = resting(null)
        assertEquals(ActionState.Checking, Actions.of(s.data, item))
        assertEquals(ActionState.Checking, pageAction(s))
        assertEquals(ActionState.Checking, panelAction(s))
        assertEquals(ActionState.Checking, DetailsModel.of(s.data, item).action)
    }

    @Test
    fun `two of three discs in the library is Get with the third's size, everywhere, once the versions are in`() {
        val s = resting(loaded(1, 2))
        val disc3 = grouped.default!!.discs.single { it.fileName.contains("(Disc 3)") }.fileSize
        assertEquals(ActionState.Get(disc3), Actions.of(s.data, item))
        assertEquals(ActionState.Get(disc3), pageAction(s))
        assertEquals(ActionState.Get(disc3), panelAction(s))
        assertEquals(ActionState.Get(disc3), DetailsModel.of(s.data, item).action)
    }

    @Test
    fun `every disc in the library is Installed once the versions are in`() {
        val s = resting(loaded(1, 2, 3))
        assertEquals(ActionState.Installed, Actions.of(s.data, item))
        assertEquals(ActionState.Installed, pageAction(s))
    }

    @Test
    fun `a game the library has none of is Get at once, with or without its versions`() {
        val none = StoreItem.OfGame(ff7.copy(owned = false))
        assertEquals(ActionState.Get(CatalogFixtures.FF7_USA_SIZE), Actions.of(StoreState().data, none))
        val s = StoreReducer.reduce(StoreState(), StoreInput.VersionsLoaded(ff7.key, grouped, null)).state
        assertEquals(ActionState.Get(CatalogFixtures.FF7_USA_SIZE), Actions.of(s.data, none))
    }

    @Test
    fun `a library file is Installed`() {
        assertEquals(ActionState.Installed, Actions.of(StoreState().data, StoreItem.OfFile(StoreFixtures.apotris())))
    }
}

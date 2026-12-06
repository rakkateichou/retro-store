package com.santiifm.milou.store.state

import com.santiifm.milou.store.catalog.CatalogFixtures
import com.santiifm.milou.store.catalog.VersionGrouper
import com.santiifm.milou.store.model.GameVersions
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.ui.bottom.BottomView
import com.santiifm.milou.store.ui.bottom.DetailsModel
import com.santiifm.milou.store.ui.top.GamePageModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    fun `two of three discs in the library is Get Disc 3 with its size, everywhere, once the versions are in`() {
        val s = resting(loaded(1, 2))
        val disc3 = grouped.default!!.discs.single { it.fileName.contains("(Disc 3)") }.fileSize
        val rest = ActionState.Get(disc3, "Disc 3")
        assertEquals(rest, Actions.of(s.data, item))
        assertEquals(rest, pageAction(s))
        assertEquals(rest, panelAction(s))
        assertEquals(rest, DetailsModel.of(s.data, item).action)
        assertEquals("Discs 2 and 3", grouped.default!!.let { v -> v.copy(present = setOf(v.discs.first().fileName)) }.rest)
    }

    /** Metal Gear Solid's versions as the catalog has them: the USA disc pair, its Rev 1 and Europe's. */
    private val mgs = StoreFixtures.game(StoreFixtures.PSX, "Metal Gear Solid", owned = true)
    private val mgsVersions = VersionGrouper.group(
        listOf(
            "Metal Gear Solid (USA) (Disc 1).chd", "Metal Gear Solid (USA) (Disc 2).chd",
            "Metal Gear Solid (USA) (Disc 1) (Rev 1).7z", "Metal Gear Solid (USA) (Disc 2) (Rev 1).7z",
            "Metal Gear Solid (Europe) (Disc 1).chd", "Metal Gear Solid (Europe) (Disc 2).chd",
        ).map { CatalogFixtures.file(it, 400_000_000L) },
    )

    private fun mgsPage(versions: GameVersions): StoreState {
        val s = StoreState().copy(stack = listOf(Page.GamePage(StoreItem.OfGame(mgs))))
        return StoreReducer.reduce(s, StoreInput.VersionsLoaded(mgs.key, versions, null)).state
    }

    @Test
    fun `a game the library has in another version than the store's first shows that one, Installed, its page on it`() {
        assertTrue("more than one version: ${mgsVersions.versions.map { it.key }}", mgsVersions.versions.size >= 3)
        val other = mgsVersions.versions[1]
        val had = mgsVersions.copy(versions = mgsVersions.versions.map { if (it == other) it.copy(inLibrary = true, present = it.discs.map { d -> d.fileName }.toSet()) else it })
        val s = mgsPage(had)
        val item = StoreItem.OfGame(mgs)
        assertEquals(ActionState.Installed, Actions.of(s.data, item))
        assertEquals(ActionState.Installed, DetailsModel.of(s.data, item).action)
        assertEquals(ActionState.Installed, pageAction(s))
        assertEquals(ActionState.Installed, panelAction(s))
        assertEquals(other.key, StoreReducer.selectedVersion(s, s.top as Page.GamePage)?.key)
        // X goes on from it.
        val next = StoreReducer.reduce(s, StoreInput.Press(Button.X, atMs = 5_000)).state
        assertEquals(mgsVersions.versions[2].key, StoreReducer.selectedVersion(next, next.top as Page.GamePage)?.key)
    }

    @Test
    fun `a game the library has one disc of in a version not the store's first shows that version, getting the rest`() {
        val other = mgsVersions.versions[1]
        val part = mgsVersions.copy(versions = mgsVersions.versions.map { if (it == other) it.copy(present = setOf(it.discs.first { d -> d.disc == 1 }.fileName)) else it })
        val s = mgsPage(part)
        assertEquals(other.key, StoreReducer.selectedVersion(s, s.top as Page.GamePage)?.key)
        val disc2 = other.discs.single { it.disc == 2 }.fileSize
        assertEquals(ActionState.Get(disc2, "Disc 2"), Actions.of(s.data, StoreItem.OfGame(mgs)))
        assertEquals(ActionState.Get(disc2, "Disc 2"), pageAction(s))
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

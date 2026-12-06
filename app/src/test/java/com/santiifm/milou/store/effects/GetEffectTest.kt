package com.santiifm.milou.store.effects

import com.santiifm.milou.store.catalog.CatalogFixtures
import com.santiifm.milou.store.catalog.VersionGrouper
import com.santiifm.milou.store.model.DownloadPhase
import com.santiifm.milou.store.model.GameDownload
import com.santiifm.milou.store.model.GameVersions
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.state.ActionState
import com.santiifm.milou.store.state.Actions
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.Effect
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.TapTarget
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GetEffectTest {
    private val files = CatalogFixtures.FF7.map { (n, s, src) -> CatalogFixtures.file(n, s, src) }
    private val versions = VersionGrouper.group(files)
    private val ff7 = StoreFixtures.game(StoreFixtures.PSX, "Final Fantasy VII", size = CatalogFixtures.FF7_USA_SIZE)

    private fun onPage(): StoreState {
        val s = StoreState().copy(stack = listOf(Page.GamePage(StoreItem.OfGame(ff7))))
        return StoreReducer.reduce(s, StoreInput.VersionsLoaded(ff7.key, versions, null)).state
    }

    @Test
    fun `Get on FF7 queues its three discs, in order, and nothing else`() = runTest {
        val r = StoreReducer.reduce(onPage(), StoreInput.Press(Button.A))
        val get = r.effects.filterIsInstance<Effect.Get>().single()
        assertEquals(ff7.key, get.key)
        assertEquals("Final Fantasy VII (USA)", get.versionKey)

        val backend = FakeBackend()
        var state = r.state
        StoreController(backend, backgroundScope, { state }, { state = StoreReducer.reduce(state, it).state }).run(get)
        runCurrent()
        val usa = files.filter { it.name.startsWith("Final Fantasy VII (USA) (Disc") && it.contentType == "GAME" }.sortedBy { it.disc }
        assertEquals(3, backend.started.size)
        assertEquals(usa.map { it.id }, backend.started)
        assertEquals(CatalogFixtures.FF7_USA_SIZE, usa.sumOf { it.fileSize })
    }

    @Test
    fun `Get gets the discs the library doesn't have, and says their size`() {
        val usa = versions.default!!
        val discs = usa.discs.sortedBy { it.disc }
        val two = usa.copy(present = setOf(discs[0].fileName, discs[2].fileName))
        val partly = GameVersions(listOf(two) + versions.versions.drop(1), versions.others)
        assertEquals(listOf(discs[1]), GetPlan.files(partly, usa.key))
        val page = StoreState().copy(stack = listOf(Page.GamePage(StoreItem.OfGame(ff7))))
        val s = StoreReducer.reduce(page, StoreInput.VersionsLoaded(ff7.key, partly, null)).state
        assertEquals(ActionState.Get(discs[1].fileSize, "Disc 2"), Actions.of(s.data, StoreItem.OfGame(ff7), two))

        val all = usa.copy(present = discs.map { it.fileName }.toSet())
        assertEquals("all in: Get gets it again", discs, GetPlan.files(GameVersions(listOf(all), emptyList()), usa.key))
    }

    @Test
    fun `a playlist is never started (the installer writes the game's own)`() {
        val withPlaylist = versions.versions + versions.others
        for (v in withPlaylist) {
            assertTrue("${v.key}: no .m3u", GetPlan.files(versions, v.key).none { it.isPlaylist })
            assertEquals(v.discs.size, GetPlan.files(versions, v.key).size)
        }
        assertTrue("a RetroAchievements version has a playlist to leave out", withPlaylist.any { v -> v.files.any { it.isPlaylist } })
    }

    @Test
    fun `the bottom screen's hold-to-Get gets the page's game, and nothing while it downloads`() {
        val s = onPage()
        assertEquals(1, StoreReducer.reduce(s, StoreInput.Tap(TapTarget.Get(StoreItem.idOf(ff7.key)))).effects.count { it is Effect.Get })
        val downloading = StoreReducer.reduce(
            s,
            StoreInput.DownloadsChanged(
                listOf(GameDownload(ff7.key, "Final Fantasy VII (USA) (Disc 1)", DownloadPhase.DOWNLOADING, 0.1f, 1, 10, 0, 0f, emptyList())),
            ),
        ).state
        assertTrue(StoreReducer.reduce(downloading, StoreInput.Press(Button.A)).effects.none { it is Effect.Get })
    }

    @Test
    fun `Cancel stops every file of the game's download`() = runTest {
        val backend = FakeBackend()
        val keys = listOf(
            com.santiifm.milou.data.service.DownloadKey(StoreFixtures.PSX, "Final Fantasy VII (USA) (Disc 1).7z", "GAME"),
            com.santiifm.milou.data.service.DownloadKey(StoreFixtures.PSX, "Final Fantasy VII (USA) (Disc 2).7z", "GAME"),
        )
        var state = StoreReducer.reduce(
            StoreState(),
            StoreInput.DownloadsChanged(listOf(GameDownload(ff7.key, "x", DownloadPhase.DOWNLOADING, 0.1f, 1, 10, 0, 0f, keys))),
        ).state
        StoreController(backend, backgroundScope, { state }, { state = StoreReducer.reduce(state, it).state }).run(Effect.Cancel(ff7.key))
        runCurrent()
        assertEquals(keys, backend.cancelled)
    }
}

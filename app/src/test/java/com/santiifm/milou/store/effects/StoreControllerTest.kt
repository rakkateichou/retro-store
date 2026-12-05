package com.santiifm.milou.store.effects

import com.santiifm.milou.data.model.DownloadItemModel
import com.santiifm.milou.data.model.DownloadStatus
import com.santiifm.milou.store.model.ShelfKind
import com.santiifm.milou.store.model.Shelf
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.state.Effect
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StoreControllerTest {
    private val backend = FakeBackend()
    private var state = StoreState()
    private val inputs = ArrayList<StoreInput>()

    private fun TestScope.controller(): StoreController {
        val c = StoreController(backend, backgroundScope, { state }, { input ->
            inputs += input
            state = StoreReducer.reduce(state, input).state
        })
        c.start()
        runCurrent()
        return c
    }

    @Test
    fun `the store loads at start, the library shelf holding the library's games then its other files`() = runTest {
        val patapon = StoreFixtures.game(StoreFixtures.PSP, "Patapon", owned = true)
        backend.featuredGames = StoreFixtures.featured
        backend.shelfList = listOf(
            Shelf(ShelfKind.CONSOLE, "PlayStation Portable", StoreFixtures.PSP, listOf(patapon)),
            Shelf(ShelfKind.LIBRARY, "In your library", null, listOf(patapon), listOf(StoreFixtures.apotris())),
        )
        controller()
        val loaded = inputs.filterIsInstance<StoreInput.CatalogLoaded>().single()
        assertEquals(listOf("CONSOLE:${StoreFixtures.PSP}", "LIBRARY:In your library"), loaded.shelves.map { it.key })
        val library = loaded.shelves[1].items
        assertEquals(listOf("Patapon", "Apotris"), library.map { it.parts.title })
        assertTrue(library[1] is StoreItem.OfFile)
        assertTrue(state.data.loaded)
    }

    @Test
    fun `a library or catalog change reloads the store, a burst of them once`() = runTest {
        controller()
        assertEquals(1, inputs.count { it is StoreInput.CatalogLoaded })
        repeat(5) { backend.changeFlow.tryEmit(Unit) }
        runCurrent()
        advanceTimeBy(StoreController.RELOAD_GAP_MS * 3)
        runCurrent()
        assertEquals(2, inputs.count { it is StoreInput.CatalogLoaded })
    }

    @Test
    fun `downloads arrive folded by game`() = runTest {
        controller()
        backend.downloadList.value = listOf(
            item("Final Fantasy VII (USA) (Disc 1).7z", DownloadStatus.DOWNLOADING),
            item("Final Fantasy VII (USA) (Disc 2).7z", DownloadStatus.QUEUED),
        )
        runCurrent()
        advanceTimeBy(StoreController.DOWNLOADS_GAP_MS * 2)
        runCurrent()
        val last = inputs.filterIsInstance<StoreInput.DownloadsChanged>().last()
        assertEquals(1, last.downloads.size)
        assertEquals(2, last.downloads.single().files.size)
    }

    @Test
    fun `details load once the cursor rests on a game, not for every game it passes`() = runTest {
        val c = controller()
        val games = (1..5).map { StoreItem.OfGame(StoreFixtures.game(StoreFixtures.PSP, "Game $it")) }
        for (g in games) {
            c.run(Effect.Focus(g))
            advanceTimeBy(StoreController.FOCUS_SETTLE_MS / 3)
        }
        runCurrent()
        assertEquals(0, backend.versionLoads)
        advanceTimeBy(StoreController.FOCUS_SETTLE_MS + 1)
        runCurrent()
        assertEquals(1, backend.versionLoads)
        assertEquals(games.last().game.key, inputs.filterIsInstance<StoreInput.VersionsLoaded>().single().key)
    }

    private fun item(fileName: String, status: DownloadStatus) = DownloadItemModel(
        name = fileName.substringBeforeLast('.'), fileName = fileName, downloadSpeed = 0f, progress = 0f,
        fileSize = 400_000_000L, status = status, consoleId = StoreFixtures.PSX,
    )
}

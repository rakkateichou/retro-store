package com.santiifm.milou.store.effects

import com.santiifm.milou.data.model.DownloadItemModel
import com.santiifm.milou.data.model.DownloadStatus
import com.santiifm.milou.store.model.GameMeta
import com.santiifm.milou.store.model.GameVersions
import com.santiifm.milou.store.model.Version
import com.santiifm.milou.store.model.ShelfKind
import com.santiifm.milou.store.model.Shelf
import com.santiifm.milou.store.model.StoreConsole
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.state.Effect
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreFixtures.GBA
import com.santiifm.milou.store.state.StoreFixtures.PSP
import com.santiifm.milou.store.state.StoreFixtures.PSX
import com.santiifm.milou.store.state.StoreFixtures.SNES
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `catalog changes refresh recommendations in the back stack and forget closed pages`() = runTest {
        controller()
        val previous = StoreFixtures.game(PSX, "Previous")
        val current = StoreFixtures.game(PSP, "Current")
        val closed = StoreFixtures.game(GBA, "Closed")
        val hidden = StoreFixtures.game("steam", "Red Dead Redemption 2")
        val cached = listOf(previous, current, closed).associate { it.key to listOf(hidden) }
        state = state.copy(stack = listOf(previous, current).map { Page.GamePage(StoreItem.OfGame(it)) },
            data = state.data.copy(similar = cached))

        backend.changeFlow.tryEmit(Unit)
        advanceTimeBy(StoreController.RELOAD_GAP_MS + 1)
        runCurrent()
        assertEquals(setOf(previous.key, current.key), state.data.similar.keys)
        assertTrue(state.data.similar.values.all { it.isEmpty() })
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

    @Test
    fun `the game the cursor rests on gets its details, also when the effect of the game it left runs last`() = runTest {
        val a = StoreFixtures.game(PSP, "Patapon")
        val b = StoreFixtures.game(PSP, "LocoRoco")
        backend.shelfList = listOf(Shelf(ShelfKind.CONSOLE, "PlayStation Portable", PSP, listOf(a, b)))
        val c = controller()
        state = StoreReducer.reduce(state, StoreInput.VersionsLoaded(a.key, GameVersions(emptyList(), emptyList()), null)).state
        state = StoreReducer.reduce(state, StoreInput.Press(com.santiifm.milou.store.state.Button.RIGHT)).state
        assertEquals("LocoRoco", StoreReducer.current(state)?.parts?.title)

        // The pad's Focus(LocoRoco) on the main thread, then an IO input's Focus(Patapon), reduced before it, runs.
        c.run(Effect.Focus(StoreItem.OfGame(b)))
        c.run(Effect.Focus(StoreItem.OfGame(a)))
        advanceTimeBy(StoreController.FOCUS_SETTLE_MS + 1)
        runCurrent()
        assertEquals(listOf(b.key), inputs.filterIsInstance<StoreInput.VersionsLoaded>().map { it.key })
    }

    @Test
    fun `a Focus of a game the cursor has left loads the game it rests on instead`() = runTest {
        val a = StoreFixtures.game(PSP, "Patapon")
        val b = StoreFixtures.game(PSP, "LocoRoco")
        backend.shelfList = listOf(Shelf(ShelfKind.CONSOLE, "PlayStation Portable", PSP, listOf(a, b)))
        val c = controller()
        state = StoreReducer.reduce(state, StoreInput.Press(com.santiifm.milou.store.state.Button.RIGHT)).state
        c.run(Effect.Focus(StoreItem.OfGame(b)))
        c.run(Effect.Focus(StoreItem.OfGame(a)))
        advanceTimeBy(StoreController.FOCUS_SETTLE_MS + 1)
        runCurrent()
        assertEquals(listOf(b.key), inputs.filterIsInstance<StoreInput.VersionsLoaded>().map { it.key })
    }

    @Test
    fun `each console's facts are asked for once, one console at a time, the featured games' consoles first`() = runTest {
        backend.featuredGames = listOf(StoreFixtures.game(SNES, "Chrono Trigger"), StoreFixtures.game(PSP, "LocoRoco"))
        backend.shelfList = listOf(
            Shelf(ShelfKind.FEATURED, "Featured", null, backend.featuredGames),
            Shelf(ShelfKind.CONSOLE, "PlayStation Portable", PSP, listOf(StoreFixtures.game(PSP, "Patapon"))),
            Shelf(ShelfKind.CONSOLE, "Game Boy Advance", GBA, listOf(StoreFixtures.game(GBA, "Golden Sun"))),
        )
        backend.consoleList = listOf(console(PSP), console(GBA), console(PSX), console(SNES))
        backend.ensureMs = 1_000
        controller()
        assertEquals("the first console at once", listOf(SNES), backend.ensured)

        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(listOf(SNES, PSP, GBA, PSX), backend.ensured)
        assertEquals("one at a time", 1, backend.mostEnsuring)

        // A library change reloads the store: the consoles were asked for already.
        backend.changeFlow.tryEmit(Unit)
        advanceTimeBy(StoreController.RELOAD_GAP_MS * 3)
        runCurrent()
        assertEquals(2, inputs.count { it is StoreInput.CatalogLoaded })
        assertEquals(listOf(SNES, PSP, GBA, PSX), backend.ensured)
    }

    @Test
    fun `the console of a page that opens or of the game under the cursor is asked for next, and only once`() = runTest {
        backend.shelfList = listOf(
            Shelf(ShelfKind.CONSOLE, "PlayStation Portable", PSP, listOf(StoreFixtures.game(PSP, "Patapon"))),
            Shelf(ShelfKind.CONSOLE, "Super Nintendo", SNES, listOf(StoreFixtures.game(SNES, "EarthBound"))),
        )
        backend.ensureMs = 1_000
        val c = controller()
        assertEquals(listOf(PSP), backend.ensured)
        c.run(Effect.LoadConsole(PSX, 0))
        c.run(Effect.Focus(StoreItem.OfGame(StoreFixtures.game(GBA, "Golden Sun"))))
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(listOf(PSP, GBA, PSX, SNES), backend.ensured)

        c.run(Effect.LoadVersions(StoreFixtures.game(SNES, "Chrono Trigger").key))
        c.run(Effect.Focus(StoreItem.OfGame(StoreFixtures.game(PSP, "LocoRoco"))))
        c.run(Effect.LoadConsole(PSX, 60))
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(listOf(PSP, GBA, PSX, SNES), backend.ensured)
    }

    @Test
    fun `the facts of every game the store shows load, and again when they change`() = runTest {
        val chrono = StoreFixtures.game(SNES, "Chrono Trigger")
        val patapon = StoreFixtures.game(PSP, "Patapon")
        val goldenSun = StoreFixtures.game(GBA, "Golden Sun", owned = true)
        val apeEscape = StoreFixtures.game(PSX, "Ape Escape")
        val spyro = StoreFixtures.game(PSX, "Spyro the Dragon")
        backend.featuredGames = listOf(chrono)
        backend.shelfList = listOf(Shelf(ShelfKind.CONSOLE, "PlayStation Portable", PSP, listOf(patapon)))
        backend.libraryGames = listOf(goldenSun)
        backend.consoleGames = { if (it == PSX) listOf(apeEscape) else emptyList() }
        backend.searchResults = { listOf(spyro) }
        backend.metaOf[chrono.key] = GameMeta(genre = "Role-Playing")
        backend.metaOf[patapon.key] = GameMeta(genre = "Music")
        backend.metaOf[goldenSun.key] = GameMeta(year = "2001")
        val c = controller()
        assertEquals(setOf(chrono.key, patapon.key, goldenSun.key), state.data.meta.keys)

        c.run(Effect.LoadConsole(PSX, 0))
        c.run(Effect.Search("spyro"))
        advanceTimeBy(StoreController.SEARCH_SETTLE_MS + 1)
        runCurrent()
        assertEquals("nothing known of them yet", setOf(chrono.key, patapon.key, goldenSun.key), state.data.meta.keys)

        // The PlayStation's index is imported: a facts change, and the console page and the search have their facts.
        val loads = inputs.count { it is StoreInput.CatalogLoaded }
        backend.metaOf[apeEscape.key] = GameMeta(year = "1999")
        backend.metaOf[spyro.key] = GameMeta(year = "1998")
        backend.metaChangeFlow.tryEmit(Unit)
        advanceTimeBy(StoreController.RELOAD_GAP_MS * 3)
        runCurrent()
        assertEquals("1999", state.data.meta[apeEscape.key]?.year)
        assertEquals("1998", state.data.meta[spyro.key]?.year)
        assertEquals("the shelves aren't loaded again for it", loads, inputs.count { it is StoreInput.CatalogLoaded })
    }

    @Test
    fun `an import that brings other featured games loads the store again, a burst of imports the facts once`() = runTest {
        val chrono = StoreFixtures.game(SNES, "Chrono Trigger")
        val loco = StoreFixtures.game(PSP, "LocoRoco")
        backend.featuredGames = listOf(chrono)
        controller()
        assertEquals(1, inputs.count { it is StoreInput.CatalogLoaded })

        repeat(5) { backend.metaChangeFlow.tryEmit(Unit) }
        advanceTimeBy(StoreController.RELOAD_GAP_MS * 3)
        runCurrent()
        assertEquals("the same featured games: no reload", 1, inputs.count { it is StoreInput.CatalogLoaded })
        assertTrue("the facts, at most twice for the burst", inputs.count { it is StoreInput.MetaLoaded } <= 3)

        backend.featuredGames = listOf(chrono, loco) // LocoRoco's rating came with the PSP's index
        backend.metaChangeFlow.tryEmit(Unit)
        advanceTimeBy(StoreController.RELOAD_GAP_MS * 3)
        runCurrent()
        assertEquals(2, inputs.count { it is StoreInput.CatalogLoaded })
        assertEquals(listOf(chrono.key, loco.key), state.data.featured.map { it.key })
    }

    @Test
    fun `a console page and a search bring their games' facts`() = runTest {
        val apeEscape = StoreFixtures.game(PSX, "Ape Escape")
        val spyro = StoreFixtures.game(PSX, "Spyro the Dragon")
        backend.consoleGames = { if (it == PSX) listOf(apeEscape) else emptyList() }
        backend.searchResults = { listOf(spyro) }
        backend.metaOf[apeEscape.key] = GameMeta(year = "1999")
        backend.metaOf[spyro.key] = GameMeta(year = "1998")
        val c = controller()
        c.run(Effect.LoadConsole(PSX, 0))
        c.run(Effect.Search("spyro"))
        advanceTimeBy(StoreController.SEARCH_SETTLE_MS + 1)
        runCurrent()
        assertEquals("1999", state.data.meta[apeEscape.key]?.year)
        assertEquals("1998", state.data.meta[spyro.key]?.year)
    }

    @Test
    fun `after a change, the open pages and the game under the cursor load their versions again, the rest when they show`() = runTest {
        val patapon = StoreFixtures.game(PSP, "Patapon")
        val loco = StoreFixtures.game(PSP, "LocoRoco")
        fun versions(title: String, inLibrary: Boolean) = GameVersions(
            listOf(Version("$title (USA)", "USA", listOf("USA"), emptyList(), null, 0, "GAME", emptyList(), 1L, false, inLibrary)),
            emptyList(),
        )
        backend.versionsOf[patapon.key] = versions("Patapon", inLibrary = true)
        backend.versionsOf[loco.key] = versions("LocoRoco", inLibrary = true)
        val c = controller()
        c.run(Effect.LoadVersions(patapon.key))
        c.run(Effect.LoadVersions(loco.key))
        runCurrent()
        assertEquals(setOf(patapon.key, loco.key), state.data.versions.keys)
        state = state.copy(stack = listOf(Page.GamePage(StoreItem.OfGame(patapon))))

        // Both are removed from the library.
        backend.versionsOf[patapon.key] = versions("Patapon", inLibrary = false)
        backend.versionsOf[loco.key] = versions("LocoRoco", inLibrary = false)
        backend.changeFlow.tryEmit(Unit)
        advanceTimeBy(StoreController.RELOAD_GAP_MS * 3)
        runCurrent()
        assertEquals("the open page's, at once", false, state.data.versions[patapon.key]?.default?.inLibrary)
        assertEquals("the other's, once it shows", setOf(patapon.key), state.data.versions.keys)
        assertEquals(3, backend.versionLoads)

        state = state.copy(stack = emptyList()) // back from Patapon's page, to LocoRoco (a Focus is the cursor's game)
        c.run(Effect.Focus(StoreItem.OfGame(loco)))
        advanceTimeBy(StoreController.FOCUS_SETTLE_MS + 1)
        runCurrent()
        assertEquals(false, state.data.versions[loco.key]?.default?.inLibrary)
    }

    @Test
    fun `after a change, the open console page and search load again, the other consoles' pages when they open`() = runTest {
        val ape = StoreFixtures.game(PSX, "Ape Escape")
        val patapon = StoreFixtures.game(PSP, "Patapon")
        // PlayStation has more games than a page: two pages are loaded.
        var psx = listOf(ape) + (1..129).map { StoreFixtures.game(PSX, "Game %03d".format(it)) }
        var found = listOf(ape)
        backend.consoleGames = { when (it) { PSX -> psx; PSP -> listOf(patapon); else -> emptyList() } }
        backend.searchResults = { found }
        val c = controller()
        c.run(Effect.LoadConsole(PSP, 0))
        c.run(Effect.LoadConsole(PSX, 0))
        runCurrent()
        c.run(Effect.LoadConsole(PSX, StoreController.CONSOLE_PAGE))
        c.run(Effect.Search("ape"))
        advanceTimeBy(StoreController.SEARCH_SETTLE_MS + 1)
        runCurrent()
        assertEquals(2 * StoreController.CONSOLE_PAGE, state.data.consolePages[PSX]?.games?.size)
        state = state.copy(stack = listOf(Page.SearchPage("ape"), Page.ConsolePage(PSX)))

        // Ape Escape is installed, and Refresh catalog brings a game that sorts first.
        val owned = ape.copy(owned = true)
        val abe = StoreFixtures.game(PSX, "Abe's Oddysee")
        psx = listOf(abe, owned) + psx.drop(1)
        found = listOf(owned)
        backend.changeFlow.tryEmit(Unit)
        advanceTimeBy(StoreController.RELOAD_GAP_MS * 3)
        runCurrent()

        val page = state.data.consolePages[PSX]!!
        assertEquals("as many games as it had, from the start", psx.take(2 * StoreController.CONSOLE_PAGE), page.games)
        assertFalse(page.complete)
        assertEquals(listOf(owned), state.data.search?.items?.map { (it as StoreItem.OfGame).game })
        assertFalse("PlayStation Portable's page loads again when it opens", PSP in state.data.consolePages)
    }

    private fun console(id: String) = StoreConsole(id, id, id, 10)

    private fun item(fileName: String, status: DownloadStatus) = DownloadItemModel(
        name = fileName.substringBeforeLast('.'), fileName = fileName, downloadSpeed = 0f, progress = 0f,
        fileSize = 400_000_000L, status = status, consoleId = StoreFixtures.PSX,
    )
}

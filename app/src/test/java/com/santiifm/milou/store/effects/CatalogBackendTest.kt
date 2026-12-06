package com.santiifm.milou.store.effects

import android.content.pm.PackageInfo
import com.santiifm.milou.core.install.RemovalPlan
import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.data.library.Cocoon
import com.santiifm.milou.data.library.LibraryTestKit
import com.santiifm.milou.data.library.RemovalResult
import com.santiifm.milou.data.local.entity.InstallEntity
import com.santiifm.milou.data.local.entity.InstallFileEntity
import com.santiifm.milou.store.catalog.GameCatalog
import com.santiifm.milou.store.catalog.StoreGamesBuilder
import com.santiifm.milou.store.catalog.StoreBuildEntity
import com.santiifm.milou.store.catalog.StoreGameEntity
import com.santiifm.milou.store.meta.GameMetaEntity
import com.santiifm.milou.store.meta.GameMetaImportEntity
import com.santiifm.milou.store.model.GameFacts
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.GameMeta
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.state.RemoveFlow
import com.santiifm.milou.store.state.StoreData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** [CatalogBackend] over an in-memory database and a library in a temporary folder, without the download service. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CatalogBackendTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var kit: LibraryTestKit
    private val metaSource = RatedSource()
    private lateinit var backend: CatalogBackend

    @Before
    fun setUp() {
        kit = LibraryTestKit(RuntimeEnvironment.getApplication(), tmp.root)
        kit.consoles(PSP, SNES, DS, PSX)
        val db = kit.db
        backend = CatalogBackend(
            catalog = GameCatalog(db.storeGamesDao()),
            featuredList = FeaturedList(kit.app),
            metaSource = metaSource,
            db = db,
            browseDao = db.browseDao(),
            installs = InstallFacts(db.libraryDao(), db.consoleDao(), kit.locator, kit.settings, kit.fs),
            downloadService = { error("the catalog's side needs no downloads") },
            removals = { StoreRemovals(kit.remover, kit.locator, kit.app) },
        )
    }

    @After
    fun tearDown() = kit.close()

    @Test
    fun `Featured is the curated games the catalog has, then the most rated, one of each title`() = runBlocking {
        val extras = (1..30).map { "Rated %02d".format(it) }
        storeGames(PSP, "WipEout Pure", "LocoRoco", "Patapon", "Dante's Inferno", *extras.toTypedArray())
        storeGames(SNES, "Chrono Trigger")
        storeGames(DS, "Chrono Trigger")
        metaSource.rated = listOf(key(PSP, "locoroco"), key(DS, "chrono trigger"), key(PSP, "dante's inferno")) +
            extras.map { key(PSP, it.lowercase()) }

        val featured = backend.featured().map { it.key }

        assertEquals(
            "the curated ones in the list's order (Chrono Trigger once, the SNES one), then the most rated",
            listOf(key(PSP, "wipeout pure"), key(SNES, "chrono trigger"), key(PSP, "locoroco"), key(PSP, "patapon"),
                key(PSP, "dante's inferno")) + extras.take(19).map { key(PSP, it.lowercase()) },
            featured,
        )
        assertEquals(CatalogBackend.FEATURED_MAX, featured.size)

        metaSource.rated = emptyList()
        assertEquals(
            "without the media index, the curated ones",
            listOf(key(PSP, "wipeout pure"), key(SNES, "chrono trigger"), key(PSP, "locoroco"), key(PSP, "patapon")),
            backend.featured().map { it.key },
        )
    }

    @Test
    fun `an import of a console's facts is a facts change the store follows, not a catalog one`() = runBlocking {
        storeGames(PSP, "LocoRoco")
        val changes = Channel<Unit>(Channel.UNLIMITED)
        val catalog = Channel<Unit>(Channel.UNLIMITED)
        val watching = launch(Dispatchers.IO) { backend.metaChanges.collect { changes.send(Unit) } }
        val watchingCatalog = launch(Dispatchers.IO) { backend.changes.collect { catalog.send(Unit) } }
        try {
            withTimeout(5_000) { changes.receive() } // the state it starts from
            withTimeout(5_000) { catalog.receive() }
            kit.db.gameMetaDao().replaceConsole(
                PSP,
                listOf(
                    GameMetaEntity(PSP, "locoroco", 7094, "|Platform|", 2006, null, null, 1, null, null, "", null, null, 40),
                ),
                GameMetaImportEntity(PSP, "psp", "sha", 1, "https://images.launchbox-app.com/", 1, 1),
            )
            withTimeout(5_000) { changes.receive() }
            delay(300)
            assertTrue("the shelves don't reload for it", catalog.tryReceive().isFailure)
        } finally {
            watching.cancel()
            watchingCatalog.cancel()
        }
    }

    @Test
    fun `a version is in the library when all of it is, and the facts say where`() = runBlocking {
        val discs = (1..2).map { kit.catalog(PSX, "Final Fantasy IX (USA) (Disc $it).zip") }
        StoreGamesBuilder(kit.db.storeGamesDao()).rebuildStale()
        val ff9 = key(PSX, "final fantasy ix")
        fun install(n: Int) = kit.install(discs[n - 1], kit.zip("Final Fantasy IX (USA) (Disc $n).zip", "FF9 (Disc $n).chd" to 64))

        install(1)
        var versions = backend.versions(ff9)
        assertFalse(versions.default!!.inLibrary)
        assertEquals(GameFacts("ROMs/psx/Final Fantasy IX (USA)", emptyMap(), mapOf("Final Fantasy IX (USA)" to "ROMs/psx/Final Fantasy IX (USA)")),
            backend.facts(ff9, versions))

        install(2)
        versions = backend.versions(ff9)
        assertTrue(versions.default!!.inLibrary)
        assertEquals(mapOf("Final Fantasy IX (USA)" to "ROMs/psx/Final Fantasy IX (USA)"), backend.facts(ff9, versions).installed)
    }

    @Test
    fun `an install's record or its files changing is a change the store follows`() = runBlocking {
        val changes = Channel<Unit>(Channel.UNLIMITED)
        val watching = launch(Dispatchers.IO) { backend.changes.collect { changes.send(Unit) } }
        try {
            withTimeout(5_000) { changes.receive() } // the state it starts from
            val dao = kit.db.libraryDao()
            dao.putInstall(InstallEntity(PSX, "Game (USA).zip", "", 1, InstallEntity.REMOVING))
            withTimeout(5_000) { changes.receive() }
            dao.putInstallFiles(listOf(InstallFileEntity(PSX, "Game (USA).zip", "/x/Game (USA).chd", "/x/game (usa).chd", 1, "ROM")))
            withTimeout(5_000) { changes.receive() }
        } finally {
            watching.cancel()
        }
    }

    @Test
    fun `each console says where its games go, as the library maps it`() = runBlocking {
        kit.consoles(VITA, PACKS)
        storeGames(PSP, "LocoRoco")
        storeGames(SNES, "Chrono Trigger")
        storeGames(VITA, "Gravity Rush")
        storeGames(PACKS, "Pack")
        kit.settings.setPlatformOverride(PSP, "my psp")
        kit.locator.forget()
        val folders = backend.consoles().associate { it.id to it.installsTo }
        assertEquals(
            "the owner's folder, the platform's, none for the emulator's own, the download folder without a platform",
            mapOf(PSP to "ROMs/my psp", SNES to "ROMs/snes", VITA to null, PACKS to kit.locator.fallbackDir(PACKS).invariantSeparatorsPath),
            folders,
        )
    }

    @Test
    fun `Remove on a store game plans by its catalog title, says Cocoon's line once Cocoon is there, and removes it`() = runBlocking {
        val name = "Legend of Heroes, The - Trails in the Sky (USA)"
        val file = kit.catalog(PSP, "$name.zip")
        kit.install(file, kit.zip("$name.zip", "Trails.iso" to 64))
        StoreGamesBuilder(kit.db.storeGamesDao()).rebuildStale()
        val game = backend.library().single()
        assertEquals("The Legend of Heroes - Trails in the Sky", game.displayTitle)

        val plan = backend.planRemoval(RemoveFlow.scopeOf(StoreData(), StoreItem.OfGame(game)))
        assertEquals(listOf("psp/$name.iso"), kit.rels(plan.present.map { it.path }))
        val summary = backend.removalSummary(plan)
        assertEquals("1 file · 64 B", summary.goes)
        assertEquals(listOf("ROMs/psp/$name.iso"), summary.paths)
        assertEquals("Saves stay.", summary.kept.first())
        assertFalse(Cocoon.REMOVAL_NOTE in summary.notes)
        shadowOf(kit.app.packageManager).installPackage(PackageInfo().apply { packageName = Cocoon.PACKAGE })
        assertTrue(Cocoon.REMOVAL_NOTE in backend.removalSummary(plan).notes)

        assertTrue(backend.remove(plan) is RemovalResult.Removed)
        assertFalse(File(kit.roms, "psp/$name.iso").exists())
        assertFalse(backend.versions(game.key).default!!.inLibrary)
    }

    @Test
    fun `a PS Vita game left in Vita3K for want of the grant points to the store's own settings for it`() = runBlocking {
        val plan = RemovalPlan(
            RemovalScope.Title(VITA, "Gravity Rush"), "Gravity Rush", listOf("Gravity Rush (USA).zip"),
            emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), null, inStore = true, appDataStays = true,
        )
        assertTrue(
            "The game itself stays in Vita3K: allow Vita3K's storage in Settings (Start) > Access to remove it too." in
                backend.removalSummary(plan).notes,
        )
    }

    private fun key(consoleId: String, titleKey: String) = GameKey(consoleId, titleKey)

    private suspend fun storeGames(consoleId: String, vararg titles: String) {
        val games = titles.mapIndexed { i, title ->
            StoreGameEntity(consoleId, title.lowercase(), title, title, i + 1L, "|USA|", 1, 0, 1, 1, 0, false)
        }
        kit.db.storeGamesDao().replaceConsole(
            consoleId, games, emptyList(), StoreBuildEntity(consoleId, titles.size, titles.size.toLong(), 1, 1),
        )
    }

    /** The media index's popularity, as the test sets it. */
    private class RatedSource : StoreMetaSource {
        var rated: List<GameKey> = emptyList()
        override suspend fun ensure(consoleId: String) = Unit
        override suspend fun meta(keys: Collection<GameKey>): Map<GameKey, GameMeta> = emptyMap()
        override suspend fun mostRated(limit: Int) = rated.take(limit)
        override suspend fun search(query: String, limit: Int): List<GameKey> = emptyList()
    }

    private companion object {
        const val PSP = "sony_playstation_portable"
        const val SNES = "nintendo_super_nintendo_entertainment_system"
        const val DS = "nintendo_nintendo_ds"
        const val PSX = "sony_playstation"
        const val VITA = "sony_playstation_vita"
        const val PACKS = "x_proper_romsets"
    }
}

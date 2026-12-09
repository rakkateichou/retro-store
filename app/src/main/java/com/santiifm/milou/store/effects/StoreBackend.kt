package com.santiifm.milou.store.effects

import com.santiifm.milou.store.model.ConsoleBrowse
import com.santiifm.milou.core.install.RemovalPlan
import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.data.library.RemovalResult
import com.santiifm.milou.data.local.MilouDatabase
import com.santiifm.milou.data.local.dao.BrowseDao
import com.santiifm.milou.data.model.DownloadItemModel
import com.santiifm.milou.data.service.DownloadKey
import com.santiifm.milou.data.service.DownloadService
import com.santiifm.milou.store.catalog.GameCatalog
import com.santiifm.milou.store.model.Game
import com.santiifm.milou.store.model.GameDlc
import com.santiifm.milou.store.model.GameFacts
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.GameMeta
import com.santiifm.milou.store.model.GameVersions
import com.santiifm.milou.store.model.LibraryFile
import com.santiifm.milou.store.model.Shelf
import com.santiifm.milou.store.model.StoreConsole
import com.santiifm.milou.store.model.RemovalSummary
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the store's effects read and start: the catalog, the library, the downloads. An interface so the controller is
 * tested without a database or a download service.
 */
interface StoreBackend {
    /** Featured opens with a rotating platform pick and mixes in curated and popular games. */
    suspend fun featured(seed: Long = 0L): List<Game>

    /** The Store tab's shelves, the Featured shelf holding [featured]. */
    suspend fun shelves(featured: List<GameKey>, seed: Long = 0L): List<Shelf>

    suspend fun consoles(): List<StoreConsole>

    /** The library's store games, newest first. */
    suspend fun library(): List<Game>

    /** The library's files that aren't store games (Apotris). */
    suspend fun libraryFiles(): List<LibraryFile>

    /** Emits when the catalog or the library changed (a scan, an install, a removal), and once at the start. */
    val changes: Flow<Unit>

    /**
     * Emits when the games' facts changed (a console's media index import), and once at the start. Apart from
     * [changes]: an import touches no shelf, only what is known of the games on them (and the most rated).
     */
    val metaChanges: Flow<Unit>

    /** The download list, as the download service has it. */
    val downloads: Flow<List<DownloadItemModel>>

    /** The game's versions, [com.santiifm.milou.store.model.Version.inLibrary] when the library has all of one. */
    suspend fun versions(key: GameKey): GameVersions

    /** The games [keys] made from other titles of a game are keys of ([GameCatalog.canonicalKeys]); the rest are left out. */
    suspend fun canonicalKeys(keys: Collection<GameKey>): Map<GameKey, GameKey> = emptyMap()

    /** Where the game's versions install and where the library has them. */
    suspend fun facts(key: GameKey, versions: GameVersions): GameFacts

    suspend fun meta(keys: Collection<GameKey>): Map<GameKey, GameMeta>

    /**
     * Has the media index fetch and import [consoleId]'s facts if they are missing or old: when the console's games
     * first show in the store. A change comes back through [changes].
     */
    suspend fun ensureMeta(consoleId: String)

    suspend fun consolePage(consoleId: String, from: Int, limit: Int, browse: ConsoleBrowse = ConsoleBrowse()): List<Game>

    suspend fun search(query: String): List<Game>

    /** Games whose genre or developer matches [query] (from the media index; none until it is there). */
    suspend fun metaSearch(query: String): List<Game>

    /** Games like [key], for its page's bottom screen (from the media index; none until it is there). */
    suspend fun similar(key: GameKey): List<Game> = emptyList()

    /** Starts the downloads of catalog files, by `downloadable_files` id, in this order. */
    suspend fun start(fileIds: List<Long>)

    fun cancel(files: List<DownloadKey>)

    /** What removing [scope] from the library would do (#24), for the owner to confirm. */
    suspend fun planRemoval(scope: RemovalScope): RemovalPlan

    /** Removes what the owner confirmed: [RemovalResult.Changed] when the library changed since [plan]. */
    suspend fun remove(plan: RemovalPlan): RemovalResult

    /** What the confirmation says of [plan]. */
    suspend fun removalSummary(plan: RemovalPlan): RemovalSummary

    /** A PS Vita game's DLC by version ([StoreDlc]); null for other games, and for a game with none. */
    suspend fun dlc(key: GameKey, versions: GameVersions): GameDlc? = null

    /** Starts the download of a PS Vita DLC, which then goes into Vita3K. */
    suspend fun startDlc(consoleId: String, contentId: String) {}
}

@Singleton
class CatalogBackend @Inject constructor(
    private val catalog: GameCatalog,
    private val featuredList: FeaturedList,
    private val metaSource: StoreMetaSource,
    private val db: MilouDatabase,
    private val browseDao: BrowseDao,
    private val installs: InstallFacts,
    /** Lazily: the catalog's side is used (and tested) without the downloads. */
    private val downloadService: dagger.Lazy<DownloadService>,
    /** Lazily, as the downloads: the remover reaches the download service. */
    private val removals: dagger.Lazy<StoreRemovals>,
    /** Lazily, as the downloads: PS Vita DLC reach Vita3K's storage and the download service. */
    private val dlc: dagger.Lazy<StoreDlc> = dagger.Lazy { error("no PS Vita DLC here") },
) : StoreBackend {
    override suspend fun featured(seed: Long): List<Game> {
        val rotating = catalog.featuredSample(seed, FEATURED_MAX)
        val curated = catalog.recommendedGames(featuredList.keys)
        val rated = catalog.recommendedGames(metaSource.mostRated(FEATURED_MAX * 2))
        val highlights = GameCatalog.interleave(listOf(curated, rated), curated.size + rated.size)
        return pickFeatured(GameCatalog.interleave(listOf(rotating, highlights), rotating.size + highlights.size))
    }

    override suspend fun shelves(featured: List<GameKey>, seed: Long): List<Shelf> = catalog.shelves(featured, seed = seed)

    /** The consoles, each with where its games go as the library maps it. */
    override suspend fun consoles(): List<StoreConsole> =
        catalog.consoles().map { it.copy(installsTo = if (it.id == "steam") "GameNative" else installs.consoleFolder(it.id)) }

    override suspend fun library(): List<Game> = catalog.library()

    override suspend fun libraryFiles(): List<LibraryFile> = catalog.libraryFiles()

    override val changes: Flow<Unit> = merge(
        db.invalidationTracker.createFlow(STORE_GAMES, LIBRARY_ENTRIES, INSTALLS, INSTALL_FILES).map { },
        catalog.recommendationChanges,
    )

    override val metaChanges: Flow<Unit> = db.invalidationTracker.createFlow(GAME_META).map { }

    override val downloads: Flow<List<DownloadItemModel>> get() = downloadService.get().downloads

    /** A version is in the library when all of it is, by its installs ([InstallFacts]), not when a file of it is. */
    override suspend fun versions(key: GameKey): GameVersions = if (key.consoleId == "steam") catalog.versions(key) else installs.mark(key.consoleId, catalog.versions(key))

    override suspend fun canonicalKeys(keys: Collection<GameKey>): Map<GameKey, GameKey> = catalog.canonicalKeys(keys)

    override suspend fun facts(key: GameKey, versions: GameVersions): GameFacts = if (key.consoleId == "steam")
        GameFacts("GameNative", versions.versions.filter { it.inLibrary }.associate { it.key to "GameNative" })
    else installs.of(key.consoleId, versions)

    override suspend fun meta(keys: Collection<GameKey>): Map<GameKey, GameMeta> = metaSource.meta(keys)

    override suspend fun ensureMeta(consoleId: String) = metaSource.ensure(consoleId)

    override suspend fun consolePage(consoleId: String, from: Int, limit: Int, browse: ConsoleBrowse): List<Game> =
        catalog.consolePage(consoleId, from, limit, browse)

    override suspend fun search(query: String): List<Game> = catalog.search(query)

    override suspend fun metaSearch(query: String): List<Game> = catalog.games(metaSource.search(query, META_SEARCH_MAX))

    override suspend fun similar(key: GameKey): List<Game> = catalog.similar(key)

    override suspend fun start(fileIds: List<Long>) {
        for (id in fileIds) browseDao.byId(id)?.let { downloadService.get().startDownload(it) }
    }

    override fun cancel(files: List<DownloadKey>) = files.forEach { downloadService.get().cancelDownload(it) }

    override suspend fun planRemoval(scope: RemovalScope): RemovalPlan = removals.get().plan(scope)

    override suspend fun remove(plan: RemovalPlan): RemovalResult = removals.get().remove(plan)

    override suspend fun removalSummary(plan: RemovalPlan): RemovalSummary = removals.get().summary(plan)

    override suspend fun dlc(key: GameKey, versions: GameVersions): GameDlc? = dlc.get().of(key.consoleId, versions)

    override suspend fun startDlc(consoleId: String, contentId: String) = dlc.get().start(consoleId, contentId)

    companion object {
        /** The number of games on the Featured shelf. */
        const val FEATURED_MAX = 24
        const val META_SEARCH_MAX = 60
        const val STORE_GAMES = "store_games"
        const val LIBRARY_ENTRIES = "library_entries"
        const val INSTALLS = "installs"
        const val INSTALL_FILES = "install_files"
        const val GAME_META = "game_meta"

        /**
         * Keep the first appearance of a title across its ports.
         */
        fun pickFeatured(games: List<Game>, max: Int = FEATURED_MAX): List<Game> {
            val seen = HashSet<String>()
            return games.filter { seen.add(it.key.titleKey) }.take(max)
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class StoreBackendModule {
    @Binds
    abstract fun bindStoreBackend(impl: CatalogBackend): StoreBackend
}

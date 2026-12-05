package com.santiifm.milou.store.effects

import com.santiifm.milou.data.library.LibraryLocator
import com.santiifm.milou.data.local.MilouDatabase
import com.santiifm.milou.data.local.dao.BrowseDao
import com.santiifm.milou.data.local.dao.LibraryDao
import com.santiifm.milou.data.model.DownloadItemModel
import com.santiifm.milou.data.service.DownloadKey
import com.santiifm.milou.data.service.DownloadService
import com.santiifm.milou.store.catalog.GameCatalog
import com.santiifm.milou.store.model.Game
import com.santiifm.milou.store.model.GameFacts
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.GameMeta
import com.santiifm.milou.store.model.GameVersions
import com.santiifm.milou.store.model.LibraryFile
import com.santiifm.milou.store.model.Shelf
import com.santiifm.milou.store.model.StoreConsole
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the store's effects read and start: the catalog, the library, the downloads. An interface so the controller is
 * tested without a database or a download service.
 */
interface StoreBackend {
    /** The featured games, in order: the curated list, then the most rated (once the media index has some). */
    suspend fun featured(): List<Game>

    /** The Store tab's shelves, the Featured shelf holding [featured]. */
    suspend fun shelves(featured: List<GameKey>): List<Shelf>

    suspend fun consoles(): List<StoreConsole>

    /** The library's store games, newest first. */
    suspend fun library(): List<Game>

    /** The library's files that aren't store games (Apotris). */
    suspend fun libraryFiles(): List<LibraryFile>

    /** Emits when the catalog, the library or the games' facts changed (a scan, an install, a media index import). */
    val changes: Flow<Unit>

    /** The download list, as the download service has it. */
    val downloads: Flow<List<DownloadItemModel>>

    suspend fun versions(key: GameKey): GameVersions

    /** Where the game installs and where the library has its versions. */
    suspend fun facts(key: GameKey, versions: GameVersions): GameFacts

    suspend fun meta(keys: Collection<GameKey>): Map<GameKey, GameMeta>

    /**
     * Has the media index fetch and import [consoleId]'s facts if they are missing or old: when the console's games
     * first show in the store. A change comes back through [changes].
     */
    suspend fun ensureMeta(consoleId: String)

    suspend fun consolePage(consoleId: String, from: Int, limit: Int): List<Game>

    suspend fun search(query: String): List<Game>

    /** Games whose genre or developer matches [query] (from the media index; none until it is there). */
    suspend fun metaSearch(query: String): List<Game>

    /** Starts the downloads of catalog files, by `downloadable_files` id, in this order. */
    suspend fun start(fileIds: List<Long>)

    fun cancel(files: List<DownloadKey>)
}

@Singleton
class CatalogBackend @Inject constructor(
    private val catalog: GameCatalog,
    private val featuredList: FeaturedList,
    private val metaSource: StoreMetaSource,
    private val db: MilouDatabase,
    private val browseDao: BrowseDao,
    private val libraryDao: LibraryDao,
    private val locator: LibraryLocator,
    /** Lazily: the catalog's side is used (and tested) without the downloads. */
    private val downloadService: dagger.Lazy<DownloadService>,
) : StoreBackend {
    override suspend fun featured(): List<Game> {
        val curated = featuredList.keys
        // More than the room after the curated games: some are curated already, or another console's copy of a title.
        val rated = metaSource.mostRated(FEATURED_MAX * 2)
        return pickFeatured(catalog.games((curated + rated).distinct()))
    }

    override suspend fun shelves(featured: List<GameKey>): List<Shelf> = catalog.shelves(featured)

    override suspend fun consoles(): List<StoreConsole> = catalog.consoles()

    override suspend fun library(): List<Game> = catalog.library()

    override suspend fun libraryFiles(): List<LibraryFile> = catalog.libraryFiles()

    override val changes: Flow<Unit> =
        db.invalidationTracker.createFlow(STORE_GAMES, LIBRARY_ENTRIES, GAME_META).map { }

    override val downloads: Flow<List<DownloadItemModel>> get() = downloadService.get().downloads

    override suspend fun versions(key: GameKey): GameVersions = catalog.versions(key)

    override suspend fun facts(key: GameKey, versions: GameVersions): GameFacts {
        val root = locator.root()
        val platform = locator.platformFor(key.consoleId)
        val base = root.parentFile ?: root
        val installsTo = platform?.let { relative(base, File(root, it.id)) }
        val installed = HashMap<String, String>()
        for (v in versions.versions + versions.others) {
            val names = (v.files.map { it.nameKey } + v.key.lowercase()).distinct()
            val entry = names.firstNotNullOfOrNull { n -> libraryDao.entriesFor(key.consoleId, n).firstOrNull() } ?: continue
            installed[v.key] = topOf(base, root, File(entry.path))
        }
        return GameFacts(installsTo, installed)
    }

    override suspend fun meta(keys: Collection<GameKey>): Map<GameKey, GameMeta> = metaSource.meta(keys)

    override suspend fun ensureMeta(consoleId: String) = metaSource.ensure(consoleId)

    override suspend fun consolePage(consoleId: String, from: Int, limit: Int): List<Game> =
        catalog.consolePage(consoleId, from, limit)

    override suspend fun search(query: String): List<Game> = catalog.search(query)

    override suspend fun metaSearch(query: String): List<Game> = catalog.games(metaSource.search(query, META_SEARCH_MAX))

    override suspend fun start(fileIds: List<Long>) {
        for (id in fileIds) browseDao.byId(id)?.let { downloadService.get().startDownload(it) }
    }

    override fun cancel(files: List<DownloadKey>) = files.forEach { downloadService.get().cancelDownload(it) }

    companion object {
        /** The curated sixteen ([FeaturedList]), then the most rated. */
        const val FEATURED_MAX = 24
        const val META_SEARCH_MAX = 60
        const val STORE_GAMES = "store_games"
        const val LIBRARY_ENTRIES = "library_entries"
        const val GAME_META = "game_meta"

        /**
         * The featured games out of [games] (the curated ones, then the most rated, as the catalog has them): one of
         * each title (the mockup's rule: Chrono Trigger once, the SNES one first), at most [max].
         */
        fun pickFeatured(games: List<Game>, max: Int = FEATURED_MAX): List<Game> {
            val seen = HashSet<String>()
            return games.filter { seen.add(it.key.titleKey) }.take(max)
        }

        /** "ROMs/psx" for [file] under [base]; the absolute path when it isn't under it. */
        fun relative(base: File, file: File): String =
            file.absolutePath.removePrefix(base.absolutePath).trimStart('/', '\\').ifEmpty { file.absolutePath }
                .replace('\\', '/')

        /**
         * Where the library has a file, as the bottom screen shows it: the file or the game folder directly in the
         * console's folder ("ROMs/psx/Final Fantasy VII (USA)" for a disc inside that folder).
         */
        fun topOf(base: File, root: File, file: File): String {
            var f = file
            while (true) {
                val console = f.parentFile?.parentFile ?: break
                if (console.absolutePath == root.absolutePath) break
                f = f.parentFile ?: break
            }
            return relative(base, f)
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class StoreBackendModule {
    @Binds
    abstract fun bindStoreBackend(impl: CatalogBackend): StoreBackend
}

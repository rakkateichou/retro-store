package com.santiifm.milou.store.effects

import com.santiifm.milou.store.model.ConsoleBrowse
import com.santiifm.milou.core.install.RemovalPlan
import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.data.library.RemovalResult
import com.santiifm.milou.data.model.DownloadItemModel
import com.santiifm.milou.data.service.DownloadKey
import com.santiifm.milou.store.model.Game
import com.santiifm.milou.store.model.GameFacts
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.GameMeta
import com.santiifm.milou.store.model.GameVersions
import com.santiifm.milou.store.model.LibraryFile
import com.santiifm.milou.store.model.Shelf
import com.santiifm.milou.store.model.StoreConsole
import com.santiifm.milou.store.state.RemoveFixtures
import com.santiifm.milou.store.model.removalSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onStart

/** A store backend in memory: what the tests set, and what the controller started and cancelled. */
class FakeBackend : StoreBackend {
    var featuredGames: List<Game> = emptyList()
    var shelfList: List<Shelf> = emptyList()
    var consoleList: List<StoreConsole> = emptyList()
    var libraryGames: List<Game> = emptyList()
    var libraryFileList: List<LibraryFile> = emptyList()
    val versionsOf = HashMap<GameKey, GameVersions>()
    val metaOf = HashMap<GameKey, GameMeta>()
    var searchResults: (String) -> List<Game> = { emptyList() }
    var consoleGames: (String) -> List<Game> = { emptyList() }

    val changeFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    val downloadList = MutableStateFlow<List<DownloadItemModel>>(emptyList())
    val started = ArrayList<Long>()
    val cancelled = ArrayList<DownloadKey>()
    var versionLoads = 0
    var searches = ArrayList<String>()

    override suspend fun featured(seed: Long) = featuredGames
    override suspend fun shelves(featured: List<GameKey>, seed: Long) = shelfList
    override suspend fun consoles() = consoleList
    override suspend fun library() = libraryGames
    override suspend fun libraryFiles() = libraryFileList
    override val changes: Flow<Unit> get() = changeFlow

    /** A media index import; the backend's flow starts with the state at the start, as Room's does. */
    val metaChangeFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    override val metaChanges: Flow<Unit> get() = metaChangeFlow.onStart { emit(Unit) }
    override val downloads: Flow<List<DownloadItemModel>> get() = downloadList
    override suspend fun versions(key: GameKey): GameVersions {
        versionLoads++
        return versionsOf[key] ?: GameVersions(emptyList(), emptyList())
    }
    override suspend fun facts(key: GameKey, versions: GameVersions) = GameFacts("ROMs/test")
    override suspend fun meta(keys: Collection<GameKey>) = keys.mapNotNull { k -> metaOf[k]?.let { k to it } }.toMap()

    /** The consoles whose facts were asked for, in order. */
    val ensured = ArrayList<String>()
    /** Each ask waits this long (the media index's fetch and import). */
    var ensureMs = 0L
    /** The asks running at the moment, and the most at once. */
    var ensuring = 0
    var mostEnsuring = 0
    override suspend fun ensureMeta(consoleId: String) {
        ensured += consoleId
        mostEnsuring = maxOf(mostEnsuring, ++ensuring)
        try {
            if (ensureMs > 0) kotlinx.coroutines.delay(ensureMs)
        } finally {
            ensuring--
        }
    }
    override suspend fun consolePage(consoleId: String, from: Int, limit: Int, browse: ConsoleBrowse) = consoleGames(consoleId).drop(from).take(limit)
    override suspend fun search(query: String): List<Game> {
        searches += query
        return searchResults(query)
    }
    var metaResults: (String) -> List<Game> = { emptyList() }
    override suspend fun metaSearch(query: String) = metaResults(query)
    override suspend fun start(fileIds: List<Long>) {
        started += fileIds
    }
    override fun cancel(files: List<DownloadKey>) {
        cancelled += files
    }

    /** Removals: the scopes planned and the plans removed, and what planning and removing give. */
    val planned = ArrayList<RemovalScope>()
    val removed = ArrayList<RemovalPlan>()
    var planOf: suspend (RemovalScope) -> RemovalPlan = { RemoveFixtures.plan(it) }
    var removal: suspend (RemovalPlan) -> RemovalResult = { RemovalResult.Removed(it.bytes, it.present.size) }
    var cocoon = false
    override suspend fun planRemoval(scope: RemovalScope): RemovalPlan {
        planned += scope
        return planOf(scope)
    }
    override suspend fun remove(plan: RemovalPlan): RemovalResult {
        removed += plan
        return removal(plan)
    }
    override suspend fun removalSummary(plan: RemovalPlan) = removalSummary(plan, RemoveFixtures.ROOT, cocoon)
}

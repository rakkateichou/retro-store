package com.santiifm.milou.store.catalog

import com.santiifm.milou.store.abandonware.AbandonwareCatalog

import android.os.SystemClock
import android.util.Log
import com.santiifm.milou.core.media.MediaIndexFile
import com.santiifm.milou.store.meta.MediaRepository
import com.santiifm.milou.store.model.CatalogFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Milou r: builds the store's games ([StoreGameEntity], one per title and console) from the catalog, one console at a
 * time ([VersionGrouper] does the grouping).
 *
 * A console is built again whenever its catalog files changed since it was last built ([StoreBuildEntity]): right
 * after the start-up scrape of a console ([com.santiifm.milou.store.boot.CatalogBootstrap]), after every rescan or
 * refresh in Sources ([watchRescans]), and at every start for whatever those missed ([rebuildStale]). The first start
 * after the database got the store tables builds every console. Nothing here runs inside the upstream scrapers.
 *
 * Titles that the console's media index finds as one LaunchBox game are one game ([SameGames]): [index] gives the
 * index as last fetched, and [MediaRepository] builds a console again when a new index groups its titles otherwise.
 */
@Singleton
class StoreGamesBuilder(
    private val dao: StoreGamesDao,
    /** A console's media index as last fetched, without its games; null when it has none (yet). */
    private val index: suspend (consoleId: String) -> MediaIndexFile? = { null },
) {
    @Inject constructor(dao: StoreGamesDao, media: dagger.Lazy<MediaRepository>) :
        this(dao, { media.get().lastIndex(it) })

    private val mutex = Mutex()

    /** Builds [consoleId]'s games from its catalog now. False (and logged) if that failed. */
    suspend fun rebuild(consoleId: String): Boolean = withContext(Dispatchers.IO) {
        if (consoleId == "steam" || consoleId in AbandonwareCatalog.editions) return@withContext false
        mutex.withLock { buildLogged(consoleId) }
    }

    /**
     * Builds every console whose catalog changed since its games were built, or that was never built (every console,
     * the first time). Returns the consoles it built.
     */
    suspend fun rebuildStale(): List<String> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val files = dao.consoleFiles().associateBy { it.consoleId }
            val builds = dao.builds().associateBy { it.consoleId }
            val stale = dao.consoleIds().filterNot { it == "steam" || it in AbandonwareCatalog.editions }.filter { id ->
                val built = builds[id]
                val now = files[id]
                built == null || built.rules != RULES ||
                    built.fileCount != (now?.fileCount ?: 0) || built.maxFileId != (now?.maxFileId ?: 0L)
            }
            stale.filter { buildLogged(it) }
        }
    }

    /**
     * Runs [rebuildStale] after every rescan, refresh or start-up scrape that ends from now on ([lastRescan] is
     * `RescanStateHolder.lastRescanTime`, set whenever one ends), and gives [onBuilt] when that rescan ended and the
     * consoles it built. Never returns: a build that fails (a locked or full database) is logged, and the next rescan
     * tries again. Nothing would start the watcher again for the rest of the process.
     */
    suspend fun watchRescans(
        lastRescan: StateFlow<Long>,
        onBuilt: (rescanEnded: Long, consoles: List<String>) -> Unit = { _, _ -> },
    ) {
        val seen = lastRescan.value
        lastRescan.filter { it != seen }.collect { ended ->
            val built = try {
                rebuildStale()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Building the store games after a rescan failed: ${e.message}", e)
                return@collect
            }
            onBuilt(ended, built)
        }
    }

    private suspend fun buildLogged(consoleId: String): Boolean = try {
        build(consoleId)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Building the store games of $consoleId failed: ${e.message}", e)
        false
    }

    private suspend fun build(consoleId: String) {
        val start = SystemClock.elapsedRealtime()
        // Counted before the files are read: if the catalog changes in between, the count is the old one and the next
        // check builds the console again.
        val counted = dao.consoleFiles(consoleId)
        val files = dao.catalogFiles(consoleId)
        val index = index(consoleId)
        val idOf: (String) -> Long? = if (index != null) index::idOf else { _ -> null }
        val (games, keys) = summarize(consoleId, files, idOf)
        dao.replaceConsole(
            consoleId, games, keys,
            StoreBuildEntity(consoleId, counted.fileCount, counted.maxFileId, RULES, System.currentTimeMillis()),
        )
        Log.i(TAG, "Built $consoleId: ${games.size} games from ${files.size} files in ${SystemClock.elapsedRealtime() - start} ms")
    }

    companion object {
        private const val TAG = "StoreGamesBuilder"

        /**
         * The version of the rules a build follows: bump it, and every console is built again, when [VersionGrouper]
         * changes, or anything else that computes what store_games keeps: [SearchRank.normalize] (searchDisplay,
         * searchTitle), [StoreGameEntity.regionGroupOf] (regionGroup), the sortKey's derivation. An installed
         * database keeps the values its build computed, and nothing else rebuilds it; the tests build fresh tables, so
         * they can't tell. [GameCatalog]'s prefix search checks its names against [SearchRank] anyway.
         */
        const val RULES = 2 // 2: titles of one LaunchBox game are one game ([SameGames])

        /**
         * The store games of one console's catalog [files], and their keys. Titles [idOf] finds as one LaunchBox game
         * are one game ([SameGames]), keyed by its default version's title; each of its other titles' keys is a key
         * of it too, so a game key made from one of them ([VersionGrouper.titleKey]) still finds it.
         */
        fun summarize(
            consoleId: String,
            files: List<CatalogFile>,
            idOf: (title: String) -> Long? = { null },
        ): Pair<List<StoreGameEntity>, List<StoreGameKeyEntity>> {
            val games = ArrayList<StoreGameEntity>()
            val keys = ArrayList<StoreGameKeyEntity>()
            val byTitle = files.groupBy { VersionGrouper.titleKey(it.title) }
            for (members in SameGames.group(byTitle.mapValues { it.value.first().title }, idOf)) {
                val titleFiles = if (members.size == 1) byTitle.getValue(members[0]) else members.flatMap { byTitle.getValue(it) }
                val grouped = VersionGrouper.group(titleFiles)
                val default = grouped.default ?: continue // nothing but hidden files and rom packs: not a store game
                val first = default.files.first()
                val titleKey = VersionGrouper.titleKey(first.title)
                games += StoreGameEntity(
                    consoleId = consoleId,
                    titleKey = titleKey,
                    title = first.title,
                    displayTitle = first.displayTitle,
                    defaultFileId = first.id,
                    defaultRegions = first.regions,
                    defaultSize = default.size,
                    regionRank = first.regionRank,
                    versionCount = grouped.versions.size,
                    fileCount = titleFiles.count { it.contentType != CatalogFile.MISCELLANEOUS },
                    otherCount = grouped.others.size,
                    hasAchievements = grouped.versions.any { it.hasAchievements },
                )
                val names = HashSet<String>()
                for (f in titleFiles) {
                    if (f.contentType == CatalogFile.MISCELLANEOUS) continue
                    names += f.nameKey
                    names += VersionGrouper.versionKey(f.name) // a game folder or playlist is named like this
                }
                if (members.size > 1) names += members
                names.mapTo(keys) { StoreGameKeyEntity(consoleId, it, titleKey) }
            }
            return games to keys
        }
    }
}

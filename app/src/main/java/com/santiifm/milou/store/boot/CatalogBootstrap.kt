package com.santiifm.milou.store.boot

import com.santiifm.milou.store.abandonware.AbandonwareCatalog

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import androidx.sqlite.db.SimpleSQLiteQuery
import com.santiifm.milou.data.library.LibraryScanner
import com.santiifm.milou.data.local.dao.BrowseDao
import com.santiifm.milou.data.local.dao.ConsoleDao
import com.santiifm.milou.data.local.dao.DownloadableFileDao
import com.santiifm.milou.data.local.dao.ManufacturerDao
import com.santiifm.milou.data.local.entity.ConsoleEntity
import com.santiifm.milou.data.model.Console
import com.santiifm.milou.data.model.Manufacturer
import com.santiifm.milou.data.service.DatabaseScrapingService
import com.santiifm.milou.data.state.RescanStateHolder
import com.santiifm.milou.store.boot.ScrapeLedger.State
import com.santiifm.milou.store.catalog.StoreGamesBuilder
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** Fills a console's catalog from its sources. [onError] gets a message for each source that failed. */
fun interface ConsoleScraper {
    suspend fun scrape(console: ConsoleEntity, onError: (String) -> Unit)
}

/**
 * Milou r: brings the bundled consoles ([BundledConsoles]) into the database and their catalogs up to date, on every
 * start of the app, for a new database and an existing one alike. Before, the catalog was only made when the database
 * had no consoles at all, so a console added to the bundled lists never reached an existing install, and a first scrape
 * cut short was never finished.
 *
 * - [seed] adds the bundled consoles the database has never had, with IGNORE inserts. Never REPLACE: replacing a
 *   console deletes its row first, and the catalog's foreign key (ON DELETE CASCADE) deletes every catalog file of it.
 * - [scrapeUnfinished] scrapes the consoles whose scrape hasn't finished, on IO, showing the rescan progress, and
 *   builds each console's store games ([StoreGamesBuilder]) once its scrape is done.
 * - [refresh] is the store settings' Refresh catalog: one console or all, through the same ledger.
 *
 * A console's sources are scraped one at a time, and the ledger keeps the ones whose last scrape failed, so a refresh
 * can get just those again.
 *
 * Which consoles it has added and how far their scrape got is kept in a small preferences file of its own (the
 * [ScrapeLedger]), so a console the owner deleted in Sources stays deleted. A bundled console it hasn't seen before
 * that is already in the database is taken as it is: finished if it has catalog files (an existing install doesn't
 * re-scrape anything), unfinished if it has none.
 *
 * Only a console whose own scrape here was cut short ([ScrapeLedger.State.SCRAPING]) is cleared before it is scraped
 * again. One that is unfinished because nothing has filled it yet (a new console, or a scrape that failed without a
 * file) is scraped only while it still has no files: once a rescan or refresh in Sources has filled it, its catalog is
 * the owner's and it counts as finished. Clearing it again would lose that catalog whenever the next scrape failed
 * (a start without network).
 */
@Singleton
class CatalogBootstrap internal constructor(
    private val consoleDao: ConsoleDao,
    private val manufacturerDao: ManufacturerDao,
    private val browseDao: BrowseDao,
    private val fileDao: DownloadableFileDao,
    private val scraper: ConsoleScraper,
    private val rescan: RescanStateHolder,
    private val ledger: ScrapeLedger,
    private val bundled: () -> BundledCatalog,
    /** Runs after each console's scrape: files its library by the catalog again, then builds its store games. */
    private val afterScrape: suspend (consoleId: String) -> Unit = {},
) {
    @Inject constructor(
        @ApplicationContext context: Context,
        consoleDao: ConsoleDao,
        manufacturerDao: ManufacturerDao,
        browseDao: BrowseDao,
        fileDao: DownloadableFileDao,
        scraping: DatabaseScrapingService,
        rescan: RescanStateHolder,
        storeGames: StoreGamesBuilder,
        scanner: LibraryScanner,
    ) : this(
        consoleDao, manufacturerDao, browseDao, fileDao,
        ConsoleScraper { console, onError -> scraping.scrapeManufacturer(console.asManufacturer(), onError) },
        rescan,
        ScrapeLedger(context.getSharedPreferences(ScrapeLedger.FILE, Context.MODE_PRIVATE)),
        { BundledConsoles.read(context.assets) },
        afterScrape(scanner::catalogChanged) { storeGames.rebuild(it) },
    )

    private val mutex = Mutex()

    /** Adds the bundled consoles (and their manufacturers) that the database has never had. Quick: no network. */
    suspend fun seed() = withContext(Dispatchers.IO) {
        mutex.withLock {
            val lists = bundled()
            val inDatabase = consoleDao.getAllConsoles().first().mapTo(HashSet()) { it.id }
            // A new database, or one emptied by hand (the old first run reloaded the lists then too). Also when the
            // ledger came back from a backup without the database.
            if (inDatabase.isEmpty()) ledger.clear()

            val withFiles = consolesWithFiles()
            val adopted = HashMap<String, Boolean>()
            val added = ArrayList<ConsoleEntity>()
            for (console in lists.consoles) {
                if (ledger.knows(console.id)) continue // added before: as it is, or deleted by the owner
                if (console.id in inDatabase) adopted[console.id] = console.id in withFiles else added += console
            }
            if (added.isNotEmpty()) {
                // Manufacturers have no foreign keys and only missing ones are inserted, so upstream's REPLACE insert
                // can't change an existing one (renamed in Sources).
                val haveManufacturers = manufacturerDao.getAllManufacturers().first().mapTo(HashSet()) { it.id }
                val needed = added.mapTo(HashSet()) { it.manufacturerId }
                manufacturerDao.insertManufacturers(
                    lists.manufacturers.filter { it.id in needed && it.id !in haveManufacturers }
                )
                consoleDao.insertConsolesIgnore(added)
            }
            // Only after the insert: a ledger entry means the console was in the database. If the app dies in between,
            // the next start finds the new console in the database without files and takes it as unfinished.
            ledger.record(
                adopted.mapValues { (_, done) -> if (done) State.FINISHED else State.UNFINISHED } +
                    added.associate { it.id to State.UNFINISHED }
            )
            if (added.isNotEmpty() || adopted.isNotEmpty()) {
                Log.i(TAG, "Added ${added.map { it.id }}, took ${adopted.keys} (finished: ${adopted.filterValues { it }.keys})")
            }
        }
    }

    /**
     * Scrapes every console whose scrape hasn't finished, one at a time.
     *
     * - A console whose scrape here was cut short (the app died, or the work was cancelled) is cleared first, so its
     *   files aren't added twice.
     * - An unfinished console that has files by now was filled by a rescan or refresh in Sources: it is finished and
     *   left as it is.
     * - A scrape that fails leaves the console unfinished, for the next start, only when it got no files at all;
     *   otherwise it is finished, with its failed sources kept for [refresh]. The error is shown the first time only,
     *   not at every start the source is still failing (the app started without network).
     */
    suspend fun scrapeUnfinished() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (rescan.isRescanning.value) return@withLock // a rescan is running; whatever is left waits for the next start
            val consoles = consoleDao.getAllConsoles().first()
            val withFiles = consolesWithFiles()
            val refreshed = consoles.filter { ledger.state(it.id)?.unfilled == true && it.id in withFiles }
            if (refreshed.isNotEmpty()) {
                ledger.record(refreshed.associate { it.id to State.FINISHED })
                Log.i(TAG, "Filled since in Sources, finished: ${refreshed.map { it.id }}")
            }
            val unfinished = consoles.filter { console ->
                when (ledger.state(console.id)) {
                    State.SCRAPING -> true
                    State.UNFINISHED, State.FAILED -> console.id !in withFiles
                    State.FINISHED, null -> false
                }
            }
            if (unfinished.isEmpty()) return@withLock
            rescan.setRescanning(true)
            try {
                rescan.setProgressMessage("Starting initial scrape of ${unfinished.size} consoles...")
                unfinished.forEachIndexed { i, console ->
                    rescan.setProgressMessage("Processing console ${i + 1}/${unfinished.size}: ${console.name}")
                    val failedBefore = ledger.state(console.id) == State.FAILED
                    // Before the files go: if the app dies from here on, the next start clears and scrapes it again.
                    ledger.set(console.id, State.SCRAPING)
                    fileDao.deleteFilesByConsoleId(console.id)
                    val failed = scrapeSources(console, sourcesOf(console)) { message ->
                        if (!failedBefore) rescan.setErrorMessage(message)
                    }
                    val files = fileCount(console.id)
                    ledger.setFailed(console.id, failed, catalogOf(console.id))
                    ledger.set(console.id, if (failed.isEmpty() || files > 0) State.FINISHED else State.FAILED)
                    afterScrape(console.id) // its store games, as soon as its catalog is in
                    Log.i(TAG, "Scraped ${console.id}: $files files${if (failed.isNotEmpty()) ", ${failed.size} sources failed" else ""}")
                }
            } finally {
                rescan.setRescanning(false)
                rescan.clearProgressMessage()
                rescan.clearTorrentFetchProgress()
            }
        }
    }

    /**
     * Refresh catalog (the store's settings): [consoleIds]' catalogs again, one console at a time, with the rescan
     * progress, each console's store games built after it. Through here, not Sources' refresh, so the ledger and the
     * store games follow (after the switch to the store there is no other way to repair a console whose start-up
     * scrape failed partway: that console counts as finished and the start-up work leaves it).
     *
     * - A console with files whose last scrape here failed for some of its sources gets only those again: the other
     *   sources' files stay, and none is added twice. Not when its catalog changed since (Sources refreshed it): the
     *   record is stale then.
     * - Any other console is cleared and all its sources scraped.
     * - It ends finished when it has files, keeping the sources that failed this time for the next refresh. Without a
     *   file it is [State.FAILED], so the start-up work tries it again at each start until it has some.
     * - Cut short (the app died), it is still [State.SCRAPING]: the next start clears it and scrapes it again.
     *
     * Waits for the start-up scrape to end. Returns false, doing nothing, while a rescan in Sources runs.
     */
    suspend fun refresh(consoleIds: Collection<String>): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (rescan.isRescanning.value) return@withLock false
            val wanted = consoleIds.toSet() - AbandonwareCatalog.editions.keys - "steam"
            val consoles = consoleDao.getAllConsoles().first().filter { it.id in wanted }
            if (consoles.isEmpty()) return@withLock true
            rescan.setRescanning(true)
            try {
                consoles.forEachIndexed { i, console ->
                    rescan.setProgressMessage(
                        if (consoles.size == 1) "Refreshing ${console.name}..."
                        else "Refreshing console ${i + 1}/${consoles.size}: ${console.name}"
                    )
                    val sources = sourcesOf(console)
                    val retry = retryable(console.id, sources)
                    ledger.set(console.id, State.SCRAPING)
                    if (retry.isEmpty()) fileDao.deleteFilesByConsoleId(console.id)
                    val failed = scrapeSources(console, if (retry.isEmpty()) sources else retry) { rescan.setErrorMessage(it) }
                    val files = fileCount(console.id)
                    ledger.setFailed(console.id, failed, catalogOf(console.id))
                    ledger.set(console.id, if (files > 0) State.FINISHED else State.FAILED)
                    afterScrape(console.id)
                    Log.i(
                        TAG,
                        "Refreshed ${console.id} (${if (retry.isEmpty()) "all ${sources.size}" else "${retry.size} failed"} sources): " +
                            "$files files${if (failed.isNotEmpty()) ", ${failed.size} sources failed" else ""}",
                    )
                }
            } finally {
                rescan.setRescanning(false)
                rescan.clearProgressMessage()
                rescan.clearTorrentFetchProgress()
            }
            true
        }
    }

    /**
     * The consoles a refresh would repair: those whose last scrape here failed for some of their sources (as long as
     * their catalog is as it left them), and those still waiting for their first files.
     */
    suspend fun needingRefresh(): Set<String> = withContext(Dispatchers.IO) {
        val withFiles = consolesWithFiles()
        consoleDao.getAllConsoles().first().filterTo(LinkedHashSet()) { console ->
            when {
                console.id !in withFiles -> ledger.state(console.id)?.let { it != State.FINISHED } == true
                else -> retryable(console.id, sourcesOf(console)).isNotEmpty()
            }
        }.mapTo(LinkedHashSet()) { it.id }
    }

    /** The sources a refresh of [consoleId] gets again by themselves: the failed ones, while the record holds. */
    private suspend fun retryable(consoleId: String, sources: List<Source>): List<Source> {
        val record = ledger.failed(consoleId) ?: return emptyList()
        if (record.catalog != catalogOf(consoleId) || fileCount(consoleId) == 0) return emptyList()
        return sources.filter { it.url in record.urls }
    }

    /**
     * Scrapes [sources] of [console] one at a time ([ConsoleScraper] gets the console with only that source), and
     * returns the urls of those that failed. Cancelled meanwhile, it throws: a source swallows the cancellation (it
     * reports it as a failure), so the scrape mustn't count as done.
     */
    private suspend fun scrapeSources(console: ConsoleEntity, sources: List<Source>, onError: (String) -> Unit): Set<String> {
        val failed = LinkedHashSet<String>()
        for (source in sources) {
            scraper.scrape(console.copy(urls = source.json)) { message ->
                failed += source.url
                onError(message)
            }
            currentCoroutineContext().ensureActive()
        }
        return failed
    }

    /** One of a console's sources: its url, and the console's `urls` JSON with only it. */
    private class Source(val url: String, val json: String)

    private fun sourcesOf(console: ConsoleEntity): List<Source> = try {
        val all = JSONArray(console.urls)
        (0 until all.length()).map { i ->
            val entry = all.getJSONObject(i)
            Source(entry.optString("url"), JSONArray().put(entry).toString())
        }
    } catch (_: JSONException) {
        emptyList()
    }

    /** What [consoleId]'s catalog is now, to tell later whether something else changed it: its count and last id. */
    private suspend fun catalogOf(consoleId: String): String =
        "${fileCount(consoleId)}:" + browseDao.count(
            SimpleSQLiteQuery("SELECT COALESCE(MAX(id), 0) FROM downloadable_files WHERE consoleId = ?", arrayOf(consoleId))
        )

    private suspend fun consolesWithFiles(): Set<String> =
        browseDao.consoleCounts(SimpleSQLiteQuery("SELECT consoleId, COUNT(*) AS count FROM downloadable_files GROUP BY consoleId"))
            .filter { it.count > 0 }.mapTo(HashSet()) { it.consoleId }

    private suspend fun fileCount(consoleId: String): Int =
        browseDao.count(SimpleSQLiteQuery("SELECT COUNT(*) FROM downloadable_files WHERE consoleId = ?", arrayOf(consoleId)))

    internal companion object {
        private const val TAG = "CatalogBootstrap"

        /**
         * After a console's scrape: its library filed again where the catalog decides how (a PS Vita stub by the title
         * id it names, [LibraryScanner.catalogChanged]), then its store games built, which count what the library has.
         */
        fun afterScrape(rescan: suspend (String) -> Unit, build: suspend (String) -> Unit): suspend (String) -> Unit =
            { consoleId -> rescan(consoleId); build(consoleId) }
    }
}

/**
 * Milou r: the bundled consoles [CatalogBootstrap] has put in the database (or found there), each with how far its
 * scrape got ([State]). Written with commit(): the bootstrap runs on IO, and an entry has to be on disk before the work
 * that relies on it goes on.
 */
class ScrapeLedger(private val prefs: SharedPreferences) {
    enum class State(val stored: String) {
        /** Not scraped yet: added, or found in the database without files. */
        UNFINISHED("unfinished"),

        /** The bootstrap's scrape of it has started (and cleared its files) and not ended: cut short if it is still so. */
        SCRAPING("scraping"),

        /** Its scrape failed without a single file, and the error was shown. */
        FAILED("failed"),

        FINISHED("finished");

        /** Nothing has filled it, as far as the bootstrap knows. */
        val unfilled: Boolean get() = this == UNFINISHED || this == FAILED
    }

    fun knows(consoleId: String): Boolean = prefs.contains(consoleId)

    fun state(consoleId: String): State? = prefs.getString(consoleId, null)?.let { s -> State.entries.find { it.stored == s } }

    fun record(consoles: Map<String, State>) {
        if (consoles.isEmpty()) return
        prefs.edit(commit = true) { consoles.forEach { (id, state) -> putString(id, state.stored) } }
    }

    fun set(consoleId: String, state: State) = record(mapOf(consoleId to state))

    fun clear() = prefs.edit(commit = true) { clear() }

    /**
     * The sources of a console whose last scrape failed ([urls]), with what that scrape left its catalog as
     * ([catalog]): once the catalog is something else, the record no longer says what is missing.
     */
    data class Failed(val catalog: String, val urls: Set<String>)

    fun failed(consoleId: String): Failed? {
        val json = prefs.getString(FAILED + consoleId, null) ?: return null
        return try {
            val o = JSONObject(json)
            val urls = o.getJSONArray("urls")
            Failed(o.getString("catalog"), (0 until urls.length()).mapTo(LinkedHashSet()) { urls.getString(it) })
        } catch (_: JSONException) {
            null
        }
    }

    /** Keeps [urls] as [consoleId]'s failed sources (none: forgets them). */
    fun setFailed(consoleId: String, urls: Set<String>, catalog: String) = prefs.edit(commit = true) {
        if (urls.isEmpty()) remove(FAILED + consoleId)
        else putString(FAILED + consoleId, JSONObject().put("catalog", catalog).put("urls", JSONArray(urls.toList())).toString())
    }

    companion object {
        const val FILE = "milou_r_catalog"

        /** Before a console id: its failed sources. No console id starts with it. */
        private const val FAILED = "failed sources:"
    }
}

private fun ConsoleEntity.asManufacturer() =
    Manufacturer(manufacturerId, manufacturerId, listOf(Console(id, name, BundledConsoles.urlEntries(urls))))

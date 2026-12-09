package com.santiifm.milou.store.effects

import com.santiifm.milou.store.model.ConsoleSort
import com.santiifm.milou.store.model.ConsoleBrowse
import android.util.Log
import com.santiifm.milou.core.install.RemovalPlan
import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.data.library.RemovalResult
import com.santiifm.milou.store.model.GameDownload
import com.santiifm.milou.store.model.Game
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.ShelfKind
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.Effect
import com.santiifm.milou.store.state.MediaEffect
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.SettingsEffect
import com.santiifm.milou.store.state.RemoveEffect
import com.santiifm.milou.store.state.RemoveInput
import com.santiifm.milou.store.state.RemoveText
import com.santiifm.milou.store.state.ShelfRow
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch

/**
 * Runs the reducer's [Effect]s in [scope] (the view model's, on IO) and reports what they found with [dispatch].
 * Nothing waits for it: the reducer has moved on, and the data lands wherever the cursor is by then.
 *
 * It also keeps the store's data current on its own: the shelves reload when the catalog or the library change, and
 * the downloads arrive folded by game a few times a second. The facts of each console whose games show are asked for
 * once ([ConsoleMetaQueue]). An import refreshes the displayed facts and any shelves affected by its metadata.
 *
 * [run] is called on whichever thread reduced the input: the main thread for the pad and taps, IO for what loads.
 * Its jobs are kept under [jobs], and what they act on is read when they act, not from the effect, so effects of
 * inputs reduced on two threads can come in either order.
 */
class StoreController(
    private val backend: StoreBackend,
    private val scope: CoroutineScope,
    private val state: () -> StoreState,
    private val dispatch: (StoreInput) -> Unit,
    /** The game pages' media strips. */
    mediaSource: StoreMediaSource = StoreMediaSource.NONE,
    /** What the Store tab's shelves pick ([com.santiifm.milou.store.catalog.Discovery]): new for every store opened. */
    private val seed: Long = kotlin.random.Random.nextLong(),
    private val onFeatured: (List<Game>) -> Unit = {},
) {
    private val media = MediaEffects(mediaSource, scope, state, dispatch)
    private val jobs = Any()
    private val catalogLock = Mutex()
    private val similarLock = Mutex()
    private var focusJob: Job? = null
    private var searchJob: Job? = null
    private val consoleJobs = HashMap<String, Job>()
    private val metaQueue = ConsoleMetaQueue(scope) { consoleId -> guard("media index") { backend.ensureMeta(consoleId) } }

    /** Starts following the catalog, the library and the downloads. */
    fun start() {
        media.start()
        scope.launch {
            backend.changes.onStart { emit(Unit) }.conflate().collect {
                loadStore()
                refreshPages()
                refreshSimilar()
                // A library scan or a catalog update changes the tables many times: one reload per half second.
                delay(RELOAD_GAP_MS)
            }
        }
        scope.launch {
            // Its first is the state at the start, which the store's load above reads.
            backend.metaChanges.drop(1).conflate().collect {
                metaChanged()
                // The first open imports the consoles one after another: one reload of the facts per half second.
                delay(RELOAD_GAP_MS)
            }
        }
        scope.launch {
            // A download of a game's version under another title ([GameCatalog.canonicalKeys]) is that game's.
            val canonical = HashMap<GameKey, GameKey>()
            val checked = HashSet<GameKey>()
            var last: Pair<List<GameDownload>, Map<String, GameDownload>>? = null
            backend.downloads.conflate().collect { items ->
                val unchecked = items.mapTo(HashSet(), GameDownload::keyOf) - checked
                if (unchecked.isNotEmpty()) {
                    guard("download games") { canonical += backend.canonicalKeys(unchecked); checked += unchecked }
                }
                val folded = GameDownload.fold(items, canonical) to GameDownload.dlc(items)
                if (folded != last) {
                    last = folded
                    dispatch(StoreInput.DownloadsChanged(folded.first, folded.second))
                    delay(DOWNLOADS_GAP_MS)
                }
            }
        }
    }

    fun run(effect: Effect) {
        when (effect) {
            Effect.LoadStore -> scope.launch { loadStore() }
            is Effect.Focus -> focus(effect.item)
            is Effect.LoadVersions -> {
                metaQueue.first(effect.key.consoleId)
                scope.launch { loadVersions(effect.key) }
            }
            is Effect.LoadSimilar -> scope.launch { loadSimilar(effect.key) }
            is Effect.Search -> search(effect.query)
            is Effect.LoadConsole -> {
                metaQueue.first(effect.consoleId)
                loadConsole(effect.consoleId, effect.from)
            }
            is Effect.Get -> scope.launch { get(effect.key, effect.versionKey) }
            is Effect.Cancel -> cancel(effect.key)
            is Effect.GetDlc -> scope.launch { guard("DLC") { backend.startDlc(effect.consoleId, effect.contentId) } }
            is Effect.CancelDlc -> state().data.dlcDownloads[effect.contentId]?.let { backend.cancel(it.files) }
            Effect.Leave -> Unit // the activity's
            is SettingsEffect -> Unit // the view model's settings controller (or the activity)
            is RemoveEffect.Plan -> scope.launch { planned(effect.scope, changed = false) { backend.planRemoval(effect.scope) } }
            is RemoveEffect.Remove -> scope.launch { remove(effect.scope, effect.plan) }
            is MediaEffect -> media.run(effect)
        }
    }

    private suspend fun loadStore(metadataOnly: Boolean = false) = guard("store") {
        catalogLock.withLock {
            val featured = backend.featured(seed)
            onFeatured(featured)
            val shelves = backend.shelves(featured.map { it.key }, seed).map { shelf ->
                ShelfRow(
                    key = shelfKey(shelf.kind, shelf.consoleId, shelf.title),
                    kind = shelf.kind,
                    title = shelf.title,
                    consoleId = shelf.consoleId,
                    items = shelf.games.map { StoreItem.OfGame(it) } + shelf.files.map { StoreItem.OfFile(it) },
                )
            }
            val previous = state().data
            if (!metadataOnly || featured != previous.featured || shelves != previous.shelves) {
                val consoles = if (metadataOnly) previous.consoles else backend.consoles()
                dispatch(StoreInput.CatalogLoaded(
                    featured, shelves, consoles,
                    if (metadataOnly) previous.libraryGames else backend.library(),
                    if (metadataOnly) previous.libraryFiles else backend.libraryFiles(),
                ))
                metaQueue.inTurn(featured.map { it.consoleId } + shelves.mapNotNull { it.consoleId } + consoles.map { it.id })
            }
        }
        loadMeta(shownGames(state()))
        if (!metadataOnly) refreshVersions()
    }

    /** An import can change popular and genre shelves, console sorting and similar titles. */
    private suspend fun metaChanged() = guard("facts") {
        loadStore(metadataOnly = true)
        for (page in state().stack.filterIsInstance<Page.ConsolePage>()) {
            val loaded = state().data.consolePages[page.consoleId] ?: continue
            if (loaded.browse.sort != ConsoleSort.TITLE) reloadConsole(page.consoleId, loaded.games.size)
        }
        val s = state()
        val visible = (s.stack.lastOrNull() as? Page.GamePage)?.item?.gameKey
        for (key in s.stack.filterIsInstance<Page.GamePage>().mapNotNull { it.item.gameKey }.distinct()) {
            if (key == visible || s.data.similar[key]?.isEmpty() == true) loadSimilar(key)
        }
    }

    /**
     * After a change (an install, a removal, a scan), what was loaded for games' pages may be out of date: the pages
     * open and the game under the cursor load theirs again at once, the rest when they show again.
     */
    private suspend fun refreshVersions() {
        val s = state()
        val loaded = s.data.versions.keys
        if (loaded.isEmpty()) return
        val shown = (s.stack.filterIsInstance<Page.GamePage>().mapNotNull { it.item.gameKey } +
            listOfNotNull(StoreReducer.current(s)?.gameKey)).toSet()
        val stale = loaded - shown
        if (stale.isNotEmpty()) dispatch(StoreInput.VersionsStale(stale))
        for (key in shown.filter { it in loaded }) loadVersions(key)
    }

    /**
     * After a change (an install, a removal, Refresh catalog), the console pages and the search results loaded are
     * what the catalog and the library were: the open ones load again at once (as many games as they had, the cursor
     * staying on its game), the other consoles' when they open again.
     */
    private fun refreshPages() {
        val s = state()
        val open = s.stack.filterIsInstance<Page.ConsolePage>().map { it.consoleId }.toSet()
        val stale = s.data.consolePages.keys - open
        if (stale.isNotEmpty()) dispatch(StoreInput.ConsolesStale(stale))
        for (consoleId in open) {
            val had = s.data.consolePages[consoleId] ?: continue
            reloadConsole(consoleId, had.games.size)
        }
        val query = s.stack.filterIsInstance<Page.SearchPage>().lastOrNull()?.query
        if (!query.isNullOrBlank() && s.data.search != null) search(query)
    }

    /** Every game the store shows: the tabs' shelves, the console pages and the search loaded, the open game pages. */
    private fun shownGames(s: StoreState): List<GameKey> {
        val d = s.data
        return d.featured.map { it.key } +
            d.shelves.flatMap { row -> row.items.mapNotNull { it.gameKey } } +
            d.libraryGames.map { it.key } +
            d.consolePages.values.flatMap { page -> page.games.map { it.key } } +
            d.search?.items.orEmpty().mapNotNull { it.gameKey } +
            s.stack.filterIsInstance<Page.GamePage>().mapNotNull { it.item.gameKey }
    }

    /** The facts of games the store shows (the meta line on a page, the year under an object). */
    private suspend fun loadMeta(keys: List<GameKey>) {
        if (keys.isEmpty()) return
        val meta = backend.meta(keys.distinct())
        if (meta.isNotEmpty()) dispatch(StoreInput.MetaLoaded(meta))
    }

    /**
     * The bottom screen's game: its versions and facts once the cursor rests on it (not on every game passed). The
     * game is the one under the cursor when it has rested, [item] only when there is none: a Focus of the game the
     * cursor has left, run after the one of the game it went to, doesn't leave that game without them.
     */
    private fun focus(item: StoreItem?) {
        item?.gameKey?.let { metaQueue.first(it.consoleId) }
        synchronized(jobs) {
            focusJob?.cancel()
            focusJob = scope.launch {
                delay(FOCUS_SETTLE_MS)
                val now = StoreReducer.current(state()) ?: item
                val key = now?.gameKey ?: return@launch
                // Milou r: the bottom screen shows the game's media where the turntable stood.
                val known = state().data.media.games[key]
                if (known == null || known.picturesOnly) media.run(MediaEffect.Load(key, now.coverName))
                if (key !in state().data.versions) loadVersions(key)
            }
        }
    }

    private suspend fun refreshSimilar() = similarLock.withLock {
        val s = state()
        val loaded = s.data.similar.keys
        val open = s.stack.filterIsInstance<Page.GamePage>().mapNotNull { it.item.gameKey }.toSet()
        val stale = loaded - open
        if (stale.isNotEmpty()) dispatch(StoreInput.SimilarStale(stale))
        for (key in open.intersect(loaded)) readSimilar(key)
    }

    private suspend fun loadSimilar(key: GameKey) = similarLock.withLock { readSimilar(key) }

    private suspend fun readSimilar(key: GameKey) = guard("similar") {
        dispatch(StoreInput.SimilarLoaded(key, backend.similar(key)))
    }

    private suspend fun loadVersions(key: GameKey) = guard("versions") {
        val versions = backend.versions(key)
        val facts = backend.facts(key, versions)
        // A PS Vita game's DLC: one that can't be read (Vita3K's storage) leaves the versions as they are.
        val dlc = try {
            backend.dlc(key, versions)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "DLC failed", e)
            null
        }
        dispatch(StoreInput.VersionsLoaded(key, versions, facts, dlc))
        if (key !in state().data.meta) {
            val meta = backend.meta(listOf(key))
            if (meta.isNotEmpty()) dispatch(StoreInput.MetaLoaded(meta))
        }
    }

    private fun search(query: String) {
        synchronized(jobs) {
            searchJob?.cancel()
            searchJob = scope.launch {
                if (query.isBlank()) {
                    dispatch(StoreInput.SearchLoaded(query, emptyList()))
                    return@launch
                }
                delay(SEARCH_SETTLE_MS)
                guard("search") {
                    val data = state().data
                    val titles = backend.search(query)
                    val named = SearchMerge.consolesNamed(query, data.consoles.map { it.id to listOf(it.name, it.shortName) })
                    val byConsole = named.flatMap { backend.consolePage(it, 0, CONSOLE_MATCHES) }
                    val byMeta = backend.metaSearch(query)
                    val items = SearchMerge.merge(query, titles, data.libraryFiles, byConsole, byMeta)
                    dispatch(StoreInput.SearchLoaded(query, items))
                    loadMeta(items.mapNotNull { it.gameKey })
                }
            }
        }
    }

    private fun loadConsole(consoleId: String, from: Int) {
        synchronized(jobs) {
            if (from > 0 && consoleJobs[consoleId]?.isActive == true) return
            consoleJobs[consoleId]?.cancel()
            val browse = state().data.consolePages[consoleId]?.browse ?: ConsoleBrowse()
            consoleJobs[consoleId] = scope.launch {
                guard("console") {
                    val games = backend.consolePage(consoleId, from, CONSOLE_PAGE, browse)
                    dispatch(StoreInput.ConsoleLoaded(consoleId, from, games, complete = games.size < CONSOLE_PAGE, browse = browse))
                    loadMeta(games.map { it.key })
                }
            }
        }
    }

    /** A console page's [count] games loaded again from the start (in whole pages), instead of any page on its way. */
    private fun reloadConsole(consoleId: String, count: Int) {
        val limit = ((count + CONSOLE_PAGE - 1) / CONSOLE_PAGE).coerceAtLeast(1) * CONSOLE_PAGE
        synchronized(jobs) {
            consoleJobs[consoleId]?.cancel()
            consoleJobs[consoleId] = scope.launch {
                guard("console") {
                    val browse = state().data.consolePages[consoleId]?.browse ?: ConsoleBrowse()
                    val games = backend.consolePage(consoleId, 0, limit, browse)
                    dispatch(StoreInput.ConsoleLoaded(consoleId, 0, games, complete = games.size < limit, browse = browse))
                    val known = state().data.meta.keys
                    loadMeta(games.map { it.key }.filter { it !in known })
                }
            }
        }
    }

    private suspend fun get(key: GameKey, versionKey: String?) = guard("get") {
        val versions = state().data.versions[key] ?: backend.versions(key)
        val files = GetPlan.files(versions, versionKey)
        backend.start(files.map { it.id })
    }

    private fun cancel(key: GameKey) {
        val download = state().data.downloadOf(key) ?: return
        backend.cancel(download.files)
    }

    /** A removal's plan, with what the confirmation says of it; a plan that can't be made is a failure to show. */
    private suspend fun planned(scope: RemovalScope, changed: Boolean, plan: suspend () -> RemovalPlan) {
        val input = try {
            val p = plan()
            RemoveInput.Planned(scope, p, backend.removalSummary(p), changed)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "removal plan failed", e)
            RemoveInput.Failed(scope, e.message ?: e.javaClass.simpleName)
        }
        dispatch(input)
    }

    /** The removal the owner confirmed; a changed library asks again with the new plan. */
    private suspend fun remove(scope: RemovalScope, plan: RemovalPlan) {
        val result = try {
            backend.remove(plan)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "removal failed", e)
            RemovalResult.Failed(e.message ?: e.javaClass.simpleName)
        }
        when (result) {
            is RemovalResult.Removed -> dispatch(RemoveInput.Finished(scope))
            is RemovalResult.Partial ->
                dispatch(RemoveInput.Finished(scope, RemoveText.partial(result.reason, result.filesLeft > 0, result.vitaLeft > 0)))
            is RemovalResult.Changed -> planned(scope, changed = true) { result.plan }
            is RemovalResult.Failed -> dispatch(RemoveInput.Failed(scope, result.reason))
        }
    }

    private suspend fun guard(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "$what failed", e)
        }
    }

    companion object {
        private const val TAG = "StoreController"
        const val RELOAD_GAP_MS = 500L
        const val DOWNLOADS_GAP_MS = 250L
        const val FOCUS_SETTLE_MS = 150L
        const val SEARCH_SETTLE_MS = 120L
        const val CONSOLE_PAGE = 60

        /** A console the search names: this many of its games after the title matches. */
        const val CONSOLE_MATCHES = 30

        fun shelfKey(kind: ShelfKind, consoleId: String?, title: String): String = "$kind:${consoleId ?: title}"
    }
}

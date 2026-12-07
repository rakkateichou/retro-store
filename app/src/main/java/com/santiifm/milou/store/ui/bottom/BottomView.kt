package com.santiifm.milou.store.ui.bottom

import com.santiifm.milou.store.abandonware.AbandonwareCatalog
import com.santiifm.milou.store.model.ConsoleFilter
import com.santiifm.milou.store.model.DownloadPhase
import com.santiifm.milou.store.model.GameVersions
import com.santiifm.milou.store.stage3d.KitFormat
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.StoreSize
import com.santiifm.milou.store.model.game
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.ActionState
import com.santiifm.milou.store.state.Actions
import com.santiifm.milou.store.state.DlcListModel
import com.santiifm.milou.store.state.Focus
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.RemoveCardModel
import com.santiifm.milou.store.state.SearchZone
import com.santiifm.milou.store.state.StoreData
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.Tab
import com.santiifm.milou.store.ui.top.GamePageModel
import com.santiifm.milou.store.ui.top.SettingsModel

/**
 * What the bottom screen shows (pure): the install panel on a game's page, the keyboard on Search, a console's panel
 * on its page, the downloads strip on Downloads, and the details of the game under the cursor everywhere else; under
 * the panels, the mini strip of the download under way ([miniStrip]).
 */
sealed interface BottomView {
    data class Details(val details: DetailsModel) : BottomView
    data class Install(val panel: InstallPanelModel) : BottomView
    data class Keyboard(val keyboard: KeyboardModel) : BottomView
    data class Downloads(val strip: DownloadsStripModel) : BottomView
    data class Console(val console: ConsolePanelModel) : BottomView
    /** The settings page's row under the cursor. */
    data class Settings(val settings: SettingsModel) : BottomView
    /** A removal's confirmation (#24), over whatever the panel was. */
    data class Remove(val card: RemoveCardModel) : BottomView
    /** The media viewer's controls while it is open over a game page. */
    data class Viewer(val controls: ViewerControlsModel) : BottomView
    data object Empty : BottomView

    companion object {
        fun of(state: StoreState): BottomView = state.remove?.let { Remove(RemoveCardModel.of(it)) }
            ?: SettingsModel.of(state)?.let { Settings(it) } ?: when (val top = state.top) {
            is Page.GamePage ->
                if (top.media.viewer != null) Viewer(ViewerControlsModel.of(state, top)) else Install(InstallPanelModel.of(state, top))
            is Page.SearchPage -> Keyboard(KeyboardModel.of(state, top))
            is Page.ConsolePage -> Console(ConsolePanelModel.of(state, top))
            null -> when {
                state.tab == Tab.DOWNLOADS -> Downloads(DownloadsStripModel.of(state))
                else -> StoreReducer.current(state)?.let { Details(DetailsModel.of(state.data, it)) } ?: Empty
            }
        }

        /** The game [view] is about, where the cursor's moves change it: the details' and a console page's. */
        fun gameOf(view: BottomView): String? = when (view) {
            is Details -> view.details.item.id
            is Console -> view.console.game?.item?.id
            else -> null
        }

        /**
         * Whether going from [shown] to [live] is only the cursor passing on to another game (the same panel, another
         * game in it): while it runs ([StoreState.fast]) the bottom screen can wait for it to rest ([STEADY_MS]).
         */
        fun passing(shown: BottomView, live: BottomView): Boolean =
            shown::class == live::class && gameOf(shown) != null && gameOf(live) != null && gameOf(shown) != gameOf(live)

        /**
         * How long the cursor rests before the bottom screen shows the game it ran to. A held D-pad steps every 50 ms:
         * laying out each passing game's details and media took 10-35 ms of the main thread the top screen's shelf
         * glides on.
         */
        const val STEADY_MS = 140L

        /** The mini download strip under [view]: the details, install and console panels have one. */
        fun miniStrip(state: StoreState, view: BottomView): MiniStripModel? = when (view) {
            is Details -> MiniStripModel.of(state.data, view.details.item)
            is Install -> MiniStripModel.of(state.data, view.panel.item)
            is Console -> MiniStripModel.of(state.data, null)
            else -> null
        }
    }
}

/** Where a game goes or is, as the bottom screen says it. */
private fun placeOf(data: StoreData, item: StoreItem, versionKey: String?): Pair<String?, String?> {
    if (item is StoreItem.OfFile) return null to item.file.path.substringAfter("/ROMs/", "").let { if (it.isEmpty()) item.file.path else "ROMs/$it" }
    val facts = item.gameKey?.let { data.facts[it] } ?: return null to null
    val installedIn = versionKey?.let { facts.installed[it] } ?: if (versionKey == null) facts.installed.values.firstOrNull() else null
    return facts.installsTo(versionKey) to installedIn
}

/** The details of the game under the cursor (a shelf, the Library, a search result). */
data class DetailsModel(
    val item: StoreItem,
    val eyebrow: String,
    val title: String,
    val subtitle: String?,
    /** "1.38 GB", "2 versions", "Achievements": what is known. */
    val facts: List<String>,
    /** "Genre · Year · Developer", as the game's page has it; null when nothing is known. */
    val meta: String?,
    /** The game's description (the panel shows its first lines); null when there is none. */
    val description: String?,
    val languages: List<String>,
    val installsTo: String?,
    val installedIn: String?,
    val action: ActionState,
) {
    companion object {
        fun of(data: StoreData, item: StoreItem): DetailsModel {
            val versions = item.gameKey?.let { data.versions[it] }
            // The version it shows first: one the library has, else the store's default.
            val default = versions?.shown
            val game = item.game
            val count = versions?.versions?.size ?: game?.versionCount ?: 0
            val facts = buildList {
                (default?.size ?: item.size).takeIf { it > 0 }?.let { add(StoreSize.text(it)) }
                if (count > 1) add("$count versions")
                if (default?.hasAchievements ?: (game?.hasAchievements == true)) add("Achievements")
            }
            val (to, inn) = placeOf(data, item, null)
            val meta = data.metaOf(item.gameKey)
            return DetailsModel(
                item = item,
                eyebrow = data.console(item.consoleId)?.name ?: ObjectFormat.displayName(item.consoleId),
                title = item.parts.title,
                subtitle = item.parts.subtitle,
                facts = facts,
                meta = GamePageModel.metaLine(meta),
                description = meta.description?.takeIf { it.isNotBlank() },
                languages = default?.languages.orEmpty(),
                installsTo = to,
                installedIn = inn,
                action = Actions.of(data, item, default),
            )
        }
    }
}

/** A version's tile on the install panel. */
data class VersionTile(val label: String, val size: Long, val selected: Boolean, val installed: Boolean, val achievements: Boolean)

/**
 * A game page's bottom screen: its versions (X selects the next; a tap selects one), the hidden files' count, the
 * selected version's languages and achievements, where it installs or is, and hold-to-Get. Nothing else: no
 * screenshots or title screens (the owner's change), they are the top screen's media strip.
 */
data class InstallPanelModel(
    val item: StoreItem,
    val title: String,
    /** Null until the versions are loaded. */
    val versions: List<VersionTile>?,
    /** "+N other files": demos, betas, hacks and the like the store doesn't offer as versions. */
    val others: Int,
    val languages: List<String>,
    val installsTo: String?,
    val installedIn: String?,
    val achievements: Boolean,
    val action: ActionState,
    /** A PS Vita game's DLC ([com.santiifm.milou.store.state.DlcFlow]); the cursor's row's Get takes the action's place. */
    val dlc: DlcListModel? = null,
    /** Games like it ([com.santiifm.milou.store.catalog.GameCatalog.similar]): with some, they fall down the left half. */
    val similar: List<StoreItem> = emptyList(),
    /**
     * The similar games are still being found: their half is kept for them meanwhile, so the column beside them (the
     * Get button) doesn't come up across the whole screen and then shrink as they come.
     */
    val similarPending: Boolean = false,
    /** The pad's cursor is on the action (the page's, [GamePageModel.actionFocused]): A gets it. */
    val actionFocused: Boolean = false,
    /** The pad's cursor is on Remove, right of the action. */
    val onRemove: Boolean = false,
    val similarFormats: List<KitFormat> = similar.map { ObjectFormat.of(it.consoleId) },
) {
    /** Whether the left half is the similar games' (some, or still being found). */
    val besideSimilar: Boolean get() = similar.isNotEmpty() || similarPending

    /** The version tiles' columns: two across the screen, one beside the similar games. */
    val cols: Int get() = if (besideSimilar) 1 else 2

    companion object {
        /** Version tile rows on the screen at once. */
        const val ROWS = 3

        /** Version tiles on the screen at once across the whole screen: two columns, three rows. */
        const val SHOWN = ROWS * 2

        /**
         * The tiles on the screen out of [count], in rows of [cols]: whole rows, the [selected] one always among them
         * (in the middle row when there are rows above and below it). The rest are a press of X or two away.
         */
        fun shownVersions(count: Int, selected: Int, cols: Int = 2): IntRange {
            val rows = (count + cols - 1) / cols
            val firstRow = (selected.coerceAtLeast(0) / cols - 1).coerceIn(0, (rows - ROWS).coerceAtLeast(0))
            return firstRow * cols until minOf(count, (firstRow + ROWS) * cols)
        }

        fun of(state: StoreState, page: Page.GamePage): InstallPanelModel {
            val data = state.data
            val item = page.item
            val loaded: GameVersions? = item.gameKey?.let { data.versions[it] }
            val selected = StoreReducer.selectedVersion(state, page)
            val (to, inn) = placeOf(data, item, selected?.key)
            val similar = item.gameKey?.let { data.similar[it] }.orEmpty().map { StoreItem.OfGame(it) }
            return InstallPanelModel(
                item = item,
                title = item.parts.full,
                versions = loaded?.versions?.map {
                    VersionTile(AbandonwareCatalog.editions[item.consoleId] ?: if (item.consoleId == "steam") "Steam" else it.label, it.size, it.key == selected?.key, it.inLibrary || it.key in data.facts[item.gameKey]?.installed.orEmpty(), it.hasAchievements)
                } ?: if (item is StoreItem.OfFile) emptyList() else null,
                others = loaded?.others?.size ?: 0,
                languages = selected?.languages.orEmpty(),
                installsTo = to,
                installedIn = inn,
                achievements = selected?.hasAchievements ?: (item.game?.hasAchievements == true),
                action = Actions.of(data, item, selected),
                dlc = DlcListModel.of(state, page, DlcListModel.BOTTOM_ROWS),
                similar = similar,
                similarFormats = similar.map { ObjectFormat.of(it, data.metaOf(it.gameKey)) },
                similarPending = item.gameKey?.let { it !in data.similar } ?: false,
            ).let { panel ->
                val top = GamePageModel.of(state, page)
                panel.copy(actionFocused = top.actionFocused && !top.onRemove, onRemove = top.onRemove)
            }
        }
    }
}

/** What the keyboard's head shows: what Search finds (empty query), the best result, that nothing matches, or nothing. */
sealed interface KeyboardHead {
    /** "Search N games / by title, console or genre"; [games] is 0 until the consoles are loaded. */
    data class Prompt(val games: Int) : KeyboardHead
    /** "Top result": the best result to open at once, [line] its console and year, [more] the other results. */
    data class Top(val item: StoreItem, val line: String, val more: Int) : KeyboardHead
    /** "No matches yet / Keep typing or delete a letter": the query's results came, and there are none. */
    data object NoMatches : KeyboardHead
    /** A query's first results are on their way. */
    data object Waiting : KeyboardHead
}

/**
 * Search's keyboard: the query, the keys (and the controller's place on them), the head (the best result to open at
 * once, or what to do), and the pad's hints: the keys' own while it types on them (A Type, X Delete, Y Space, B Done),
 * else how to get to them, to the results or the consoles, and out.
 */
data class KeyboardModel(
    val query: String,
    val keys: List<List<String>>,
    /** The controller's key while it types on them; null otherwise. */
    val focus: Pair<Int, Int>?,
    val topResult: StoreItem?,
    val resultCount: Int,
    val head: KeyboardHead,
    /** A glyph ("A", "▼") and what it does, in order. */
    val hints: List<Pair<String, String>>,
) {
    companion object {
        fun of(state: StoreState, page: Page.SearchPage): KeyboardModel {
            val data = state.data
            val results = StoreReducer.results(state, page)
            val blank = page.query.isBlank()
            val top = if (blank) null else results.firstOrNull()
            val head = when {
                blank -> KeyboardHead.Prompt(data.consoles.sumOf { it.gameCount })
                top != null -> KeyboardHead.Top(
                    top,
                    listOfNotNull(
                        data.console(top.consoleId)?.name ?: ObjectFormat.displayName(top.consoleId),
                        data.metaOf(top.gameKey).year?.takeIf { it.isNotBlank() },
                    ).joinToString(" · "),
                    results.size - 1,
                )
                data.search != null -> KeyboardHead.NoMatches
                else -> KeyboardHead.Waiting
            }
            val hints = if (page.zone == SearchZone.KEYS) {
                listOf("A" to "Type", "X" to "Delete", "Y" to "Space", "B" to "Done")
            } else {
                listOfNotNull(
                    "A" to "Use the keys",
                    when {
                        blank -> "▼" to "Consoles"
                        results.isNotEmpty() -> "▼" to "Results"
                        else -> null
                    },
                    "B" to "Close",
                )
            }
            return KeyboardModel(
                query = page.query,
                keys = StoreReducer.KEYS,
                focus = if (page.zone == SearchZone.KEYS) page.keyRow to page.keyCol else null,
                topResult = top,
                resultCount = results.size,
                head = head,
                hints = hints,
            )
        }
    }
}

/**
 * The mockup's mini strip along the bottom of the details, install and console panels while something downloads: the
 * first download in the Downloads tab's order, how far it is, and how many more there are; a tap goes to Downloads.
 */
data class MiniStripModel(val item: StoreItem, val title: String, val progress: Float, val percent: String, val more: Int) {
    companion object {
        /** Null when nothing downloads or waits, or when the first download is [own] (the panel's game shows it). */
        fun of(data: StoreData, own: StoreItem?): MiniStripModel? {
            val open = data.downloadRows.flatMap { it.items }.mapNotNull { item -> data.downloadOf(item.gameKey)?.takeIf { it.open }?.let { item to it } }
            val (item, d) = open.firstOrNull() ?: return null
            if (own != null && own.gameKey == d.key) return null
            val progress = if (d.phase == DownloadPhase.QUEUED) 0f else d.progress.coerceIn(0f, 1f)
            return MiniStripModel(item, item.parts.full, progress, "${(progress * 100).toInt()}%", open.size - 1)
        }
    }
}

/** A download on the strip. */
data class StripItem(val item: StoreItem, val title: String, val line: String, val progress: Float?, val open: Boolean)

/**
 * The Downloads tab's bottom screen: the downloads in the tab's order, the one under the cursor ([focused], -1 for
 * none) highlighted where it is (a tap doesn't move the rows under the finger), and hold-to-Cancel for it under them.
 */
data class DownloadsStripModel(val items: List<StripItem>, val focused: Int) {
    val current: StripItem? get() = items.getOrNull(focused)

    companion object {
        /** Rows on the screen (538 x 468 dp, 16 dp padding): with hold-to-Cancel under them, and without. */
        const val ROWS_WITH_HOLD = 5
        const val ROWS = 6

        /** The rows on the screen out of [count]: [rows] of them, [focused] among them (in the middle when it can). */
        fun shown(count: Int, focused: Int, rows: Int): IntRange {
            val first = (focused.coerceAtLeast(0) - rows / 2).coerceIn(0, (count - rows).coerceAtLeast(0))
            return first until minOf(count, first + rows)
        }

        fun of(state: StoreState): DownloadsStripModel {
            val data = state.data
            val current = Focus.item(data.downloadRows, state.downloads)
            val items = data.downloadRows.flatMap { it.items }.mapNotNull { item ->
                val d = data.downloadOf(item.gameKey) ?: return@mapNotNull null
                val line = when (d.phase) {
                    DownloadPhase.DOWNLOADING -> "${(d.progress * 100).toInt()}% · ${StoreSize.progress(d.doneBytes, d.totalBytes)}"
                    DownloadPhase.INSTALLING -> "Installing"
                    DownloadPhase.QUEUED -> if (d.position > 0) "#${d.position} in line" else "Queued"
                    DownloadPhase.FAILED -> "Failed"
                    DownloadPhase.STOPPED -> "Stopped"
                    DownloadPhase.DONE -> "Finished · ${StoreSize.text(d.totalBytes)}"
                }
                val progress = if (d.phase == DownloadPhase.DOWNLOADING || d.phase == DownloadPhase.INSTALLING) d.progress else null
                StripItem(item, item.parts.full, line, progress, d.open)
            }
            return DownloadsStripModel(items, items.indexOfFirst { it.item.id == current?.id })
        }
    }
}

/** A console's page's bottom screen: the console, where its games go, the game under the cursor. */
data class ConsolePanelModel(
    val consoleId: String,
    val name: String,
    val count: Int,
    val folder: String?,
    val game: DetailsModel?,
    val countLabel: String = if (count == 1) "1 game" else "$count games",
) {
    companion object {
        fun of(state: StoreState, page: Page.ConsolePage): ConsolePanelModel {
            val data = state.data
            val console = data.console(page.consoleId)
            val item = StoreReducer.consoleGames(state, page.consoleId).getOrNull(page.cursor)
            val loaded = data.consolePages[page.consoleId]
            val count = console?.gameCount ?: 0
            val countLabel = when {
                loaded == null || loaded.browse.filter == ConsoleFilter.ALL -> if (count == 1) "1 game" else "$count games"
                loaded.games.isEmpty() -> if (loaded.complete) "No matching games" else "Loading games…"
                !loaded.complete -> "${loaded.games.size}+ games"
                loaded.games.size == 1 -> "1 game"
                else -> "${loaded.games.size} games"
            }
            return ConsolePanelModel(
                consoleId = page.consoleId,
                name = console?.name ?: ObjectFormat.displayName(page.consoleId),
                count = count,
                countLabel = countLabel,
                // The library's own folder for it once the consoles are loaded (the owner may have chosen another).
                folder = if (console != null) console.installsTo
                else ObjectFormat.folder(page.consoleId)?.let { "ROMs/$it" },
                game = item?.let { DetailsModel.of(data, it) },
            )
        }
    }
}

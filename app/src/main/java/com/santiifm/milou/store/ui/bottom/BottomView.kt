package com.santiifm.milou.store.ui.bottom

import com.santiifm.milou.store.model.DownloadPhase
import com.santiifm.milou.store.model.GameVersions
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.StoreSize
import com.santiifm.milou.store.model.game
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.ActionState
import com.santiifm.milou.store.state.Actions
import com.santiifm.milou.store.state.Focus
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.SearchZone
import com.santiifm.milou.store.state.StoreData
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.Tab

/**
 * What the bottom screen shows (pure): the install panel on a game's page, the keyboard on Search, a console's panel
 * on its page, the downloads strip on Downloads, and the details of the game under the cursor everywhere else.
 */
sealed interface BottomView {
    data class Details(val details: DetailsModel) : BottomView
    data class Install(val panel: InstallPanelModel) : BottomView
    data class Keyboard(val keyboard: KeyboardModel) : BottomView
    data class Downloads(val strip: DownloadsStripModel) : BottomView
    data class Console(val console: ConsolePanelModel) : BottomView
    data object Empty : BottomView

    companion object {
        fun of(state: StoreState): BottomView = when (val top = state.top) {
            is Page.GamePage -> Install(InstallPanelModel.of(state, top))
            is Page.SearchPage -> Keyboard(KeyboardModel.of(state, top))
            is Page.ConsolePage -> Console(ConsolePanelModel.of(state, top))
            null -> when {
                state.tab == Tab.DOWNLOADS -> Downloads(DownloadsStripModel.of(state))
                else -> StoreReducer.current(state)?.let { Details(DetailsModel.of(state.data, it)) } ?: Empty
            }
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
    val languages: List<String>,
    val installsTo: String?,
    val installedIn: String?,
    val action: ActionState,
) {
    companion object {
        fun of(data: StoreData, item: StoreItem): DetailsModel {
            val versions = item.gameKey?.let { data.versions[it] }
            val default = versions?.default
            val game = item.game
            val count = versions?.versions?.size ?: game?.versionCount ?: 0
            val facts = buildList {
                add(StoreSize.text(default?.size ?: item.size))
                if (count > 1) add("$count versions")
                if (default?.hasAchievements ?: (game?.hasAchievements == true)) add("Achievements")
            }
            val (to, inn) = placeOf(data, item, null)
            return DetailsModel(
                item = item,
                eyebrow = data.console(item.consoleId)?.name ?: ObjectFormat.displayName(item.consoleId),
                title = item.parts.title,
                subtitle = item.parts.subtitle,
                facts = facts,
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
) {
    companion object {
        /** Version tiles on the screen at once: two columns, three rows. */
        const val SHOWN = 6

        /**
         * The tiles on the screen out of [count]: whole rows, the [selected] one always among them (in the middle row
         * when there are rows above and below it). The rest are a press of X or two away.
         */
        fun shownVersions(count: Int, selected: Int): IntRange {
            val rows = (count + 1) / 2
            val firstRow = (selected.coerceAtLeast(0) / 2 - 1).coerceIn(0, (rows - SHOWN / 2).coerceAtLeast(0))
            return firstRow * 2 until minOf(count, firstRow * 2 + SHOWN)
        }

        fun of(state: StoreState, page: Page.GamePage): InstallPanelModel {
            val data = state.data
            val item = page.item
            val loaded: GameVersions? = item.gameKey?.let { data.versions[it] }
            val selected = StoreReducer.selectedVersion(state, page)
            val (to, inn) = placeOf(data, item, selected?.key)
            return InstallPanelModel(
                item = item,
                title = item.parts.full,
                versions = loaded?.versions?.map {
                    VersionTile(it.label, it.size, it.key == selected?.key, it.inLibrary || it.key in data.facts[item.gameKey]?.installed.orEmpty(), it.hasAchievements)
                } ?: if (item is StoreItem.OfFile) emptyList() else null,
                others = loaded?.others?.size ?: 0,
                languages = selected?.languages.orEmpty(),
                installsTo = to,
                installedIn = inn,
                achievements = selected?.hasAchievements ?: (item.game?.hasAchievements == true),
                action = Actions.of(data, item, selected),
            )
        }
    }
}

/** Search's keyboard: the query, the keys (and the controller's place on them), the best result to open at once. */
data class KeyboardModel(
    val query: String,
    val keys: List<List<String>>,
    /** The controller's key while it types on them; null otherwise. */
    val focus: Pair<Int, Int>?,
    val topResult: StoreItem?,
    val resultCount: Int,
) {
    companion object {
        fun of(state: StoreState, page: Page.SearchPage): KeyboardModel {
            val results = StoreReducer.results(state, page)
            return KeyboardModel(
                query = page.query,
                keys = StoreReducer.KEYS,
                focus = if (page.zone == SearchZone.KEYS) page.keyRow to page.keyCol else null,
                topResult = if (page.query.isBlank()) null else results.firstOrNull(),
                resultCount = results.size,
            )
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
                    DownloadPhase.DOWNLOADING -> "${(d.progress * 100).toInt()}% · ${StoreSize.text(d.doneBytes)} of ${StoreSize.text(d.totalBytes)}"
                    DownloadPhase.INSTALLING -> "Installing"
                    DownloadPhase.QUEUED -> if (d.position > 0) "#${d.position} in line" else "Queued"
                    DownloadPhase.FAILED -> "Failed"
                    DownloadPhase.STOPPED -> "Stopped"
                    DownloadPhase.DONE -> StoreSize.text(d.totalBytes)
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
) {
    companion object {
        fun of(state: StoreState, page: Page.ConsolePage): ConsolePanelModel {
            val data = state.data
            val console = data.console(page.consoleId)
            val item = StoreReducer.consoleGames(state, page.consoleId).getOrNull(page.cursor)
            return ConsolePanelModel(
                consoleId = page.consoleId,
                name = console?.name ?: ObjectFormat.displayName(page.consoleId),
                count = console?.gameCount ?: 0,
                // The library's own folder for it once the consoles are loaded (the owner may have chosen another).
                folder = if (console != null) console.installsTo
                else ObjectFormat.folder(page.consoleId)?.let { "ROMs/$it" },
                game = item?.let { DetailsModel.of(data, it) },
            )
        }
    }
}

package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.ConsoleBrowse
import com.santiifm.milou.store.model.Game
import com.santiifm.milou.store.model.GameDlc
import com.santiifm.milou.store.model.GameDownload
import com.santiifm.milou.store.model.GameFacts
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.GameMeta
import com.santiifm.milou.store.model.GameVersions
import com.santiifm.milou.store.model.LibraryFile
import com.santiifm.milou.store.model.ShelfKind
import com.santiifm.milou.store.model.StoreConsole
import com.santiifm.milou.store.model.StoreItem

/** The tabs on top, in L1/R1 order. */
enum class Tab(val title: String) {
    STORE("Store"), LIBRARY("Library"), DOWNLOADS("Downloads");

    fun step(by: Int): Tab = entries[((ordinal + by) % entries.size + entries.size) % entries.size]
}

/** Where the cursor is on a row: its place, and the item there, so it follows the item when the row changes. */
data class Cursor(val index: Int = 0, val id: String? = null)

/** The Store tab's cursor. */
data class StoreFocus(
    /** A shelf of [StoreData.shelves]. */
    val row: Int = 0,
    /** The shelf [row] is on, so the cursor stays on it when shelves come or go above it. */
    val rowKey: String? = null,
    /** Each shelf's cursor, by [ShelfRow.key], kept while the cursor is on another shelf. */
    val cols: Map<String, Cursor> = emptyMap(),
    /** Each shelf's track's scroll offset (dp), by [ShelfRow.key] ([com.santiifm.milou.store.stage.ShelfTracks]). */
    val offs: Map<String, Float> = emptyMap(),
)

/** A tab of rows (Library's consoles, Downloads' sections): the row, by its key too, and each row's own cursor. */
data class RowsFocus(val row: Int = 0, val rowKey: String? = null, val cols: Map<String, Cursor> = emptyMap())

/** A page over the tab (the stack of [StoreState.stack]). */
sealed interface Page {
    /**
     * A game's page. [version] is the selected one of the game's versions (X cycles them); [SHOWN] until one is picked:
     * the one the game shows first (one the library has, else the default: [StoreReducer.selectedVersion]). [onRemove]: the cursor is on
     * Remove, right of the action (#24). [media]: the cursor on its media strip and the viewer ([MediaReducer]).
     */
    data class GamePage(
        val item: StoreItem,
        val version: Int = SHOWN,
        val onRemove: Boolean = false,
        val media: PageMedia = PageMedia(),
        /** The cursor on a PS Vita DLC's row, under the action ([DlcFlow]); -1 when it isn't. */
        val dlc: Int = -1,
    ) : Page {
        companion object {
            /** No version picked yet: the one the game shows first. */
            const val SHOWN = -1
        }
    }

    /** Search: the field on top, the keyboard on the bottom screen, the results as shelves. */
    data class SearchPage(
        val query: String = "",
        val zone: SearchZone = SearchZone.FIELD,
        /** In the results (or the console cubbies when [query] is blank). */
        val cursor: Int = 0,
        val keyRow: Int = 1,
        val keyCol: Int = 0,
    ) : Page

    /** A console's games, from Search's console cubbies. */
    data class ConsolePage(val consoleId: String, val cursor: Int = 0, val cursorId: String? = null) : Page
}

enum class SearchZone { FIELD, KEYS, RESULTS }

/** A row of the Store tab. */
data class ShelfRow(
    val key: String,
    val kind: ShelfKind,
    val title: String,
    val consoleId: String?,
    val items: List<StoreItem>,
)

/** A console's games for its page, loaded a page at a time. */
data class ConsoleGames(val games: List<Game>, val complete: Boolean, val browse: ConsoleBrowse = ConsoleBrowse())

/** Search results for [query]. */
data class SearchResults(val query: String, val items: List<StoreItem>)

/** What the store knows: the catalog's shelves, the library, the downloads, and what was loaded for pages. */
data class StoreData(
    /** The first catalog load has come (until then the shelves are empty because nothing was read yet). */
    val loaded: Boolean = false,
    /** The featured games, in order (the Featured shelf holds them). */
    val featured: List<Game> = emptyList(),
    val shelves: List<ShelfRow> = emptyList(),
    val consoles: List<StoreConsole> = emptyList(),
    val libraryGames: List<Game> = emptyList(),
    val libraryFiles: List<LibraryFile> = emptyList(),
    /** By game, in the Downloads tab's order. */
    val downloads: List<GameDownload> = emptyList(),
    val versions: Map<GameKey, GameVersions> = emptyMap(),
    val facts: Map<GameKey, GameFacts> = emptyMap(),
    val meta: Map<GameKey, GameMeta> = emptyMap(),
    /** The games like each game whose page opened, for its bottom screen. */
    val similar: Map<GameKey, List<Game>> = emptyMap(),
    val consolePages: Map<String, ConsoleGames> = emptyMap(),
    val search: SearchResults? = null,
    /** The store's settings, as the settings page shows them. */
    val settings: SettingsValues = SettingsValues(),
    /** The game pages' media strips: what was found for each game, and what didn't load or play. */
    val media: MediaData = MediaData(),
    /** PS Vita games' DLC, loaded with their versions. */
    val dlc: Map<GameKey, GameDlc> = emptyMap(),
    /** PS Vita DLC downloads, by content id. */
    val dlcDownloads: Map<String, GameDownload> = emptyMap(),
) {
    private val downloadsByKey: Map<GameKey, GameDownload> by lazy { downloads.associateBy { it.key } }

    fun downloadOf(key: GameKey?): GameDownload? = key?.let { downloadsByKey[it] }

    fun metaOf(key: GameKey?): GameMeta = key?.let { meta[it] } ?: GameMeta.NONE

    fun console(id: String): StoreConsole? = consoles.firstOrNull { it.id == id }

    /** The Library tab: one shelf per console. */
    val libraryRows: List<ShelfRow> by lazy { LibraryShelves.of(libraryGames, libraryFiles, consoles) }

    /** The Downloads tab: its sections. */
    val downloadRows: List<ShelfRow> by lazy { DownloadSections.of(downloads) }
}

/** Everything the two screens show, as one value: the tab, the pages over it, every cursor, and the data. */
data class StoreState(
    val tab: Tab = Tab.STORE,
    val stack: List<Page> = emptyList(),
    val store: StoreFocus = StoreFocus(),
    val library: RowsFocus = RowsFocus(),
    val downloads: RowsFocus = RowsFocus(),
    val data: StoreData = StoreData(),
    /** The last move came quickly after the one before (a held D-pad): views glide faster to keep up. */
    val fast: Boolean = false,
    /** When the last direction press came, for [fast]. */
    val lastMoveAt: Long = Long.MIN_VALUE / 2,
    /** Which way the last tab change went (-1 left, 1 right), for the swing. */
    val tabDir: Int = 0,
    /** The settings page (Start), over everything while it is open. */
    val settings: SettingsPage? = null,
    /** A removal's confirmation, over everything on both screens (#24). */
    val remove: RemoveAsk? = null,
    /** The bottom screen's turntable: how far round the game on it is ([Turntable]). */
    val turn: TurnState = TurnState(),
) {
    val top: Page? get() = stack.lastOrNull()

    /** The page under any game pages: it decides the world on the top screen. */
    val base: Page? get() = stack.lastOrNull { it !is Page.GamePage }

    val gamePage: Page.GamePage? get() = top as? Page.GamePage

    /** Keys typed on a keyboard go into the search field (from the results too: typing goes back to the field). */
    val acceptsTyping: Boolean get() = top is Page.SearchPage && settings == null
}

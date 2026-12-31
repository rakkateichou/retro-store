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
import com.santiifm.milou.store.model.StoreConsole
import com.santiifm.milou.store.model.StoreItem

/** The controller's buttons, as the store reads them (the Odin's face, shoulder and middle buttons and the D-pad). */
enum class Button {
    UP, DOWN, LEFT, RIGHT, A, B, X, Y, L1, R1, L3, R3, SELECT, START;

    val isDirection: Boolean get() = this == UP || this == DOWN || this == LEFT || this == RIGHT
}

/** Something the store reacts to: a button, a typed character, a tap, or new data. */
sealed interface StoreInput {
    /** [repeat]: the key's auto-repeat (held). [atMs]: when it came (uptime), to tell a held D-pad from presses. */
    data class Press(val button: Button, val repeat: Boolean = false, val atMs: Long = 0) : StoreInput

    /** A character from a keyboard (Megingiard, a hardware keyboard, the bottom screen's keys): '\b' deletes, '\n' submits. */
    data class Typed(val ch: Char) : StoreInput

    data class Tap(val target: TapTarget) : StoreInput

    /** Another app opened the store to find [text]: Search opens with it, whatever was open before. */
    data class LookUp(val text: String) : StoreInput

    /**
     * A finger on the bottom screen's turntable, which shows the game [id]: it started turning it ([dragging]), or let
     * go and it settles [degrees] round ([Turntable]). The turn while the finger moves stays on the turntable.
     */
    data class Turn(val id: String, val degrees: Float, val dragging: Boolean = false) : StoreInput

    /** A tap on the turntable's game [id]: inspect it ([on]), or put it back ([Turntable]). */
    data class Inspect(val id: String, val on: Boolean) : StoreInput

    /**
     * Milou r: a finger pulled the game [target] down on the top screen: the cursor goes to it (it doesn't open) and
     * its medium comes down to the bottom screen to be inspected ([Turntable.pull]).
     */
    data class Pull(val target: TapTarget) : StoreInput

    /** New data from the catalog, the library, the downloads. Never waited for: the store shows what it has. */
    sealed interface DataChanged : StoreInput

    data class CatalogLoaded(
        val featured: List<Game>,
        val shelves: List<ShelfRow>,
        val consoles: List<StoreConsole>,
        val libraryGames: List<Game>,
        val libraryFiles: List<LibraryFile>,
    ) : DataChanged

    /** [dlc]: the PS Vita DLC downloads, by content id ([GameDownload.dlc]). */
    data class DownloadsChanged(val downloads: List<GameDownload>, val dlc: Map<String, GameDownload> = emptyMap()) : DataChanged

    /** [dlc]: a PS Vita game's DLC, when it has some. */
    data class VersionsLoaded(
        val key: GameKey,
        val versions: GameVersions,
        val facts: GameFacts?,
        val dlc: GameDlc? = null,
    ) : DataChanged

    /** The library changed: what was loaded for [keys] may be out of date, and is loaded again when they show. */
    data class VersionsStale(val keys: Set<GameKey>) : DataChanged

    data class MetaLoaded(val meta: Map<GameKey, GameMeta>) : DataChanged

    /** The games like [key] ([com.santiifm.milou.store.catalog.GameCatalog.similar]). */
    data class SimilarStale(val keys: Set<GameKey>) : DataChanged
    data class SimilarLoaded(val key: GameKey, val games: List<Game>) : DataChanged

    data class ConsoleLoaded(val consoleId: String, val from: Int, val games: List<Game>, val complete: Boolean, val browse: ConsoleBrowse = ConsoleBrowse()) : DataChanged

    /** The catalog or the library changed: the games loaded for these consoles' pages are loaded again when they open. */
    data class ConsolesStale(val consoleIds: Set<String>) : DataChanged

    data class SearchLoaded(val query: String, val items: List<StoreItem>) : DataChanged
}

/** What a tap on either screen hit. */
sealed interface TapTarget {
    data class TabTarget(val tab: Tab) : TapTarget
    data object Search : TapTarget
    /** The page's back control, or the search field's Close. */
    data object Back : TapTarget
    /** An object on a Store shelf ([shelfKey]), a Library shelf, a search result or a console page: moves there and opens it. */
    data class ShelfItem(val shelfKey: String, val id: String) : TapTarget
    data class LibraryItem(val rowKey: String, val id: String) : TapTarget
    data class SearchResult(val id: String) : TapTarget
    data object CycleSort : TapTarget
    data object CycleFilter : TapTarget
    data class ConsoleGame(val id: String) : TapTarget
    /** A download; [open]: false for the bottom strip's rows, which only move the cursor there (hold-to-Cancel's game). */
    data class DownloadItem(val id: String, val open: Boolean = true) : TapTarget
    /** A console cubby on Search. */
    data class Console(val consoleId: String) : TapTarget
    /** A version tile on the bottom screen. */
    data class Version(val index: Int) : TapTarget
    /** A PS Vita DLC's row on a game's page: the cursor goes there (and, with [gets], gets it when it was there already). */
    data class DlcRow(val index: Int, val gets: Boolean = true) : TapTarget
    /** Hold-to-Get of a DLC on the bottom screen. */
    data class GetDlc(val contentId: String) : TapTarget
    /** Hold-to-Cancel of a DLC's download on the bottom screen. */
    data class CancelDlc(val contentId: String) : TapTarget
    /** A key of the bottom screen's keyboard. */
    data class Key(val key: String) : TapTarget
    /** Opens the game [id] (from the bottom screen: the top result, the downloads strip's game...). */
    data class OpenGame(val id: String) : TapTarget
    /** Hold-to-Get on the bottom screen: the game shown there, its selected version. */
    data class Get(val id: String) : TapTarget
    /** Hold-to-Cancel on the bottom screen. */
    data class Cancel(val id: String) : TapTarget
}

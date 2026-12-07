package com.santiifm.milou.store.stage

import com.santiifm.milou.store.stage3d.KitFormat
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.state.ActionState

/** Which world the top screen shows: each tab is one, and so are Search and a console's page. */
enum class World { STORE, LIBRARY, DOWNLOADS, SEARCH, CONSOLE }

/** How big an object stands in a place (the mockup's `pxFor` modes). */
enum class SizeMode { CON, MIX, CELL, CCELL, DL, TT, PAGE, RACK }

/** The sticker or fill an object shows: yours, waiting in line, downloading. */
enum class ObjMark { NONE, OWNED, QUEUED }

/** An object on the stage: a game (or library file), and how its download shows on it. */
data class SceneObject(
    val item: StoreItem,
    val mark: ObjMark = ObjMark.NONE,
    /** 0..1 while it downloads; null otherwise. */
    val progress: Float? = null,
    /** The line under the title in its caption ("PSP · 2005", "Queued · #2 in line"). */
    val caption: String = "",
    /** Milou r: it is inspected on the bottom screen: its medium (a cartridge itself) has gone down there. */
    val sent: Boolean = false,
    val format: KitFormat = ObjectFormat.of(item.consoleId),
) {
    val id: String get() = item.id
}

/** A shelf: its title, its objects, the cursor on it (-1: the cursor is on another shelf). */
data class SceneRow(
    val key: String,
    val title: String,
    val objects: List<SceneObject>,
    /** The row's own cursor, kept while the cursor is elsewhere: the track stays where it was left. */
    val col: Int,
    val mode: SizeMode,
    /**
     * How many the shelf has in all (its title's count): a console shelf's is the console's games, not the few it
     * shows; null when that isn't known (no number then).
     */
    val count: Int? = objects.size,
    /** Label every object (Library, Downloads), not only the focused one. */
    val labels: Boolean = false,
    /** Where the store has the row's track scrolled ([ShelfTracks]); null: the stage scrolls it itself. */
    val off: Float? = null,
)

/** A grid of objects (search results, a console's games), six to a row; [focus] -1 when the cursor is elsewhere. */
data class SceneGrid(val key: String, val title: String, val objects: List<SceneObject>, val focus: Int, val mode: SizeMode)

/**
 * A console's cubby on Search (the empty query): its name, how many games the store has, and a few of them standing
 * in it ([objects], the first of its shelf; none when the Store tab has no shelf for it).
 */
data class SceneTile(val consoleId: String, val name: String, val count: Int, val objects: List<SceneObject> = emptyList())

/** Search's console cubbies, four to a row. */
data class SceneTiles(val tiles: List<SceneTile>, val focus: Int)

/**
 * What the stage shows: one value from the store's state, so a renderer draws it and glides between two of them
 * (the flat one now, the 3D one later). [rows] are the world's shelves, [row] the focused one (-1: the featured display
 * on the Store tab, or nothing).
 */
data class StageScene(
    val world: World,
    /** Changes when the world does (a tab, a console's page): the stage swings to the new one. */
    val worldKey: String,
    val rows: List<SceneRow> = emptyList(),
    val row: Int = -1,
    val grid: SceneGrid? = null,
    val tiles: SceneTiles? = null,
    /** What the world says when it has nothing to show ("No downloads"); null while it is loading or has things. */
    val empty: String? = null,
    /** A game page is open over the world: this object stands on the page, the world dims behind it. */
    val page: SceneObject? = null,
    /** A held D-pad: glide faster. */
    val fast: Boolean = false,
    /** -1/1: the world came from the left/right (L1/R1); 0: no swing. */
    val tabDir: Int = 0,
    /**
     * Something opaque covers the whole stage (the settings page, a game's media viewer): nothing of it is seen, so it
     * needn't draw.
     */
    val covered: Boolean = false,
    /** Consecutive game pages beneath this one, oldest visible first. Depth distinguishes repeated visits. */
    val pageTrail: List<SceneObject> = emptyList(),
    val pageDepth: Int = 0,
) {
    companion object { const val VISIBLE_PREDECESSORS = 3 }
}

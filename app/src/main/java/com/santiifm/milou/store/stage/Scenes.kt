package com.santiifm.milou.store.stage

import com.santiifm.milou.store.model.DownloadPhase
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.ShelfKind
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.StoreSize
import com.santiifm.milou.store.model.game
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.Actions
import com.santiifm.milou.store.state.DownloadSections
import com.santiifm.milou.store.state.Focus
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.RowsFocus
import com.santiifm.milou.store.state.SearchZone
import com.santiifm.milou.store.state.ShelfRow
import com.santiifm.milou.store.state.StoreData
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.Tab
import com.santiifm.milou.store.state.Turntable

/** The stage's scene for a state (pure). */
object Scenes {
    /** How many of a console's games stand in its cubby on Search (dir-d.js `syncTiles`). */
    const val TILE_GAMES = 3

    fun of(state: StoreState): StageScene {
        val page = state.gamePage?.let { obj(state.data, it.item) }
        val base = when (val b = state.base) {
            is Page.SearchPage -> search(state, b)
            is Page.ConsolePage -> console(state, b)
            else -> when (state.tab) {
                Tab.STORE -> store(state)
                Tab.LIBRARY -> rows(
                    state, World.LIBRARY, state.data.libraryRows, state.library, SizeMode.RACK,
                    empty = "Nothing in your library yet", mark = false,
                )
                Tab.DOWNLOADS -> rows(state, World.DOWNLOADS, state.data.downloadRows, state.downloads, SizeMode.DL, empty = "No downloads")
            }
        }
        val depth = if (page == null) 0 else state.stack.asReversed().takeWhile { it is Page.GamePage }.size - 1
        val trail = if (depth <= 0) emptyList() else state.stack.dropLast(1).takeLast(minOf(depth, StageScene.VISIBLE_PREDECESSORS))
            .map { obj(state.data, (it as Page.GamePage).item) }
        return sent(state, base).copy(page = page, pageDepth = depth, pageTrail = trail,
            fast = state.fast, tabDir = state.tabDir, covered = covered(state))
    }

    /** [scene] with the game inspected on the bottom screen marked ([SceneObject.sent]): its medium has gone down. */
    private fun sent(state: StoreState, scene: StageScene): StageScene {
        if (!state.turn.inspect) return scene
        val id = Turntable.item(state)?.id ?: return scene
        fun mark(objects: List<SceneObject>) = if (objects.none { it.id == id }) objects else objects.map { if (it.id == id) it.copy(sent = true) else it }
        return scene.copy(
            rows = scene.rows.map { r -> mark(r.objects).let { if (it === r.objects) r else r.copy(objects = it) } },
            grid = scene.grid?.let { g -> g.copy(objects = mark(g.objects)) },
        )
    }

    /** The settings page and a game's media viewer each cover the whole top screen, the stage too. */
    fun covered(state: StoreState): Boolean = state.settings != null || state.gamePage?.media?.viewer != null

    private fun store(state: StoreState): StageScene {
        val data = state.data
        val f = state.store
        val rows = data.shelves.map { s ->
            SceneRow(
                key = s.key,
                title = s.title,
                objects = s.items.map { obj(data, it, mark = s.kind != ShelfKind.LIBRARY) },
                col = Focus.col(f, s),
                mode = ShelfTracks.mode(s),
                count = shelfCount(data, s),
                off = f.offs[s.key],
            )
        }
        return StageScene(
            World.STORE, "store", rows = rows,
            row = f.row.coerceIn(0, (rows.size - 1).coerceAtLeast(0)),
            empty = if (data.loaded && rows.isEmpty()) "No games yet" else null,
        )
    }

    /**
     * A Store tab shelf's count: a console's games (the shelf shows the first few), everything in the library, the
     * featured games; none for the achievements, Discover and genre shelves, which pick from more than they show.
     */
    private fun shelfCount(data: StoreData, s: ShelfRow): Int? = when (s.kind) {
        ShelfKind.CONSOLE -> s.consoleId?.let { data.console(it)?.gameCount }
        ShelfKind.LIBRARY -> data.libraryRows.sumOf { it.items.size }
        ShelfKind.ACHIEVEMENTS, ShelfKind.DISCOVER, ShelfKind.GENRE -> null
        ShelfKind.FEATURED -> s.items.size
    }

    private fun rows(
        state: StoreState, world: World, rows: List<ShelfRow>, f: RowsFocus, mode: SizeMode, empty: String, mark: Boolean = true,
    ): StageScene {
        val data = state.data
        val scene = rows.map { r ->
            SceneRow(
                key = r.key, title = r.title, objects = r.items.map { obj(data, it, mark, rowKey = r.key) },
                col = Focus.col(f, r), mode = mode, labels = true,
            )
        }
        return StageScene(
            world, world.name.lowercase(), rows = scene, row = f.row.coerceIn(0, (rows.size - 1).coerceAtLeast(0)),
            empty = if (data.loaded && rows.isEmpty()) empty else null,
        )
    }

    private fun search(state: StoreState, page: Page.SearchPage): StageScene {
        val data = state.data
        val focus = if (page.zone == SearchZone.RESULTS) page.cursor else -1
        if (page.query.isBlank()) {
            val shelfOf = data.shelves.filter { it.kind == ShelfKind.CONSOLE }.associateBy { it.consoleId }
            val tiles = data.consoles.map { c ->
                SceneTile(c.id, c.name, c.gameCount, shelfOf[c.id]?.items.orEmpty().take(TILE_GAMES).map { obj(data, it) })
            }
            return StageScene(World.SEARCH, "search", tiles = SceneTiles(tiles, focus))
        }
        val came = data.search?.query == page.query
        val items = StoreReducer.results(state, page)
        return StageScene(
            World.SEARCH, "search",
            grid = SceneGrid("search", "Results", items.map { obj(data, it) }, focus, SizeMode.CELL),
            empty = if (came && items.isEmpty()) "No games found" else null,
        )
    }

    private fun console(state: StoreState, page: Page.ConsolePage): StageScene {
        val data = state.data
        val games = StoreReducer.consoleGames(state, page.consoleId)
        val name = data.console(page.consoleId)?.name ?: ObjectFormat.displayName(page.consoleId)
        return StageScene(
            World.CONSOLE, "console:${page.consoleId}",
            grid = SceneGrid("console:${page.consoleId}", name, games.map { obj(data, it) }, page.cursor, SizeMode.CCELL),
        )
    }

    /** An item as an object: its sticker and fill from its download and the library. [mark]: show "yours". */
    fun obj(data: StoreData, item: StoreItem, mark: Boolean = true, rowKey: String? = null): SceneObject {
        val dl = data.downloadOf(item.gameKey)
        val owned = item is StoreItem.OfFile || item.game?.owned == true || dl?.phase == DownloadPhase.DONE
        val m = when {
            dl?.phase == DownloadPhase.QUEUED -> ObjMark.QUEUED
            mark && owned -> ObjMark.OWNED
            else -> ObjMark.NONE
        }
        val progress = dl?.takeIf { it.phase == DownloadPhase.DOWNLOADING || it.phase == DownloadPhase.INSTALLING }?.progress
        val caption = when (rowKey) {
            DownloadSections.ACTIVE -> dl?.let { "${(it.progress * 100).toInt()}% · ${StoreSize.progress(it.doneBytes, it.totalBytes)}" }
            DownloadSections.NEXT -> dl?.let { listOfNotNull(if (it.position > 0) "#${it.position} in line" else null, StoreSize.text(it.totalBytes)).joinToString(" · ") }
            DownloadSections.STOPPED -> dl?.let { if (it.phase == DownloadPhase.FAILED) "Failed" else "Stopped" }
            DownloadSections.DONE -> dl?.let { StoreSize.text(it.totalBytes) }
            else -> null
        } ?: listOfNotNull(ObjectFormat.shortName(item.consoleId), data.metaOf(item.gameKey).year).joinToString(" · ")
        return SceneObject(item, m, progress, caption, format = ObjectFormat.of(item, data.metaOf(item.gameKey)))
    }
}

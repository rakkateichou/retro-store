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
                    state, World.LIBRARY, state.data.libraryRows, state.library, SizeMode.CON,
                    empty = "Nothing in your library yet", mark = false,
                )
                Tab.DOWNLOADS -> rows(state, World.DOWNLOADS, state.data.downloadRows, state.downloads, SizeMode.DL, empty = "No downloads")
            }
        }
        return base.copy(page = page, fast = state.fast, tabDir = state.tabDir, covered = covered(state))
    }

    /** The settings page and a game's media viewer each cover the whole top screen, the stage too. */
    fun covered(state: StoreState): Boolean = state.settings != null || state.gamePage?.media?.viewer != null

    private fun store(state: StoreState): StageScene {
        val data = state.data
        val f = state.store
        val hero = if (data.featured.isEmpty()) null
        else HeroRow(data.featured.map { heroCard(data, StoreItem.OfGame(it)) }, f.hero, f.heroPos)
        val rows = data.shelves.map { s ->
            SceneRow(
                key = s.key,
                title = s.title,
                objects = s.items.map { obj(data, it, mark = s.kind != ShelfKind.LIBRARY) },
                col = Focus.col(f, s),
                mode = if (s.kind == ShelfKind.CONSOLE) SizeMode.CON else SizeMode.MIX,
                count = shelfCount(data, s),
            )
        }
        return StageScene(
            World.STORE, "store", hero = hero, rows = rows,
            row = if (hero == null) f.row.coerceAtLeast(0) else f.row,
            empty = if (data.loaded && rows.isEmpty() && hero == null) "No games yet" else null,
        )
    }

    /**
     * A Store tab shelf's count: a console's games (the shelf shows the first few), everything in the library, the
     * featured games; none for the achievements shelf, whose total isn't known.
     */
    private fun shelfCount(data: StoreData, s: ShelfRow): Int? = when (s.kind) {
        ShelfKind.CONSOLE -> s.consoleId?.let { data.console(it)?.gameCount }
        ShelfKind.LIBRARY -> data.libraryRows.sumOf { it.items.size }
        ShelfKind.ACHIEVEMENTS -> null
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

    private fun heroCard(data: StoreData, item: StoreItem.OfGame): HeroCard {
        val meta = data.metaOf(item.gameKey)
        return HeroCard(
            obj = obj(data, item),
            eyebrow = ObjectFormat.displayName(item.consoleId),
            title = item.parts.title,
            subtitle = item.parts.subtitle,
            meta = listOfNotNull(meta.genre, meta.year).joinToString(" · "),
            action = Actions.of(data, item),
            versions = item.game.versionCount,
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
            DownloadSections.ACTIVE -> dl?.let { "${(it.progress * 100).toInt()}% · ${StoreSize.text(it.doneBytes)} of ${StoreSize.text(it.totalBytes)}" }
            DownloadSections.NEXT -> dl?.let { listOfNotNull(if (it.position > 0) "#${it.position} in line" else null, StoreSize.text(it.totalBytes)).joinToString(" · ") }
            DownloadSections.STOPPED -> dl?.let { if (it.phase == DownloadPhase.FAILED) "Failed" else "Stopped" }
            DownloadSections.DONE -> dl?.let { StoreSize.text(it.totalBytes) }
            else -> null
        } ?: listOfNotNull(ObjectFormat.shortName(item.consoleId), data.metaOf(item.gameKey).year).joinToString(" · ")
        return SceneObject(item, m, progress, caption)
    }
}

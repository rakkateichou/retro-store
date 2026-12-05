package com.santiifm.milou.store.stage

import com.santiifm.milou.store.model.DownloadPhase
import com.santiifm.milou.store.model.ShelfKind
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.game
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.Actions
import com.santiifm.milou.store.state.Focus
import com.santiifm.milou.store.state.StoreData
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.Tab

/** The stage's scene for a state (pure). */
object Scenes {
    fun of(state: StoreState): StageScene {
        val page = state.gamePage?.let { obj(state.data, it.item) }
        val base = when (state.tab) {
            Tab.STORE -> store(state)
            Tab.LIBRARY -> StageScene(World.LIBRARY, "library")
            Tab.DOWNLOADS -> StageScene(World.DOWNLOADS, "downloads")
        }
        return base.copy(page = page, fast = state.fast, tabDir = state.tabDir)
    }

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
            )
        }
        return StageScene(World.STORE, "store", hero = hero, rows = rows, row = if (hero == null) f.row.coerceAtLeast(0) else f.row)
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
    fun obj(data: StoreData, item: StoreItem, mark: Boolean = true): SceneObject {
        val dl = data.downloadOf(item.gameKey)
        val owned = item is StoreItem.OfFile || item.game?.owned == true || dl?.phase == DownloadPhase.DONE
        val m = when {
            dl?.phase == DownloadPhase.QUEUED -> ObjMark.QUEUED
            mark && owned -> ObjMark.OWNED
            else -> ObjMark.NONE
        }
        val progress = dl?.takeIf { it.phase == DownloadPhase.DOWNLOADING || it.phase == DownloadPhase.INSTALLING }?.progress
        val year = data.metaOf(item.gameKey).year
        val caption = listOfNotNull(ObjectFormat.shortName(item.consoleId), year).joinToString(" · ")
        return SceneObject(item, m, progress, caption)
    }
}

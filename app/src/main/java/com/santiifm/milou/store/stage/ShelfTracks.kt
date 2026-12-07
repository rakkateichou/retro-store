package com.santiifm.milou.store.stage

import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.ShelfKind
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.stage3d.KitFormat
import com.santiifm.milou.store.state.StoreData
import com.santiifm.milou.store.state.Focus
import com.santiifm.milou.store.state.ShelfRow
import com.santiifm.milou.store.state.StoreFocus
import com.santiifm.milou.store.state.StoreState
import kotlin.math.abs

/**
 * Milou r: the Store tab's shelves as the 3D stage lays them out ([com.santiifm.milou.store.stage3d.stage.ShelfPlan]),
 * so the store knows where each game stands on the screen: up and down go to the game nearest over or under the
 * focused one ([under]), as on a grid, not to the cursor the other shelf was left at. Each shelf's track scrolls as
 * little as it can to keep its cursor in view ([SceneLayout.scrollTo]), so where it stands depends on how the cursor got
 * there: the store keeps each track's offset ([StoreFocus.offs], [follow]) and the stage scrolls it there. Pure.
 */
object ShelfTracks {
    fun mode(shelf: ShelfRow): SizeMode = if (shelf.kind == ShelfKind.CONSOLE) SizeMode.CON else SizeMode.MIX

    /** [shelf]'s games left to right on its track, at the 3D stage's exact sizes. */
    fun slots(shelf: ShelfRow, data: StoreData? = null): List<SceneLayout.Slot> = slots(shelf.items, mode(shelf)) { item ->
        if (data == null) ObjectFormat.of(item.consoleId) else ObjectFormat.of(item, data.metaOf(item.gameKey))
    }

    fun slots(items: List<StoreItem>, mode: SizeMode, format: (StoreItem) -> KitFormat = { ObjectFormat.of(it.consoleId) }): List<SceneLayout.Slot> {
        var x = 0f
        return items.map {
            val f = format(it)
            val px = SceneLayout.pxFor(f, mode)
            SceneLayout.Slot(x, f.w * px, f.h * px).also { s -> x += s.w + StoreDisplay.gapAfter(it.id) }
        }
    }

    /** [shelf]'s track's offset in [f]: where it was left, or where it starts. */
    fun offset(f: StoreFocus, shelf: ShelfRow, slots: List<SceneLayout.Slot> = slots(shelf)): Float =
        f.offs[shelf.key] ?: SceneLayout.scrollTo(slots, Focus.col(f, shelf), 0f)

    /** The middle of [shelf]'s focused game on the screen (dp from the track's left edge in view). */
    fun focusX(f: StoreFocus, shelf: ShelfRow, data: StoreData? = null): Float? {
        val slots = slots(shelf, data)
        val s = slots.getOrNull(Focus.col(f, shelf)) ?: return null
        return s.x + s.w / 2 - offset(f, shelf, slots)
    }

    /** On [to], the game standing nearest under (or over) [from]'s focused game, its track where it was left. */
    fun under(f: StoreFocus, from: ShelfRow, to: ShelfRow, data: StoreData? = null): Int {
        val x = focusX(f, from, data) ?: return Focus.col(f, to)
        val slots = slots(to, data)
        if (slots.isEmpty()) return 0
        val off = offset(f, to, slots)
        return slots.indices.minBy { abs(slots[it].x + slots[it].w / 2 - off - x) }
    }

    /**
     * [new] with every Store shelf's track where the stage scrolls it: a shelf whose cursor or games changed since
     * [old] scrolls from where it was; the others stay.
     */
    fun follow(old: StoreState, new: StoreState): StoreState {
        val shelves = new.data.shelves
        val f = new.store
        if (new.data.meta === old.data.meta && shelves === old.data.shelves && f.cols == old.store.cols && f.offs.size == shelves.size) return new
        val before = old.data.shelves.associateBy { it.key }
        val offs = HashMap<String, Float>(shelves.size * 2)
        for (s in shelves) {
            val col = Focus.col(f, s)
            val was = before[s.key]
            val kept = f.offs[s.key]
            offs[s.key] = if (new.data.meta === old.data.meta && kept != null && was != null && was.items == s.items && Focus.col(old.store, was) == col) kept
            else SceneLayout.scrollTo(slots(s, new.data), col, kept ?: 0f)
        }
        return if (offs == f.offs) new else new.copy(store = f.copy(offs = offs))
    }
}

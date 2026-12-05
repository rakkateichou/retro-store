package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.StoreItem

/**
 * Cursor rules shared by the reducer's parts: a row's cursor stays on its item when the row changes under it (a game
 * that just became yours arrives on a shelf), and is clamped when its item is gone.
 */
internal object Focus {
    /** The cursor's place on [shelf], within it. */
    fun col(f: StoreFocus, shelf: ShelfRow): Int =
        (f.cols[shelf.key]?.index ?: 0).coerceIn(0, (shelf.items.size - 1).coerceAtLeast(0))

    fun setCol(state: StoreState, shelf: ShelfRow, index: Int): StoreState {
        if (shelf.items.isEmpty()) return state
        val i = index.coerceIn(0, shelf.items.size - 1)
        val f = state.store
        return state.copy(store = f.copy(cols = f.cols + (shelf.key to Cursor(i, shelf.items[i].id))))
    }

    /** The Store tab's item under the cursor: the featured game, or the shelf's. */
    fun storeItem(state: StoreState): StoreItem? {
        val f = state.store
        val data = state.data
        if (f.row < 0) {
            val game = data.featured.getOrNull(f.hero) ?: return data.shelves.firstOrNull()?.let { it.items.getOrNull(col(f, it)) }
            return StoreItem.OfGame(game)
        }
        val shelf = data.shelves.getOrNull(f.row) ?: return null
        return shelf.items.getOrNull(col(f, shelf))
    }

    /** [cursor] on [items] after they changed: on its item if it is still there, else at its place, clamped. */
    fun follow(cursor: Cursor, items: List<StoreItem>): Cursor {
        if (items.isEmpty()) return Cursor(0, null)
        val at = cursor.id?.let { id -> items.indexOfFirst { it.id == id } } ?: -1
        val i = if (at >= 0) at else cursor.index.coerceIn(0, items.size - 1)
        return Cursor(i, items[i].id)
    }

    // ---------- tabs of rows (Library, Downloads) ----------

    fun col(f: RowsFocus, row: ShelfRow): Int =
        (f.cols[row.key]?.index ?: 0).coerceIn(0, (row.items.size - 1).coerceAtLeast(0))

    fun setCol(f: RowsFocus, row: ShelfRow, index: Int): RowsFocus {
        if (row.items.isEmpty()) return f
        val i = index.coerceIn(0, row.items.size - 1)
        return f.copy(cols = f.cols + (row.key to Cursor(i, row.items[i].id)))
    }

    fun item(rows: List<ShelfRow>, f: RowsFocus): StoreItem? {
        val row = rows.getOrNull(f.row) ?: return null
        return row.items.getOrNull(col(f, row))
    }

    /** [f] on [rows] after they changed: the row by its key, each cursor on its item. */
    fun settle(f: RowsFocus, rows: List<ShelfRow>): RowsFocus {
        var row = f.rowKey?.let { k -> rows.indexOfFirst { it.key == k } }?.takeIf { it >= 0 } ?: f.row
        row = row.coerceIn(0, (rows.size - 1).coerceAtLeast(0))
        val cols = HashMap<String, Cursor>()
        for (r in rows) f.cols[r.key]?.let { cols[r.key] = follow(it, r.items) }
        return RowsFocus(row, rows.getOrNull(row)?.key, cols)
    }

    /** Every cursor after new data: rows by their keys, cursors on their items. */
    fun settle(old: StoreState, state: StoreState): StoreState {
        val data = state.data
        val f = state.store
        // The Store tab: the shelf by its key, each shelf's cursor on its item.
        val shelves = data.shelves
        var row = f.rowKey?.let { k -> shelves.indexOfFirst { it.key == k } }?.takeIf { it >= 0 } ?: f.row
        val minRow = if (data.featured.isEmpty()) 0 else -1
        row = row.coerceIn(minRow, (shelves.size - 1).coerceAtLeast(minRow))
        val cols = HashMap<String, Cursor>()
        for (shelf in shelves) {
            val c = f.cols[shelf.key] ?: continue
            cols[shelf.key] = follow(c, shelf.items)
        }
        val hero = if (data.featured.isEmpty()) 0 else f.hero.coerceIn(0, data.featured.size - 1)
        return state.copy(
            store = f.copy(row = row, rowKey = shelves.getOrNull(row)?.key, cols = cols, hero = hero),
            library = settle(state.library, data.libraryRows),
            downloads = settle(state.downloads, data.downloadRows),
        )
    }
}

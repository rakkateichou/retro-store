package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.Game
import com.santiifm.milou.store.model.LibraryFile
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.ShelfKind
import com.santiifm.milou.store.model.StoreConsole
import com.santiifm.milou.store.model.StoreItem

/**
 * The Library tab (pure): one shelf per console, in the store's console order, with no filter chips. A shelf holds the
 * console's store games, then the files in its library folder that aren't store games (a homebrew like Apotris is an
 * object of its own).
 */
object LibraryShelves {
    fun of(games: List<Game>, files: List<LibraryFile>, consoles: List<StoreConsole>): List<ShelfRow> {
        val byConsole = LinkedHashMap<String, MutableList<StoreItem>>()
        for (g in games) byConsole.getOrPut(g.consoleId) { ArrayList() } += StoreItem.OfGame(g)
        for (f in files) byConsole.getOrPut(f.consoleId) { ArrayList() } += StoreItem.OfFile(f)
        val order = consoles.withIndex().associate { it.value.id to it.index }
        return byConsole.entries
            .sortedWith(compareBy({ order[it.key] ?: Int.MAX_VALUE }, { nameOf(it.key, consoles) }))
            .map { (consoleId, items) ->
                ShelfRow(keyOf(consoleId), ShelfKind.LIBRARY, nameOf(consoleId, consoles), consoleId, items)
            }
    }

    fun keyOf(consoleId: String) = "LIB:$consoleId"

    private fun nameOf(consoleId: String, consoles: List<StoreConsole>) =
        consoles.firstOrNull { it.id == consoleId }?.name ?: ObjectFormat.displayName(consoleId)
}

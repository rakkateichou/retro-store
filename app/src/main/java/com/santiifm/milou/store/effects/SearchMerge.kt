package com.santiifm.milou.store.effects

import com.santiifm.milou.store.catalog.SearchRank
import com.santiifm.milou.store.model.Game
import com.santiifm.milou.store.model.LibraryFile
import com.santiifm.milou.store.model.StoreItem

/**
 * Search's results, one per game (pure): games whose name answers the query best first ([SearchRank]: prefix, then
 * words, then contains, then the rest of the catalog's name matches), the library's own files among them by the same
 * rule, then games of a console the query names ("psp"), then games whose genre or developer it names.
 */
object SearchMerge {
    const val LIMIT = 120

    fun merge(
        query: String,
        titles: List<Game>,
        files: List<LibraryFile>,
        byConsole: List<Game>,
        byMeta: List<Game>,
        limit: Int = LIMIT,
    ): List<StoreItem> {
        val named = titles.map { StoreItem.OfGame(it) to SearchRank.rank(query, it.displayTitle, it.title) } +
            files.map { StoreItem.OfFile(it) to SearchRank.rank(query, it.title, it.name) }.filter { it.second < SearchRank.OTHER }
        // Stable: within a rank, the catalog's own order (by name) stays.
        val ranked = named.sortedBy { it.second }.map { it.first }
        val seen = HashSet<String>()
        return (ranked + byConsole.map { StoreItem.OfGame(it) } + byMeta.map { StoreItem.OfGame(it) })
            .filter { seen.add(it.id) }
            .take(limit)
    }

    /** The consoles the query names: by their name or short name, as a prefix or every word. */
    fun consolesNamed(query: String, consoles: List<Pair<String, List<String>>>): List<String> =
        consoles.filter { (_, names) -> names.any { SearchRank.rank(query, it, it) <= SearchRank.WORD } }.map { it.first }
}

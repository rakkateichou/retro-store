package com.santiifm.milou.core.browse

/**
 * SQL pieces over the catalog: `downloadable_files` with its FTS4 table `downloadable_files_fts` over the name, and
 * `library_entries(consoleId, nameKey)`.
 */
object BrowseQuery {
    const val IN_LIBRARY_SQL =
        "EXISTS (SELECT 1 FROM library_entries le WHERE le.consoleId = df.consoleId AND le.nameKey = df.nameKey)"

    /** FTS4 MATCH text for a free-text query: every word must start a word of the name ("zel oca" finds Zelda: Ocarina). */
    fun ftsMatch(query: String): String? {
        val tokens = Regex("""[\p{L}\p{N}]+""").findAll(query.lowercase()).map { it.value }.toList()
        if (tokens.isEmpty()) return null
        return tokens.joinToString(" ") { "$it*" }
    }
}

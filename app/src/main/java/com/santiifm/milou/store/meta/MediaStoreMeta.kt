package com.santiifm.milou.store.meta

import com.santiifm.milou.data.local.entity.splitBars
import com.santiifm.milou.store.effects.StoreMetaSource
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.GameMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Milou r: the store's game facts and popularity from the media index (`game_meta`, LaunchBox's facts): a game page's
 * meta line and description, the most rated games for the Featured shelf, and the games a search names by genre,
 * developer or publisher. [ensure] has [MediaRepository] fetch and import a console's index; until a console has one
 * (none was ever fetched, or its platform has no index), its games simply have no facts.
 */
@Singleton
class MediaStoreMeta @Inject constructor(
    private val dao: GameMetaDao,
    private val media: MediaRepository,
) : StoreMetaSource {
    override suspend fun ensure(consoleId: String) {
        media.ensure(consoleId)
    }

    override suspend fun meta(keys: Collection<GameKey>): Map<GameKey, GameMeta> = withContext(Dispatchers.IO) {
        keys.groupBy { it.consoleId }.flatMap { (consoleId, ofConsole) ->
            ofConsole.map { it.titleKey }.distinct().chunked(MAX_ARGS).flatMap { dao.pageFacts(consoleId, it) }
        }.associate { GameKey(it.consoleId, it.titleKey) to it.toGameMeta() }.filterValues { it != GameMeta.NONE }
    }

    override suspend fun mostRated(limit: Int): List<GameKey> = withContext(Dispatchers.IO) { dao.mostRated(limit) }

    override suspend fun search(query: String, limit: Int): List<GameKey> = withContext(Dispatchers.IO) {
        val q = words(query) ?: return@withContext emptyList()
        val e = escape(q)
        dao.search(genre = "%|$e%", first = "$e%", word = "% $e%", limit = limit)
    }

    companion object {
        /** SQLite's limit on bound arguments is 999 on older Androids. */
        private const val MAX_ARGS = 900

        /** Shorter queries name too much ("a", "ac"): titles answer them. */
        const val MIN_QUERY = 3

        /** What players type for a LaunchBox genre of another name. */
        private val GENRE_WORDS = mapOf("rpg" to "role-playing", "rpgs" to "role-playing")

        /** The query as the facts are searched: trimmed, lower case, a genre's own name for its short one. */
        internal fun words(query: String): String? {
            val q = query.trim().replace(Regex("""\s+"""), " ").lowercase(Locale.ROOT)
            if (q.length < MIN_QUERY) return null
            return GENRE_WORDS[q] ?: q
        }

        /** [s] taken literally by LIKE ... ESCAPE '!'. */
        internal fun escape(s: String): String = s.replace("!", "!!").replace("%", "!%").replace("_", "!_")

        /** The page's facts: the first genre (the main one), the year as text, the overview as the description. */
        fun PageFacts.toGameMeta() = GameMeta(
            genre = splitBars(genres).firstOrNull(),
            year = year?.takeIf { it > 0 }?.toString(),
            developer = developer?.takeIf { it.isNotBlank() },
            publisher = publisher?.takeIf { it.isNotBlank() },
            description = overview?.takeIf { it.isNotBlank() },
            floppy = floppy,
        )
    }
}

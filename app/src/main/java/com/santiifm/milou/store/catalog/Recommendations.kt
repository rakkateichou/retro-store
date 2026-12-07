package com.santiifm.milou.store.catalog

import com.santiifm.milou.core.naming.RomName
import com.santiifm.milou.store.model.GameKey
import kotlin.math.abs
import kotlin.math.ln

internal object Recommendations {
    private val broad = setOf("action", "adventure", "indie", "casual", "simulation", "compilation")
    private val genericStarts = setOf("the", "a", "an", "super", "new", "world", "war", "star", "adventure", "game", "pro")
    private val sequel = Regex("""(?:[0-9]+|ii|iii|iv|v|vi|vii|viii|ix|x)""")

    private val commonWords = ("about after again against another around before being between complete different " +
        "during eight every first following four from game games gameplay have into level levels many more most " +
        "must next only other over play played player players playing second series several some stage stages story " +
        "take that their them then there these they this those three through time title various very well were when " +
        "where which while will with world would your").split(' ').toSet()
    private val companySuffix = Regex("""\s+(?:(?:incorporated|limited|ltd|inc|llc|corp|corporation)\s*)+$""")

    private fun company(name: String?) = name?.let(SearchRank::normalize)?.replace(companySuffix, "")?.trim().orEmpty()

    private fun keywords(game: RelatedGame): Set<String> = SearchRank.normalize(game.overview.orEmpty().take(800))
        .split(' ').filterTo(mutableSetOf()) { it.length >= 4 && it !in commonWords && it.any(Char::isLetter) }

    fun genres(game: RelatedGame) = game.genres.split('|').map { it.trim() }.filter { it.isNotEmpty() }
        .map { Discovery.genreNames(it).first().lowercase() }.distinct().sortedBy { it in broad }

    fun prefix(game: RelatedGame): String = SearchRank.normalize(game.displayTitle)
        .split(' ').let { words -> words.take(if (words.first() in genericStarts) 2 else 1).joinToString(" ") }

    private fun series(left: List<String>, right: List<String>): Boolean {
        val common = left.zip(right).takeWhile { (a, b) -> a == b }.size
        if (common == 0 || left.take(common).all { it in genericStarts || it.length < 2 }) return false
        return common >= 2 || left.size == 1 || right.size == 1 ||
            left.getOrNull(common)?.matches(sequel) == true || right.getOrNull(common)?.matches(sequel) == true
    }

    fun rank(source: RelatedGame, candidates: List<RelatedGame>, limit: Int): List<GameKey> {
        val name = SearchRank.normalize(source.displayTitle)
        val words = name.split(' ')
        val tags = genres(source).toSet()
        val studio = company(source.developer)
        val publisher = company(source.publisher)
        val terms = keywords(source) - words.toSet()
        val pool = candidates.distinctBy { it.consoleId to it.titleKey }
        // Rare descriptive terms distinguish games within a genre, including games without fine-grained tags.
        val overlap = pool.associateWith { keywords(it).intersect(terms) }
        val frequency = overlap.values.flatten().groupingBy { it }.eachCount()
        val untagged = RomName.regionRank(emptyList())
        data class Match(val game: RelatedGame, val name: String, val score: Double)
        val matches = pool.mapNotNull { game ->
            if (game.regionGroup != 0 && game.regionRank != untagged) return@mapNotNull null
            val other = SearchRank.normalize(game.displayTitle)
            if (other == name || source.lbId > 0 && game.lbId == source.lbId) return@mapNotNull null
            val relatedSeries = series(words, other.split(' '))
            val otherTags = genres(game)
            val shared = otherTags.filter { it in tags }
            val sameStudio = studio.isNotEmpty() && studio == company(game.developer)
            if (!relatedSeries && shared.isEmpty() && !sameStudio) return@mapNotNull null
            var score = shared.sumOf { if (it in broad) 1.4 else 4.0 }
            if (tags.isNotEmpty()) score += shared.size.toDouble() / (tags + otherTags).size
            if (relatedSeries) score += 6.0
            if (sameStudio) score += 2.6
            if (publisher.isNotEmpty() && publisher == company(game.publisher)) score += 0.25
            val sharedWords = overlap.getValue(game)
            if (sharedWords.size >= 2) {
                val textScore = sharedWords.sumOf { ln((pool.size + 1.0) / (frequency.getValue(it) + 1.0)) }
                score += (textScore * 0.16).coerceAtMost(2.5)
            }
            if (source.year != null && game.year != null) score += 0.7 / (1 + abs(source.year - game.year) / 4.0)
            score += ln(1.0 + (game.ratings ?: 0).coerceIn(0, 1000)) * 0.09
            Match(game, other, score)
        }.sortedWith(compareByDescending<Match> { it.score }.thenBy {
            (name + "|" + it.game.consoleId + "|" + it.game.titleKey).hashCode()
        })
        val best = matches.firstOrNull()?.score ?: return emptyList()
        val remaining = matches.takeWhile { it.score >= best * 0.35 }.toMutableList()
        val counts = mutableMapOf<String, Int>()
        return buildList {
            while (size < limit && remaining.isNotEmpty()) {
                val next = remaining.maxBy { it.score - 0.18 * (counts[it.game.consoleId] ?: 0).coerceAtMost(3) }
                add(GameKey(next.game.consoleId, next.game.titleKey))
                counts[next.game.consoleId] = (counts[next.game.consoleId] ?: 0) + 1
                remaining.removeAll { it.name == next.name || next.game.lbId > 0 && it.game.lbId == next.game.lbId }
            }
        }
    }
}

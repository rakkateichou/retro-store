package com.santiifm.milou.store.catalog

import com.santiifm.milou.core.naming.RomName
import com.santiifm.milou.store.model.GameKey
import kotlin.math.abs
import kotlin.math.ln

internal object Recommendations {
    private val broad = setOf("action", "adventure", "indie", "casual", "simulation", "compilation")
    private val genericStarts = setOf("the", "a", "an", "super", "new", "world", "war", "star", "adventure", "game", "pro")
    private val sequel = Regex("""(?:[0-9]+|ii|iii|iv|v|vi|vii|viii|ix|x)""")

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
        val untagged = RomName.regionRank(emptyList())
        data class Match(val game: RelatedGame, val name: String, val score: Double)
        val matches = candidates.distinctBy { it.consoleId to it.titleKey }.mapNotNull { game ->
            if (game.regionGroup != 0 && game.regionRank != untagged) return@mapNotNull null
            val other = SearchRank.normalize(game.displayTitle)
            if (other == name || source.lbId > 0 && game.lbId == source.lbId) return@mapNotNull null
            val relatedSeries = series(words, other.split(' '))
            val otherTags = genres(game)
            val shared = otherTags.filter { it in tags }
            val sameStudio = !source.developer.isNullOrBlank() && source.developer.equals(game.developer, true)
            if (!relatedSeries && shared.isEmpty() && !sameStudio) return@mapNotNull null
            var score = shared.sumOf { if (it in broad) 1.4 else 4.0 }
            if (tags.isNotEmpty()) score += shared.size.toDouble() / (tags + otherTags).size
            if (relatedSeries) score += 6.0
            if (sameStudio) score += 2.6
            if (!source.publisher.isNullOrBlank() && source.publisher.equals(game.publisher, true)) score += 0.55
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

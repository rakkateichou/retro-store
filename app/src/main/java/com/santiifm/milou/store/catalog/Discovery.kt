package com.santiifm.milou.store.catalog

import com.santiifm.milou.store.model.GameKey
import kotlin.random.Random

/**
 * Milou r: what the Store tab's shelves pick so that it shows other games each time it opens, not the same first 20
 * of every console A to Z: a console's shelf from its best known games, a Discover shelf from all of them, and a few
 * genre shelves. A seed the store draws when it opens picks them; the same seed picks the same games, so the shelves
 * don't change under the cursor while the store reloads. Pure.
 */
object Discovery {
    /** A LaunchBox genre ([name], as in "|Action|Racing|") and its shelf's title. */
    data class Genre(val name: String, val title: String)

    val GENRES = listOf(
        Genre("Platform", "Platformers"),
        Genre("Role-Playing", "Role-playing"),
        Genre("Racing", "Racing"),
        Genre("Fighting", "Fighting"),
        Genre("Puzzle", "Puzzle"),
        Genre("Shooter", "Shooters"),
        Genre("Adventure", "Adventure"),
        Genre("Sports", "Sports"),
        Genre("Strategy", "Strategy"),
        Genre("Beat 'em Up", "Beat 'em ups"),
        Genre("Horror", "Horror"),
        Genre("Music", "Music and rhythm"),
        Genre("Stealth", "Stealth"),
        Genre("Party", "Party"),
        Genre("Visual Novel", "Visual novels"),
        Genre("Life Simulation", "Life sims"),
        Genre("Construction and Management Simulation", "Build and manage"),
    )

    /** The modulus of [DISCOVER][StoreGamesDao.DISCOVER]'s order: a prime, so every multiplier gives a permutation. */
    const val PRIME = 2_147_483_647L

    /** The genres whose shelves the store shows for [seed]. */
    fun genres(seed: Long, count: Int): List<Genre> = GENRES.shuffled(Random(seed)).take(count)

    /** [StoreGamesDao.discover]'s multiplier and addend for [seed]. */
    fun order(seed: Long): Pair<Long, Long> {
        val r = Random(seed xor 0x5DEECE66DL)
        return r.nextLong(1, PRIME) to r.nextLong(0, PRIME)
    }

    /** [genre] as [StoreGamesDao.genrePool]'s LIKE pattern. */
    fun pattern(genre: String): String =
        "%|" + genre.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "|%"

    /**
     * One game per LaunchBox game and console, in the order of each one's first row: its best region's name. A game
     * whose best is outside USA and World is left out (mostly not in a language the store's players read).
     */
    fun distinct(picks: List<RatedPick>): List<GameKey> {
        val best = LinkedHashMap<Pair<String, Long>, RatedPick>()
        for (p in picks) {
            val k = p.consoleId to p.lbId
            val had = best[k]
            if (had == null || p.regionRank < had.regionRank) best[k] = p
        }
        return best.values.filter { it.regionGroup == 0 }.map { GameKey(it.consoleId, it.titleKey) }
    }

    /** Genres too broad to say what a game is like: a game's other genre says more ("Action" and "Platform"). */
    private val BROAD = setOf("Action", "Adventure", "Compilation")

    /** The genre that says most about a game whose genres are [genres] ("|Action|Platform|"): its first not too broad. */
    fun telling(genres: String): String? {
        val all = genres.split('|').map { it.trim() }.filter { it.isNotEmpty() }
        return all.firstOrNull { it !in BROAD } ?: all.firstOrNull()
    }

    /** [keys] in an order [seed] and [salt] (a shelf's own) give. */
    fun shuffled(keys: List<GameKey>, seed: Long, salt: String): List<GameKey> =
        keys.shuffled(Random(seed * 31 + salt.hashCode()))
}

package com.santiifm.milou.store.catalog

import com.santiifm.milou.core.naming.RomName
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

    /** The modulus of [StoreGamesDao.SHELF_SAMPLE]'s order: a prime, so every multiplier gives a permutation. */
    const val PRIME = 2_147_483_647L

    /** The genres whose shelves the store shows for [seed]. */
    fun genres(seed: Long, count: Int): List<Genre> = GENRES.shuffled(Random(seed)).take(count)

    /** [StoreGamesDao.shelfSample]'s multiplier and addend for [seed]. */
    fun order(seed: Long): Pair<Long, Long> {
        val r = Random(seed xor 0x5DEECE66DL)
        return r.nextLong(1, PRIME) to r.nextLong(0, PRIME)
    }

    /** Equivalent genre names used by the different catalogues. */
    fun genreNames(genre: String): List<String> = when (genre.lowercase()) {
        "rpg", "role-playing", "role playing" -> listOf("Role-Playing", "RPG", "Role Playing")
        "platform", "platformer", "platforming" -> listOf("Platform", "Platformer", "Platforming")
        "racing", "racing / driving", "driving" -> listOf("Racing", "Racing / Driving", "Driving")
        else -> listOf(genre)
    }

    /** [genre] as a delimited LIKE pattern. */
    fun pattern(genre: String): String =
        "%|" + genre.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "|%"

    /**
     * One name per game and console, in first-row order. Prefer USA and World releases, then untagged releases
     * (the Switch catalog doesn't label regions). A game with only other tagged regions is left out.
     */
    fun distinct(picks: List<RatedPick>): List<GameKey> {
        val untagged = RomName.regionRank(emptyList())
        return picks.groupBy { Triple(it.consoleId, it.lbId, if (it.lbId == 0L) it.titleKey else "") }.values.mapNotNull { names ->
            names.asSequence().filter { it.regionGroup == 0 || it.regionRank == untagged }
                .minByOrNull { it.regionRank }?.let { GameKey(it.consoleId, it.titleKey) }
        }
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

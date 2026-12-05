package com.santiifm.milou.core.media

import java.text.Normalizer
import java.util.Locale

/**
 * Milou r: how a catalog title finds its game in the LaunchBox Games Database, for the store's media and game facts.
 *
 * Both sides use these functions: the media index builder (`tools/media-index`, a standalone build that compiles
 * this file from here) gives every LaunchBox game its keys and settles which game a shared key belongs to ([index]),
 * and the app looks a catalog title up by the same keys ([find]). One implementation, so the two never normalise
 * differently.
 *
 * The rules are the ones measured in research/media.md §4 (97.6% of western titles matched, 96.9% at high
 * confidence): [norm] makes "Legend of Zelda, The - Majora's Mask 3D" and "The Legend of Zelda: Majora's Mask 3D"
 * one key, LaunchBox's disambiguating "(1990)" or "(Sega)" is dropped ([withoutQualifier]), and [loose] makes
 * "Time Crisis 2" and "Time Crisis II" one key. Subtitle dropping and fuzzy matching were rejected there (about 1 in 4
 * wrong: "Super Trucks Racing 2" to "Super Trucks Racing"); a miss is fixed by hand in the builder's overrides.
 *
 * Pure Kotlin, no imports outside the JDK: the builder compiles it without the app.
 */
object MediaKey {
    private val GROUP = Regex("""\(([^()]*)\)|\[([^\[\]]*)]""")
    private val SPACES = Regex("""\s+""")
    // The same as RomName's: "Legend of Zelda, The - ..." puts its article in front.
    private val TRAILING_ARTICLE =
        Regex("""^(.+?), (The|A|An|Die|Der|Das|Le|La|Les|L'|El|Los|Las|Il|Lo|I|Gli)( - .*|: .*)?$""")
    private val QUALIFIER = Regex("""\s*\([^()]*\)$""")
    private val APOSTROPHES = Regex("""['`]""")
    private val NOT_ALPHANUMERIC = Regex("""[^a-z0-9]+""")
    private val LEADING_ARTICLE = Regex("""^(the|a|an) """)
    private val ROMAN = mapOf(
        "i" to "1", "ii" to "2", "iii" to "3", "iv" to "4", "v" to "5", "vi" to "6", "vii" to "7", "viii" to "8",
        "ix" to "9", "x" to "10", "xi" to "11", "xii" to "12", "xiii" to "13",
    )
    private val LOOSE_DROPPED = setOf("the", "and", "of", "a", "version", "edition", "disney", "s")

    /** An override that says a title has no LaunchBox game (a wrong automatic match, switched off). */
    const val NO_MATCH = 0L

    /**
     * A No-Intro / Redump name's title: without its (...) and [...] groups ("Punch-Out!! (USA)" is "Punch-Out!!"),
     * as `RomName.parse` gives it. Takes the name without its extension.
     */
    fun title(name: String): String =
        SPACES.replace(GROUP.replace(name, " "), " ").trim().trimEnd('-', ' ').trim().ifEmpty { name }

    /** A trailing article in front: "Legend of Zelda, The - Majora's Mask 3D" is "The Legend of Zelda - ...". */
    fun display(title: String): String {
        val m = TRAILING_ARTICLE.matchEntire(title) ?: return title
        val (head, article, rest) = m.destructured
        return article + (if (article.endsWith("'")) "" else " ") + head + rest
    }

    /**
     * The exact key: accents and every other non-ASCII character dropped, lower case, "&" as "and", "+" as "plus",
     * no apostrophes, every other run of punctuation a single space, and no leading "the", "a" or "an". Empty for a
     * name with no Latin letters or digits (a Japanese title).
     */
    fun norm(s: String): String {
        val ascii = Normalizer.normalize(display(s), Normalizer.Form.NFKD).filter { it.code < 128 }
        val words = ascii.lowercase(Locale.ROOT).replace("&", " and ").replace("+", " plus ")
        val spaced = NOT_ALPHANUMERIC.replace(APOSTROPHES.replace(words, ""), " ").trim()
        return LEADING_ARTICLE.replace(spaced, "")
    }

    /** The loose key: [norm] with Roman numerals as digits (I to XIII) and without small words ("the", "of"...). */
    fun loose(s: String): String =
        norm(s).split(' ').filter { it.isNotEmpty() }.map { ROMAN[it] ?: it }.filter { it !in LOOSE_DROPPED }
            .joinToString(" ")

    /** A LaunchBox name without its disambiguating last group: "Punch-Out!! (1990)" is "Punch-Out!!". */
    fun withoutQualifier(name: String): String = QUALIFIER.replace(name, "")

    /** How an override names a title: the store's title key ([title] in lower case). */
    fun overrideKey(title: String): String = title.lowercase(Locale.ROOT)

    /**
     * The keys a LaunchBox game with these [names] (its name first, then its alternate names) is found under, each
     * with its tier: 0 for a name's [norm], 1 for a name's [norm] without its qualifier, 2 for the [loose] keys. A
     * key that several games share goes to the lowest tier, so a game called "Spider-Man" wins "spider man" over
     * "Spider-Man (Sega)", and an exact name over a loose one.
     */
    fun keysOf(names: List<String>): Map<String, Int> {
        val keys = HashMap<String, Int>()
        fun add(key: String, tier: Int) {
            if (key.isNotEmpty() && tier < (keys[key] ?: Int.MAX_VALUE)) keys[key] = tier
        }
        for (name in names) {
            val stripped = withoutQualifier(name)
            add(norm(name), TIER_NAME)
            add(norm(stripped), TIER_WITHOUT_QUALIFIER)
            add(loose(name), TIER_LOOSE)
            add(loose(stripped), TIER_LOOSE)
        }
        return keys
    }

    /** A LaunchBox game, as [index] weighs it against the others that share a key. */
    data class Candidate(
        val id: Long,
        /** Its name, then its alternate names. */
        val names: List<String>,
        /** ReleaseType "Released" (or none given): beats unreleased, homebrew and the like. */
        val released: Boolean,
        /** How many images LaunchBox has of it: the better documented game wins a tie. */
        val images: Int,
    )

    /**
     * Every key of [candidates] ([keysOf]), each with the one game it finds: the lowest tier first, then a released
     * game, then the one with more images, then the lower id (so the same data always gives the same index).
     */
    fun index(candidates: Iterable<Candidate>): Map<String, Long> {
        val best = HashMap<String, Pair<Int, Candidate>>()
        for (c in candidates) {
            for ((key, tier) in keysOf(c.names)) {
                val held = best[key]
                if (held == null || tier < held.first || (tier == held.first && BETTER.compare(c, held.second) < 0)) {
                    best[key] = tier to c
                }
            }
        }
        return best.mapValuesTo(java.util.TreeMap()) { it.value.second.id }
    }

    private val BETTER: Comparator<Candidate> =
        compareByDescending<Candidate> { it.released }.thenByDescending { it.images }.thenBy { it.id }

    /**
     * The LaunchBox id of a catalog [title] (No-Intro order, groups removed: `store_games.title`): its override if
     * there is one ([NO_MATCH] gives null), then its [norm] key, then its [loose] key. Null when nothing matches.
     */
    fun find(title: String, keys: Map<String, Long>, overrides: Map<String, Long> = emptyMap()): Long? {
        overrides[overrideKey(title)]?.let { return it.takeIf { id -> id != NO_MATCH } }
        norm(title).takeIf { it.isNotEmpty() }?.let { key -> keys[key]?.let { return it } }
        return loose(title).takeIf { it.isNotEmpty() }?.let { keys[it] }
    }

    private const val TIER_NAME = 0
    private const val TIER_WITHOUT_QUALIFIER = 1
    private const val TIER_LOOSE = 2
}

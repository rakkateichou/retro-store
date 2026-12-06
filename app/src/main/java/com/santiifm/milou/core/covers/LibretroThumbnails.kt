package com.santiifm.milou.core.covers

import com.santiifm.milou.core.naming.RomName
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale

/**
 * Box art from libretro-thumbnails: one PNG per No-Intro / Redump name and system, no account or key needed.
 *
 * Files are named after the game's No-Intro name with the characters & * / : ` < > ? \ | " replaced by `_`.
 * The same files are served by
 * thumbnails.libretro.com and by the per-system GitHub repositories (github.com/libretro-thumbnails/<System_Name>).
 */
object LibretroThumbnails {
    private val ILLEGAL = Regex("""[&*/:`<>?\\|"]""")

    /** The name libretro gives the thumbnail of a game called [baseName] (no extension). */
    fun thumbnailName(baseName: String): String = ILLEGAL.replace(baseName, "_")

    /** "Nintendo - Game Boy Advance" -> "Nintendo_-_Game_Boy_Advance", the GitHub repository's name. */
    fun repoName(system: String): String = system.replace(' ', '_')

    fun githubUrl(system: String, thumbnailName: String, kind: String = "Named_Boxarts"): String =
        "https://raw.githubusercontent.com/libretro-thumbnails/${repoName(system)}/master/$kind/${encode(thumbnailName)}.png"

    fun libretroUrl(system: String, thumbnailName: String, kind: String = "Named_Boxarts"): String =
        "https://thumbnails.libretro.com/${encode(system)}/$kind/${encode(thumbnailName)}.png"

    /** GitHub's tree API for a repository folder (lists every thumbnail name of a system in one request). */
    fun treeApiUrl(system: String, sha: String = "master"): String =
        "https://api.github.com/repos/libretro-thumbnails/${repoName(system)}/git/trees/$sha"

    /** Percent-encodes a path segment the way the thumbnail servers expect (spaces as %20, not '+'). */
    fun encode(segment: String): String = URLEncoder.encode(segment, "UTF-8").replace("+", "%20")

    /**
     * Whether a catalog entry should get box art at all. BIOS and firmware dumps have no box: libretro gives all
     * SNES enhancement chips (DSP1, ST010, Super Game Boy CPU...) one shared placeholder box, which looks like a
     * game cover, so they keep the plain console tile instead.
     */
    fun wantsCover(baseName: String): Boolean = !RomName.parse("$baseName.x").isBios

    /**
     * Thumbnail names to try for [baseName], best first, when no index of the system's thumbnails is at hand:
     * the exact name, then the title with its first region only, then the title with common regions.
     */
    fun candidates(baseName: String): List<String> {
        val info = RomName.parse("$baseName.x")
        if (info.isBios) return emptyList()
        val out = LinkedHashSet<String>()
        out += thumbnailName(info.baseName)
        val title = info.title
        if (info.regions.isNotEmpty()) out += thumbnailName("$title (${info.regions.joinToString(", ")})")
        info.regions.firstOrNull()?.let { out += thumbnailName("$title ($it)") }
        for (region in listOf("USA", "World", "Europe", "USA, Europe", "Japan")) out += thumbnailName("$title ($region)")
        return out.toList()
    }

    /**
     * Picks the best of a system's thumbnail [names] (without ".png") for a game called [baseName]:
     * the exact name; else a thumbnail of the same title whose region and flags agree best
     * (so "Game (USA) (Rev 1)" gets "Game (USA)", and a Japanese-only game gets the Japanese box); else the same with
     * titles compared loosely ([looseTitle]: "Mega Man - Battle Network 2" is libretro's "Mega Man Battle Network 2").
     * When no thumbnail shares the game's region, USA, World and Europe boxes come before Asian ones for a western
     * game; [regionFits] says whether the pick is one the game's region can use.
     */
    fun bestMatch(baseName: String, names: ThumbnailIndex): String? {
        if (!wantsCover(baseName)) return null
        val exact = thumbnailName(baseName)
        if (names.contains(exact)) return exact
        val info = RomName.parse("$baseName.x")
        val sameTitle = names.byTitle(thumbnailName(info.title).lowercase())
            .ifEmpty { names.byLooseTitle(looseTitle(info.title)) }
        if (sameTitle.isEmpty()) return null
        return sameTitle.maxByOrNull { candidate -> score(info.regions, info.disc, RomName.parse("$candidate.x")) }
    }

    /**
     * Whether the box [thumbnail] suits the game called [baseName]: false for an Asian box (Japan, Asia, Korea...)
     * of a game the store sells in a western region, such as PSP's "007 - From Russia with Love (Asia) (En)" (a
     * Japanese box) for the USA game, so a better box can be used when there is one.
     */
    fun regionFits(baseName: String, thumbnail: String): Boolean {
        val wanted = RomName.parse("$baseName.x").regions
        val got = RomName.parse("$thumbnail.x").regions
        if (!isWestern(wanted) || got.isEmpty()) return true
        return got.any { it in wanted } || isWestern(got)
    }

    /**
     * A title for loose comparisons: lower case without accents, punctuation, spaces and the words "the", "and",
     * "a" and "an" ("Grim Adventures of Billy and Mandy, The" and libretro's "Grim Adventures of Billy _ Mandy, The"
     * are both "grimadventuresofbillymandy"). Empty for a title with no letters or digits in it.
     */
    fun looseTitle(title: String): String {
        val plain = Normalizer.normalize(title, Normalizer.Form.NFD).replace(MARKS, "").lowercase(Locale.ROOT)
        return plain.split(NOT_ALNUM).filter { it.isNotEmpty() && it !in SMALL_WORDS }.joinToString("")
    }

    private val MARKS = Regex("""\p{Mn}+""")
    private val NOT_ALNUM = Regex("""[^a-z0-9]+""")
    private val SMALL_WORDS = setOf("the", "and", "a", "an")

    /** Regions whose boxes are in Japanese, Chinese or Korean. */
    private val ASIAN = setOf("Japan", "Asia", "Korea", "China", "Taiwan", "Hong Kong")

    /** No region, or one outside Asia: a game whose box should be a western one when there is one. */
    private fun isWestern(regions: List<String>) = regions.isEmpty() || regions.any { it !in ASIAN }

    /**
     * For a box that shares no region with a western game: USA and World, then Europe, then the rest of the West,
     * then one whose name says no region (TOSEC names such as "Titan (1990-08-10)(Sofel)(JP)" are often Japanese).
     */
    private fun westernRank(regions: List<String>): Int = when {
        "USA" in regions || "World" in regions -> 6
        "Europe" in regions -> 5
        regions.isEmpty() -> 1
        isWestern(regions) -> 3
        else -> 0
    }

    private fun score(regions: List<String>, disc: Int, c: com.santiifm.milou.core.naming.RomInfo): Int {
        var s = 0
        val shared = c.regions.intersect(regions.toSet()).size
        s += shared * 10
        if (c.regions == regions) s += 5
        // Ahead of the flags and tags below: a European box with its language list beats a bare Japanese one.
        if (shared == 0) s += if (isWestern(regions)) westernRank(c.regions) else if (!isWestern(c.regions)) 3 else 0
        if (c.disc == disc) s += 4 else if (c.disc == 1 || c.disc == 0) s += 1
        if (c.flags == 0) s += 2
        s -= c.tags.size
        return s
    }
}

/** A system's thumbnail names, indexed by their title for quick fuzzy lookups. */
class ThumbnailIndex(names: Collection<String>) {
    private val all: Set<String> = names.toHashSet()
    private val titles: Map<String, List<String>> = names.groupBy {
        LibretroThumbnails.thumbnailName(RomName.parse("$it.x").title).lowercase()
    }
    private val looseTitles: Map<String, List<String>> by lazy {
        names.groupBy { LibretroThumbnails.looseTitle(RomName.parse("$it.x").title) }.filterKeys { it.isNotEmpty() }
    }

    val size get() = all.size
    fun contains(name: String) = name in all
    fun byTitle(titleLower: String): List<String> = titles[titleLower].orEmpty()
    /** Names whose title is [loose] ([LibretroThumbnails.looseTitle]). */
    fun byLooseTitle(loose: String): List<String> = if (loose.isEmpty()) emptyList() else looseTitles[loose].orEmpty()

    companion object {
        /** Thumbnail names from a GitHub tree API response for a Named_Boxarts folder (only the "path" fields). */
        fun parseTreeJsonPaths(json: String): List<String> =
            Regex(""""path"\s*:\s*"((?:[^"\\]|\\.)*)"""").findAll(json)
                .map { unescapeJson(it.groupValues[1]) }
                .filter { it.endsWith(".png", ignoreCase = true) }
                .map { it.dropLast(4) }
                .toList()

        private fun unescapeJson(s: String): String {
            if (!s.contains('\\')) return s
            val sb = StringBuilder()
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (c == '\\' && i + 1 < s.length) {
                    when (val n = s[i + 1]) {
                        'u' -> { sb.append(s.substring(i + 2, i + 6).toInt(16).toChar()); i += 6; continue }
                        'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                        'b' -> sb.append('\b'); 'f' -> sb.append('\u000c')
                        else -> sb.append(n)
                    }
                    i += 2
                } else { sb.append(c); i++ }
            }
            return sb.toString()
        }
    }
}
